package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionReport;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.ClientHello;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiDownloadTerrain;
import net.minecraft.client.gui.GuiGameOver;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiWorldSelection;
import net.minecraft.client.gui.GuiScreenWorking;
import net.minecraft.client.gui.GuiSleepMP;
import net.minecraft.client.gui.GuiWinGame;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.storage.WorldSummary;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.fml.client.FMLClientHandler;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Takes the lifecycle steps a server asks for, on the client's main thread (ARC-022).
 *
 * <p>Requests arrive on the network thread and wait in a queue drained at the end of a client
 * tick, the shape {@link ScreenshotTaker} uses. Every step checks its preconditions first and
 * refuses, with a record and a report to the server, when it is not safe or would not do what
 * was asked. Client-only: registered through {@code ClientProxy} and never referenced from
 * shared code (rule 12).
 *
 * <p>Also answers the server's hello at every login: whether this client allows actions. The
 * server speaks first, and only a server new enough to read the answer does (ARC-022).
 */
public final class ClientActionExecutor implements ToolkitChannel.ActionReceiver {

    /** The death screen's buttons enable after this many ticks; pressing earlier is not faithful. */
    static final int DEATH_SCREEN_READY_TICKS = 20;
    /** A respawn waits at most this long for a death screen that is still opening. */
    static final int RESPAWN_WAIT_TICKS = 100;
    /** At least this many ticks at the menu before rejoining, so the server has let the old connection go. */
    static final int REJOIN_SETTLE_TICKS = 20;
    /** How long past the away time a rejoin may take before it is given up, in milliseconds. */
    static final long REJOIN_DEADLINE_MS = 60000L;
    /**
     * How much longer a single-player world that is still loading may take: a large modpack
     * world can spend most of a minute starting its integrated server.
     */
    static final long WORLD_LOAD_EXTRA_MS = 240000L;
    /** A single-player rejoin with no integrated server this many ticks after it began was aborted. */
    static final int LOAD_ABORT_TICKS = 40;

    /**
     * Set on the network thread when the server says hello; answered on the client thread once
     * the player and its connection exist, which can be a frame after the hello arrived. Cleared
     * at a disconnect, so a hello never carries over to another server.
     */
    private volatile boolean serverHello;

    private final ConcurrentLinkedQueue<ClientActionRequest> incoming = new ConcurrentLinkedQueue<ClientActionRequest>();

    /** Client thread only. A close whose result is read one tick later. */
    private ClientActionRequest afterClose;
    private String closedScreen;
    /** Client thread only. A respawn waiting for the death screen's buttons. */
    private ClientActionRequest respawn;
    private int respawnWaited;
    private int deathScreenTicks;
    private GuiScreen countedScreen;

    /** Client thread only. The one reconnect in progress, which outlives the leave. */
    private Reconnect reconnect;

    /** Client thread only. The client request channel's quit from a world, until the world is unloaded. */
    private ChannelQuit channelQuit;

    private static final class ChannelQuit {
        final WorldLeave leave;
        final WorldLeave.Left left;

        ChannelQuit(WorldLeave leave, WorldLeave.Left left) {
            this.leave = leave;
            this.left = left;
        }
    }

    /**
     * Where a reconnect is. A single-player logout leave passes PAUSING (the pause screen is open,
     * the game does not read as paused yet) and PROVING (paused, the server's marker tasks not
     * both run) between LEAVING and AWAY; every other leave goes from LEAVING to AWAY.
     */
    private enum Stage { LEAVING, PAUSING, PROVING, AWAY, JOINING }

    private static final class Reconnect {
        final ClientActionRequest request;
        /** Single player: the save to reopen. */
        final String folder;
        final String worldName;
        /** Dedicated: the same object, so its resource-pack choice comes back with it. */
        final ServerData server;
        Stage stage = Stage.LEAVING;
        int ticks;
        long leftAtMillis;
        /** JOINING: the world joined is the one this left. The server's hello finishes it. */
        boolean joined;
        /** JOINING, single player: ticks at a menu with no world starting. */
        int idleTicks;
        /** A quit: leave as a reconnect does, then close the game instead of rejoining. */
        boolean quit;
        /**
         * The leave logs the player out: always from a remote server, and in single player only
         * when asked, since there it leaves without the pause menu's quitting packet by default.
         */
        boolean logsOut;
        /**
         * PAUSING and PROVING: the pause screen opened for the leave, when, and the marker tasks
         * queued on the integrated server and run there (counted on the server thread).
         */
        GuiScreen pauseScreen;
        long pauseStartedAtMillis;
        int serverMarkersQueued;
        final java.util.concurrent.atomic.AtomicInteger serverMarkersDone = new java.util.concurrent.atomic.AtomicInteger();
        /** The leave went out after a proven pause, this many milliseconds after the pause screen opened. */
        boolean pausedLeave;
        long leaveWaitMs;

        /** LEAVING: the wait, the connection no longer read, and the packets already received handled. */
        final WorldLeave leave;

        Reconnect(Minecraft mc, ClientActionRequest request, String folder, String worldName, ServerData server) {
            this.request = request;
            this.folder = folder;
            this.worldName = worldName;
            this.server = server;
            this.leave = new WorldLeave(liveLeave(mc));
        }
    }

    @Override
    public void receive(ClientActionRequest request) {
        incoming.add(request);
    }

    /**
     * To a dedicated server at 1.5.0 or later, the local-join secret this client finds in its own
     * game folder, which it shares with the server only on the same computer (ARC-029). Single
     * player needs none: the server knows its host.
     */
    private void sendLocalJoinProof(Minecraft mc) {
        String version = serverVersion;
        if (mc.getIntegratedServer() != null || version == null
                || !ToolkitChannel.atLeast(version, ToolkitChannel.VERSION_1_5_0)
                || !isLoopback(mc.getConnection() == null ? null
                        : mc.getConnection().getNetworkManager().getRemoteAddress())) {
            // Never to a server on another computer: the secret is worth something only here.
            return;
        }
        java.io.File config = ToolkitConfigLoader.getConfigDirectory();
        java.io.File file = config == null ? null
                : new java.io.File(config, ToolkitConfigLoader.LOCAL_JOIN_SECRET_FILE);
        if (file == null || !file.isFile() || file.length() > 64) {
            return;
        }
        try {
            String proof = new String(java.nio.file.Files.readAllBytes(file.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8).trim();
            ToolkitChannel.sendToServer(new com.mahghuuuls.agenttesttoolkit.net.LocalJoinProof(proof));
        } catch (java.io.IOException | RuntimeException unreadable) {
            // No proof, no automatic opening; the owner can still type devtool inbox open.
        }
    }

    static boolean isLoopback(java.net.SocketAddress address) {
        return address instanceof java.net.InetSocketAddress
                && ((java.net.InetSocketAddress) address).getAddress() != null
                && ((java.net.InetSocketAddress) address).getAddress().isLoopbackAddress();
    }

    /**
     * True while a reconnect or quit is under way, the client request channel's quit included: the
     * channel and the server's steps wait for it.
     */
    public boolean isOnReconnect() {
        return reconnect != null || channelQuit != null;
    }

    /**
     * Leaves the world for the client request channel's {@code quit} or {@code leave} with the same leave as
     * {@code client quit} ({@link WorldLeave}), then unloads it: from a remote server with the
     * quitting message, from single player without it, the world saved while its server stops.
     * {@code left} is told then, and the game is not closed here: the channel writes its answer
     * first. While it runs, this client is busy for every other toolkit step.
     *
     * @return false when the leave cannot start: another step of this class is under way, or no world is open
     */
    public boolean startChannelLeave(Minecraft mc, WorldLeave.Left left) {
        if (reconnect != null || channelQuit != null || afterClose != null || respawn != null || mc.world == null) {
            return false;
        }
        channelQuit = new ChannelQuit(new WorldLeave(liveLeave(mc)), left);
        return true;
    }

    /**
     * Gives up a channel quit's leave still under way: the connection is read again and the player
     * stays in the world. Nothing happens once the world was unloaded, or for any other leave.
     */
    public void cancelChannelLeave() {
        if (channelQuit != null) {
            ChannelQuit q = channelQuit;
            channelQuit = null;
            q.leave.cancel();
        }
    }

    /** One tick of the channel quit's leave; the world is unloaded and the channel told in the tick it is ready. */
    private void advanceChannelQuit(final Minecraft mc) {
        ChannelQuit q = channelQuit;
        if (WorldLeave.channelTick(q.leave, q.left, new WorldLeave.Unload() {
            @Override
            public WorldLeave.Unloaded unload() {
                return unloadForChannel(mc);
            }

            @Override
            public void showMenu() {
                showMenuAfterUnload(mc, new GuiMainMenu());
            }

            @Override
            public void menuFailed(Throwable failure) {
                ToolkitLog.error("The menu after the client request channel's quit or leave could not be shown",
                        failure.toString());
            }
        })) {
            if (channelQuit == q) {
                channelQuit = null;
            }
        }
    }

    /**
     * The world unloaded for a channel quit, in this tick: from a remote server as the pause menu's
     * Disconnect does, from single player without the quitting message first, which could let the
     * integrated server stop its own loop before the shutdown the client waits for has run.
     * {@code loadWorld(null)} returns once that server has stopped, its world saved; it blocks the
     * client thread until then, so no deadline of the toolkit can end it.
     */
    private static WorldLeave.Unloaded unloadForChannel(Minecraft mc) {
        net.minecraft.server.integrated.IntegratedServer server = mc.getIntegratedServer();
        try {
            if (server == null) {
                mc.world.sendQuittingDisconnectingPacket();
                mc.loadWorld(null);
                return new WorldLeave.Unloaded(mc.world == null, WorldLeave.SAVED_NOT_APPLICABLE, null);
            }
            mc.loadWorld(null);
            return new WorldLeave.Unloaded(mc.world == null, String.valueOf(server.isServerStopped()), null);
        } catch (RuntimeException failure) {
            ToolkitLog.error("Leaving the world for the client request channel's quit or leave failed", failure.toString());
            return new WorldLeave.Unloaded(mc.world == null, server == null ? WorldLeave.SAVED_NOT_APPLICABLE : "false",
                    failure.getClass().getSimpleName());
        }
    }

    /**
     * A menu after an unload, as the pause menu's Disconnect shows one; every unload of this class
     * goes through here (the channel's quit and leave show the title screen: a quit closes the game
     * right after, a leave stays there). Showing a screen takes the game's focus off play; the focus is let go here as well,
     * also when the screen throws or another mod cancels it, since a frame with the focus on play
     * and no player fails. What the screen threw goes on to the caller; a screen another mod puts in
     * its place is left.
     */
    private static void showMenuAfterUnload(Minecraft mc, GuiScreen menu) {
        try {
            mc.displayGuiScreen(menu);
        } finally {
            mc.setIngameNotInFocus();
        }
    }

    /** The running game for a leave: the world, the connection's reading, its handler queue. */
    private static WorldLeave.Game liveLeave(final Minecraft mc) {
        return new WorldLeave.Game() {
            @Override
            public long nowMillis() {
                return System.currentTimeMillis();
            }

            @Override
            public boolean worldOpen() {
                return mc.world != null;
            }

            /**
             * From the connection's own thread, the thread that queues packet handlers, so the
             * marker runs after all of them and nothing comes between them and the gate; queued
             * from the client thread it would run at once.
             * The marker only sets a flag: leaving inside it would hold the client's task queue
             * while the integrated server stops.
             */
            @Override
            public boolean stopReading(final Runnable drained) {
                final io.netty.channel.Channel channel = mc.getConnection() == null ? null
                        : mc.getConnection().getNetworkManager().channel();
                if (channel == null || !channel.isOpen()) {
                    return false;
                }
                channel.config().setAutoRead(false);
                channel.eventLoop().execute(new Runnable() {
                    @Override
                    public void run() {
                        LeaveGate.close(channel);
                        mc.addScheduledTask(drained);
                    }
                });
                return true;
            }

            @Override
            public void readAgain() {
                final io.netty.channel.Channel channel = mc.getConnection() == null ? null
                        : mc.getConnection().getNetworkManager().channel();
                if (channel == null || !channel.isOpen()) {
                    return;
                }
                channel.eventLoop().execute(new Runnable() {
                    @Override
                    public void run() {
                        LeaveGate.open(channel);
                        channel.config().setAutoRead(true);
                    }
                });
            }
        };
    }

    /** The version the server said hello with; read on the client thread when answering. */
    private volatile String serverVersion;
    /**
     * The version the server of the current connection said hello with; null before its hello and
     * after a disconnect. Kept apart from {@link #serverVersion}, which a reconnect's answer still
     * reads after the leave, so a message only a newer server reads is never sent to another one.
     */
    private volatile String connectedServerVersion;
    private final OpenScreenTeller openScreen = new OpenScreenTeller();

    @Override
    public void serverHello(String version) {
        serverVersion = version;
        connectedServerVersion = version;
        serverHello = true;
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        serverHello = false;
        connectedServerVersion = null;
    }

    /** Sends a step's report, after the screen that is open now when the server does not know it yet. */
    void sendReport(ClientActionReport report) {
        tellOpenScreen();
        ToolkitChannel.sendToServer(report);
    }

    /**
     * The game's chat sends its line first and closes after it. A short run typed there could end
     * before the server heard of the close, and would name the chat as the screen it left open.
     * Only for a chat known to close: another may stay open, as the bed's does.
     * A click on a command's link in the game's chat also sends a line and leaves the chat open: the
     * server then hears so at this tick's end, so only a run that ends sooner says {@code none}.
     */
    @SubscribeEvent
    public void onChatSent(ClientChatEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null && closesAfterSending(mc.currentScreen.getClass())) {
            openScreen.tell(mc.getConnection(), connectedServerVersion, PlayerInput.screenName(null));
        }
    }

    /** The game's chat, and the toolkit's own that hides the history, which closes the same way. */
    static boolean closesAfterSending(Class<?> screen) {
        return screen == GuiChat.class || screen == HistoryHiddenChat.class;
    }

    private void tellOpenScreen() {
        Minecraft mc = Minecraft.getMinecraft();
        openScreen.tell(mc.getConnection(), connectedServerVersion, PlayerInput.screenName(mc.currentScreen));
    }

    /** The version the server of the current connection said hello with; null when it has not. */
    public String connectedServerVersion() {
        return connectedServerVersion;
    }

    /**
     * A join during a rejoin: into the world this left, or somewhere else. Judged here, since a
     * server without the toolkit never says hello; the hello then finishes a right one.
     */
    @SubscribeEvent
    public void onJoinWorld(EntityJoinWorldEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.player == null || event.getEntity() != mc.player) {
            return;
        }
        if (reconnect != null && reconnect.stage == Stage.JOINING && !reconnect.joined) {
            if (isWhereItLeft(mc, reconnect)) {
                reconnect.joined = true;
            } else {
                giveUp(reconnect, "joinedElsewhere");
            }
        }
    }

    /** Same save folder in single player; the same server entry, the object rejoined, otherwise. */
    private static boolean isWhereItLeft(Minecraft mc, Reconnect r) {
        if (r.folder != null) {
            return mc.getIntegratedServer() != null && r.folder.equals(mc.getIntegratedServer().getFolderName());
        }
        return mc.getIntegratedServer() == null && mc.getCurrentServerData() == r.server;
    }

    /** Tells the server whether this client allows actions (REQ-203); back from a reconnect, says so. */
    private void answerHello(Minecraft mc) {
        ToolkitChannel.sendToServer(ClientHello.ofThisBuild(ToolkitConfigLoader.get().isClientAllowActions()));
        sendLocalJoinProof(mc);
        if (reconnect != null && reconnect.stage == Stage.JOINING) {
            if (!reconnect.joined && !isWhereItLeft(mc, reconnect)) {
                giveUp(reconnect, "joinedElsewhere");
                return;
            }
            // Back: the token tells the server this is the client it sent away (ARC-023).
            Reconnect done = reconnect;
            reconnect = null;
            long away = System.currentTimeMillis() - done.leftAtMillis;
            ToolkitLog.write(LogRecord.of(EventType.CLIENT_ACTION)
                    .add("side", "CLIENT")
                    .add("forwardedBy", done.request.getForwardedBy())
                    .add("step", ClientActionRequest.RECONNECT)
                    .add("result", "done")
                    .add("awayMs", away)
                    .add("logout", done.logsOut)
                    .add("leave", done.pausedLeave ? LEAVE_PAUSED : null)
                    .add("leaveWaitMs", done.pausedLeave ? String.valueOf(done.leaveWaitMs) : null)
                    .add("requestTick", done.request.getRequestTick()));
            java.util.Map<String, String> fields = new java.util.LinkedHashMap<String, String>();
            fields.put("awayMs", String.valueOf(away));
            fields.put("logout", String.valueOf(done.logsOut));
            if (done.pausedLeave) {
                fields.put("leave", LEAVE_PAUSED);
                fields.put("leaveWaitMs", String.valueOf(done.leaveWaitMs));
            }
            sendReport(new ClientActionReport(ClientActionRequest.RECONNECT, "done", null,
                    null, null, done.request.getToken(), done.request.getRequestTick())
                    .withFields(serverReadsFields() ? fields : null));
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        tellOpenScreen();
        // Counted per death screen: a new one, after another death, starts from one.
        if (mc.currentScreen instanceof GuiGameOver && mc.currentScreen == countedScreen) {
            deathScreenTicks++;
        } else {
            deathScreenTicks = mc.currentScreen instanceof GuiGameOver ? 1 : 0;
            countedScreen = mc.currentScreen;
        }

        if (serverHello && mc.player != null && mc.getConnection() != null) {
            serverHello = false;
            answerHello(mc);
        }
        if (afterClose != null) {
            ClientActionRequest done = afterClose;
            afterClose = null;
            // Read a tick later: another mod can cancel or replace the close.
            String showing = screenName(mc.currentScreen);
            if (showing.equals(closedScreen)) {
                // Another mod cancelled the close or opened the same screen again.
                finish(done, "failed", "stillOpen", closedScreen, showing);
            } else {
                finish(done, "done", null, closedScreen, showing);
            }
        }
        if (respawn != null) {
            advanceRespawn(mc);
        }
        if (reconnect != null) {
            advanceReconnect(mc);
        }
        if (channelQuit != null) {
            advanceChannelQuit(mc);
        }

        ClientActionRequest request;
        while ((request = incoming.poll()) != null) {
            if (!ToolkitConfigLoader.get().isClientAllowActions()) {
                // The server checks the hello too; this holds if the setting changed since.
                finish(request, "refused", "notAllowed", screenName(mc.currentScreen), null);
            } else if (channelQuit != null) {
                // The client request channel's quit is leaving the world: nothing else starts.
                finish(request, "refused", "busy", screenName(mc.currentScreen), null);
            } else if (reconnect != null && !ClientActionRequest.RECONNECT.equals(request.getStep())) {
                // The server holds other steps back during a leave; this holds if one slipped by.
                finish(request, "refused", "busy", screenName(mc.currentScreen), null);
            } else if (ClientActionRequest.CLOSE.equals(request.getStep())) {
                close(mc, request);
            } else if (ClientActionRequest.RESPAWN.equals(request.getStep())) {
                startRespawn(mc, request);
            } else if (ClientActionRequest.QUIT.equals(request.getStep())) {
                startQuit(mc, request);
            } else {
                startReconnect(mc, request);
            }
        }
    }

    private void close(Minecraft mc, ClientActionRequest request) {
        GuiScreen screen = mc.currentScreen;
        if (afterClose != null) {
            finish(request, "refused", "busy", screenName(screen), null);
            return;
        }
        String refusal = closeRefusal(mc.world != null, screen == null ? null : screen.getClass());
        if (refusal != null) {
            finish(request, "refused", refusal, screenName(screen), null);
            return;
        }
        closedScreen = screenName(screen);
        if (screen instanceof GuiContainer && mc.player != null) {
            // As Escape does in a container: tells the server the container is closed.
            mc.player.closeScreen();
        } else {
            mc.displayGuiScreen(null);
        }
        afterClose = request;
    }

    /**
     * Why closing a screen of this class would be wrong, or null. The death and bed screens
     * reopen themselves; closing the end credits without their own exit would leave the player
     * out of the world; connection and loading screens are not the player's to close. Takes the
     * class, so it is tested without building a screen.
     */
    static String closeRefusal(boolean inWorld, Class<?> screen) {
        if (!inWorld) {
            return "noWorld";
        }
        if (screen == null) {
            return "noScreen";
        }
        if (GuiGameOver.class.isAssignableFrom(screen)) {
            return "deathScreenUseRespawn";
        }
        if (GuiWinGame.class.isAssignableFrom(screen)) {
            return "credits";
        }
        if (GuiSleepMP.class.isAssignableFrom(screen)) {
            return "bedScreen";
        }
        if (GuiConnecting.class.isAssignableFrom(screen) || GuiDownloadTerrain.class.isAssignableFrom(screen)
                || GuiScreenWorking.class.isAssignableFrom(screen)) {
            return "loadingScreen";
        }
        return null;
    }

    private void startRespawn(Minecraft mc, ClientActionRequest request) {
        if (respawn != null) {
            finish(request, "refused", "busy", screenName(mc.currentScreen), null);
            return;
        }
        String refusal = respawnRefusal(mc);
        if (refusal != null && !isWaitable(refusal)) {
            finish(request, "refused", refusal, screenName(mc.currentScreen), null);
            return;
        }
        // A death screen may still be opening when a bundle kills and asks in one breath.
        respawn = request;
        respawnWaited = 0;
        advanceRespawn(mc);
    }

    private void advanceRespawn(Minecraft mc) {
        String refusal = respawnRefusal(mc);
        if (refusal == null && deathScreenTicks >= DEATH_SCREEN_READY_TICKS) {
            ClientActionRequest done = respawn;
            respawn = null;
            String screen = screenName(mc.currentScreen);
            // What the death screen's Respawn button does.
            mc.player.respawnPlayer();
            mc.displayGuiScreen(null);
            finish(done, "done", null, screen, null);
            return;
        }
        boolean waitable = refusal == null || isWaitable(refusal);
        if (!waitable || ++respawnWaited > RESPAWN_WAIT_TICKS) {
            ClientActionRequest given = respawn;
            respawn = null;
            finish(given, "refused", refusal == null ? "timeout" : refusal, screenName(mc.currentScreen), null);
        }
    }

    private static String respawnRefusal(Minecraft mc) {
        return respawnRefusal(mc.world != null && mc.player != null,
                mc.currentScreen instanceof GuiWinGame,
                mc.world != null && mc.world.getWorldInfo().isHardcoreModeEnabled(),
                mc.player != null && mc.player.getHealth() > 0.0F,
                mc.currentScreen instanceof GuiGameOver);
    }

    /**
     * Why a respawn cannot be pressed now, or null when the death screen is open for a dead
     * player. Pure, for tests.
     *
     * <p>The server refuses a living player before sending, since it knows the health at once;
     * the client hears of the death a tick later, so here a positive health, like a death screen
     * not open yet, is something to wait for ({@link #isWaitable}).
     */
    static String respawnRefusal(boolean inWorld, boolean credits, boolean hardcore, boolean healthAboveZero,
                                 boolean deathScreen) {
        if (!inWorld) {
            return "noWorld";
        }
        if (credits) {
            return "credits";
        }
        if (hardcore) {
            // There the same button means Spectate World.
            return "hardcore";
        }
        if (healthAboveZero) {
            return "notDeadYet";
        }
        if (!deathScreen) {
            return "noDeathScreen";
        }
        return null;
    }

    /** Refusals a respawn waits out, up to its limit: the death has not reached this client yet. */
    static boolean isWaitable(String refusal) {
        return "notDeadYet".equals(refusal) || "noDeathScreen".equals(refusal);
    }

    private void startReconnect(Minecraft mc, ClientActionRequest request) {
        if (reconnect != null || channelQuit != null || afterClose != null || respawn != null) {
            // A close or respawn still pending would be answered, or lost, during the leave.
            finish(request, "refused", "busy", screenName(mc.currentScreen), null);
            return;
        }
        String refusal = reconnectRefusal(mc.world != null, mc.isConnectedToRealms(),
                mc.isIntegratedServerRunning(),
                mc.getIntegratedServer() != null && mc.getIntegratedServer().getPublic(),
                mc.getCurrentServerData() != null);
        if (refusal != null) {
            finish(request, "refused", refusal, screenName(mc.currentScreen), null);
            return;
        }
        if (mc.isIntegratedServerRunning()) {
            reconnect = new Reconnect(mc, request, mc.getIntegratedServer().getFolderName(),
                    mc.getIntegratedServer().getWorldName(), null);
            reconnect.logsOut = request.isLogout();
        } else {
            reconnect = new Reconnect(mc, request, null, null, mc.getCurrentServerData());
            reconnect.logsOut = true;
        }
        // Said before leaving, while the server can still hear it.
        java.util.Map<String, String> fields = new java.util.LinkedHashMap<String, String>();
        fields.put("logout", String.valueOf(reconnect.logsOut));
        finish(request, "left", null, screenName(mc.currentScreen), null, fields);
    }

    /**
     * A quit leaves like a reconnect, so the report saying so and the answer to the run that
     * asked go out first, and then closes the game instead of rejoining (ARC-027). The game's own
     * exit path unloads the world, which in single player saves it.
     */
    private void startQuit(Minecraft mc, ClientActionRequest request) {
        if (reconnect != null || channelQuit != null || afterClose != null || respawn != null) {
            finish(request, "refused", "busy", screenName(mc.currentScreen), null);
            return;
        }
        if (mc.world == null) {
            finish(request, "refused", "noWorld", screenName(mc.currentScreen), null);
            return;
        }
        Reconnect q = new Reconnect(mc, request, null, null, null);
        q.quit = true;
        reconnect = q;
        finish(request, "left", null, screenName(mc.currentScreen), null);
    }

    /**
     * Why a reconnect cannot start, or null. Pure, for tests. A world open to LAN would log every
     * other player out when it stops; Realms is not a server this can rejoin.
     */
    static String reconnectRefusal(boolean inWorld, boolean realms, boolean singlePlayer, boolean openToLan,
                                   boolean hasServerData) {
        if (!inWorld) {
            return "noWorld";
        }
        if (realms) {
            return "realms";
        }
        if (singlePlayer) {
            return openToLan ? "openToLan" : null;
        }
        return hasServerData ? null : "noServerData";
    }

    private void advanceReconnect(Minecraft mc) {
        Reconnect r = reconnect;
        r.ticks++;
        if (r.stage == Stage.PAUSING || r.stage == Stage.PROVING) {
            advanceLeavePause(mc, r);
            return;
        }
        if (r.stage == Stage.LEAVING) {
            WorldLeave.Next next = r.leave.tick();
            if (next == WorldLeave.Next.WAIT) {
                return;
            }
            if (next == WorldLeave.Next.LEFT_ALREADY) {
                if (r.quit) {
                    // Left already, by some other route; the game still closes.
                    reconnect = null;
                    mc.shutdown();
                    return;
                }
                // Left already, by some other route.
                r.stage = Stage.AWAY;
                r.ticks = 0;
                r.leftAtMillis = System.currentTimeMillis();
                return;
            }
            if (r.quit) {
                reconnect = null;
                if (!mc.isIntegratedServerRunning()) {
                    // A clean disconnect, as the pause menu's, before the game goes.
                    mc.world.sendQuittingDisconnectingPacket();
                }
                mc.shutdown();
                return;
            }
            if (r.folder == null) {
                // The pause menu's Disconnect, for a remote server.
                mc.world.sendQuittingDisconnectingPacket();
                mc.loadWorld(null);
                showMenuAfterUnload(mc, new GuiMultiplayer(new GuiMainMenu()));
            } else if (r.logsOut) {
                // Single player, asked to log out: pause first, as a person's Save and Quit
                // happens from the pause menu, and leave only once the pause is proven.
                startLeavePause(mc, r);
                return;
            } else {
                // Single player: no quitting packet first. Sending it lets the integrated server
                // notice its host left and stop its loop before the shutdown the client waits
                // for has run, which can hang (FQ35). loadWorld(null) saves and stops it.
                mc.loadWorld(null);
                showMenuAfterUnload(mc, new GuiMainMenu());
            }
            r.stage = Stage.AWAY;
            r.ticks = 0;
            r.leftAtMillis = System.currentTimeMillis();
            return;
        }
        long elapsed = System.currentTimeMillis() - r.leftAtMillis;
        long deadline = r.request.getAwaySeconds() * 1000L + REJOIN_DEADLINE_MS;
        if (r.stage == Stage.AWAY) {
            // Any menu: a modpack's own title screen replaces the vanilla one.
            boolean atMenu = mc.world == null && mc.getIntegratedServer() == null && mc.currentScreen != null
                    && isMenuScreen(mc.currentScreen.getClass());
            if (atMenu && r.ticks >= REJOIN_SETTLE_TICKS && elapsed >= r.request.getAwaySeconds() * 1000L) {
                rejoin(mc, r);
            } else if (elapsed > deadline) {
                giveUp(r, mc.world != null ? "joinedElsewhere" : "notAtMenu");
            }
            return;
        }
        // JOINING: the server's hello finishes it; a failed connection or the deadline gives it up.
        boolean worldLoading = r.folder != null && mc.getIntegratedServer() != null;
        if (mc.currentScreen instanceof GuiDisconnected) {
            giveUp(r, "connectFailed");
        } else if (r.folder != null && !worldLoading && mc.world == null && mc.currentScreen != null
                && isMenuScreen(mc.currentScreen.getClass())
                && !(mc.currentScreen instanceof net.minecraftforge.fml.client.GuiOldSaveLoadConfirm)
                && ++r.idleTicks >= LOAD_ABORT_TICKS) {
            // The world never started, or a Forge startup question was answered with cancel.
            giveUp(r, com.mahghuuuls.agenttesttoolkit.client.menu.MenuChannel.REASON_LOAD_ABORTED);
        } else if (elapsed > deadline + (worldLoading ? WORLD_LOAD_EXTRA_MS : 0L)) {
            giveUp(r, "timeout");
        }
    }

    /** {@code leave} on the records of a logout leave that went out, or ended, with the game paused. */
    static final String LEAVE_PAUSED = "paused";
    /** {@code leave} on the record of a logout leave that ended before the game read as paused. */
    static final String LEAVE_NOT_PAUSED = "notPaused";

    /** Opens the pause screen; the next ticks wait for the game to read as paused. */
    private static void startLeavePause(Minecraft mc, Reconnect r) {
        r.pauseScreen = new LeavePauseScreen();
        r.stage = Stage.PAUSING;
        r.pauseStartedAtMillis = System.currentTimeMillis();
        mc.displayGuiScreen(r.pauseScreen);
    }

    /**
     * One tick of the pause before the single-player logout leave. Without the pause, the
     * integrated server could see the quitting packet in its own network step and stop itself
     * while the client waits for the shutdown it asked for, and the client would wait forever.
     */
    private void advanceLeavePause(Minecraft mc, Reconnect r) {
        long waited = System.currentTimeMillis() - r.pauseStartedAtMillis;
        LeaveStep.Next next = LeaveStep.next(r.stage == Stage.PROVING,
                mc.world != null && mc.getIntegratedServer() != null,
                r.pauseScreen != null && mc.currentScreen == r.pauseScreen, mc.isGamePaused(),
                r.serverMarkersQueued, r.serverMarkersDone.get(), waited);
        switch (next) {
            case PROVE:
                r.stage = Stage.PROVING;
                queueServerMarker(mc, r);
                return;
            case QUEUE_SECOND:
                queueServerMarker(mc, r);
                return;
            case LEAVE:
                r.pausedLeave = true;
                r.leaveWaitMs = waited;
                // What the pause menu's Save and Quit does, all in this one tick: a later tick
                // would let the client find the closed connection and leave by itself first.
                mc.world.sendQuittingDisconnectingPacket();
                mc.loadWorld(null);
                showMenuAfterUnload(mc, new GuiMainMenu());
                r.stage = Stage.AWAY;
                r.ticks = 0;
                r.leftAtMillis = System.currentTimeMillis();
                return;
            case TIMEOUT:
                if (mc.currentScreen == r.pauseScreen) {
                    mc.displayGuiScreen(null);
                }
                endLeave(mc, r, "leaveTimeout", waited);
                return;
            case INTERRUPTED:
                endLeave(mc, r, "leaveInterrupted", waited);
                return;
            default:
                // WAIT
        }
    }

    /**
     * Queues a marker task on the integrated server; it only counts that it ran. With no server
     * any more, nothing is queued, and the next tick reads the world as gone.
     */
    private static void queueServerMarker(Minecraft mc, final Reconnect r) {
        net.minecraft.server.integrated.IntegratedServer server = mc.getIntegratedServer();
        if (server == null) {
            return;
        }
        r.serverMarkersQueued++;
        server.addScheduledTask(new Runnable() {
            @Override
            public void run() {
                r.serverMarkersDone.incrementAndGet();
            }
        });
    }

    /**
     * The logout leave is given up before anything was sent. While the client is still connected,
     * the player stays in the world, the connection is read again, and the failure is reported.
     * When the player has already left there is no connection to report on, so only the client's
     * own record has it; the server saw an ordinary logout.
     */
    private void endLeave(Minecraft mc, Reconnect r, String reason, long waited) {
        reconnect = null;
        boolean connected = mc.getConnection() != null;
        r.leave.cancel();
        java.util.Map<String, String> fields = new java.util.LinkedHashMap<String, String>();
        fields.put("logout", "true");
        // What the game really was when the leave ended: paused, or never read as paused.
        fields.put("leave", r.stage == Stage.PROVING ? LEAVE_PAUSED : LEAVE_NOT_PAUSED);
        fields.put("leaveWaitMs", String.valueOf(waited));
        if (connected) {
            finish(r.request, "failed", reason, screenName(mc.currentScreen), null, fields);
        } else {
            record(r.request, "failed", reason, screenName(mc.currentScreen), null, fields);
        }
    }


    /**
     * Whether a screen shown with no world is a menu to rejoin from: anything but the screens of
     * connecting, loading and a lost connection. Takes the class, so it is tested without one.
     */
    public static boolean isMenuScreen(Class<?> screen) {
        return !(GuiConnecting.class.isAssignableFrom(screen) || GuiScreenWorking.class.isAssignableFrom(screen)
                || GuiDownloadTerrain.class.isAssignableFrom(screen) || GuiDisconnected.class.isAssignableFrom(screen));
    }

    private void rejoin(Minecraft mc, Reconnect r) {
        r.stage = Stage.JOINING;
        r.ticks = 0;
        if (r.server != null) {
            mc.displayGuiScreen(new GuiConnecting(new GuiMultiplayer(new GuiMainMenu()), mc, r.server));
            return;
        }
        WorldSummary summary = null;
        try {
            if (mc.getSaveLoader().canLoadWorld(r.folder)) {
                for (WorldSummary candidate : mc.getSaveLoader().getSaveList()) {
                    if (r.folder.equals(candidate.getFileName())) {
                        summary = candidate;
                        break;
                    }
                }
            }
        } catch (Exception unreadable) {
            summary = null;
        }
        if (summary == null) {
            giveUp(r, "saveNotFound");
            return;
        }
        // As the world list does; it falls back to level.dat_old and handles Forge's own prompts.
        FMLClientHandler.instance().tryLoadExistingWorld(new GuiWorldSelection(new GuiMainMenu()), summary);
    }

    /** The reconnect ends without a return; the server cannot be told, it is not reachable. */
    private void giveUp(Reconnect r, String reason) {
        reconnect = null;
        ToolkitLog.write(LogRecord.of(EventType.CLIENT_ACTION)
                .add("side", "CLIENT")
                .add("forwardedBy", r.request.getForwardedBy())
                .add("step", ClientActionRequest.RECONNECT)
                .add("result", "failed")
                .add("reason", reason)
                .add("detail", com.mahghuuuls.agenttesttoolkit.client.menu.MenuChannel.REASON_LOAD_ABORTED.equals(reason)
                        ? com.mahghuuuls.agenttesttoolkit.client.menu.MenuChannel.abortDetail() : null)
                .add("folder", r.folder)
                .add("requestTick", r.request.getRequestTick()));
    }

    /** The open screen's class, bounded so a long modded name still fits a report. */
    private static String screenName(GuiScreen screen) {
        if (screen == null) {
            return "none";
        }
        String name = screen.getClass().getName();
        return name.length() <= 128 ? name : name.substring(name.length() - 128);
    }

    /** One record on the client, one report to the server. */
    private void finish(ClientActionRequest request, String result, String reason, String screen,
                        String showing) {
        finish(request, result, reason, screen, showing, null);
    }

    /**
     * With fields: in the client's record always, in the report only to a server that reads
     * them, since an older one would not expect the extra bytes.
     */
    private void finish(ClientActionRequest request, String result, String reason, String screen,
                        String showing, java.util.Map<String, String> fields) {
        record(request, result, reason, screen, showing, fields);
        sendReport(new ClientActionReport(
                request.getStep(), result, reason, screen, showing, null, request.getRequestTick())
                .withFields(serverReadsFields() ? fields : null));
    }

    /** The client's own record of a step, without a report. */
    private static void record(ClientActionRequest request, String result, String reason, String screen,
                               String showing, java.util.Map<String, String> fields) {
        LogRecord record = LogRecord.of(EventType.CLIENT_ACTION)
                .add("side", "CLIENT")
                // Only a step sent from another player's command carries a name.
                .add("forwardedBy", request.getForwardedBy())
                .add("step", request.getStep())
                .add("result", result)
                .add("reason", reason)
                .add("screen", screen)
                .add("showing", showing);
        if (fields != null) {
            for (java.util.Map.Entry<String, String> field : fields.entrySet()) {
                record.add(field.getKey(), field.getValue());
            }
        }
        record.add("requestTick", request.getRequestTick());
        ToolkitLog.write(record);
    }

    /** The server said hello with 1.7.0 or later, so a report may carry extra fields. */
    private boolean serverReadsFields() {
        String version = serverVersion;
        return version != null && ToolkitChannel.atLeast(version, ToolkitChannel.VERSION_1_7_0);
    }
}
