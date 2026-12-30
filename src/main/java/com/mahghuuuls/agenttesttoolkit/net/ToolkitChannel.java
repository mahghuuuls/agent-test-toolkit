package com.mahghuuuls.agenttesttoolkit.net;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetworkManager;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.handshake.NetworkDispatcher;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

import java.util.Map;

/**
 * The toolkit's one network channel (ARC-017), shared code.
 *
 * <p>Nothing here references a client class: the client side installs a {@link ClientReceiver}
 * through {@code ClientProxy}, and on a dedicated server none exists. The server sends only to
 * a client whose mod list shows the toolkit, so a client without it is never sent a message
 * it cannot read, and still joins ({@code acceptableRemoteVersions = "*"}, REQ-188).
 */
public final class ToolkitChannel {

    public static final String NAME = "agenttesttoolkit";
    static final String MOD_ID = com.mahghuuuls.agenttesttoolkit.Tags.MOD_ID;

    /** What the client does with a request. Installed only on a client. */
    public interface ClientReceiver {
        void receive(ScreenshotRequest request);
    }

    /** What the client does with a lifecycle step (ARC-022). Installed only on a client. */
    public interface ActionReceiver {
        void receive(ClientActionRequest request);

        /** The server said it understands client actions; answer with a hello. Network thread. */
        void serverHello(String serverVersion);
    }

    /** What the client does with a player action. Installed only on a client. */
    public interface PlayerActionReceiver {
        void receive(PlayerActionRequest request);
    }

    /** What the client does with an input step. Installed only on a client. Network thread. */
    public interface InputReceiver {
        void receive(InputRequest request);
    }

    /** What the client does with a step on the open screen. Installed only on a client. Network thread. */
    public interface ScreenReceiver {
        void receive(ScreenRequest request);
    }

    /** What the client does with the prompt panel. Installed only on a client. Network thread. */
    public interface PanelReceiver {
        void receive(PromptPanelMessage message);
    }

    /** What the server does with a picture report. Server thread, current player. */
    public interface ReportReceiver {
        void receive(EntityPlayerMP player, ScreenshotReport report);

        /** What the client measured in a picture; comes before that picture's own report. */
        void receive(EntityPlayerMP player, PictureReport report);
    }

    /** What the server does with the class of a client's open screen. Server thread, player online. */
    public interface OpenScreenReceiver {
        void receive(java.util.UUID player, String screen);
    }

    /** What the client does with a notice. Installed only on a client. Network thread. */
    public interface NoticeReceiver {
        void receive(ToolkitNotice notice);
    }

    /** What the client does with a watch for a line of its own log. Installed only on a client. Network thread. */
    public interface LogWatchReceiver {
        void receive(LogWatchRequest request);
    }

    /** What the client does with the state of its player's own tour. Installed only on a client. Network thread. */
    public interface WalkReceiver {
        void receive(WalkState state);
    }

    /** What the server does with a client's matched log line. Server thread, current player. */
    public interface LogWatchReportReceiver {
        void receive(EntityPlayerMP player, LogWatchReport report);
    }

    private static volatile SimpleNetworkWrapper channel;
    private static volatile ReportReceiver reportReceiver;
    private static volatile OpenScreenReceiver openScreenReceiver;
    private static volatile NoticeReceiver noticeReceiver;
    private static volatile ClientReceiver receiver;
    private static volatile ActionReceiver actionReceiver;
    private static volatile PlayerActionReceiver playerActionReceiver;
    private static volatile InputReceiver inputReceiver;
    private static volatile ScreenReceiver screenReceiver;
    private static volatile PanelReceiver panelReceiver;
    private static volatile LogWatchReceiver logWatchReceiver;
    private static volatile WalkReceiver walkReceiver;
    private static volatile LogWatchReportReceiver logWatchReportReceiver;

    private ToolkitChannel() {
    }

    /** Called once at pre-initialisation, on both sides. */
    public static void register() {
        SimpleNetworkWrapper wrapper = NetworkRegistry.INSTANCE.newSimpleChannel(NAME);
        wrapper.registerMessage(new ScreenshotRequest.Handler(), ScreenshotRequest.class, 0, Side.CLIENT);
        wrapper.registerMessage(new ClientActionRequest.Handler(), ClientActionRequest.class, 1, Side.CLIENT);
        wrapper.registerMessage(new ClientHello.Handler(), ClientHello.class, 2, Side.SERVER);
        wrapper.registerMessage(new ClientActionReport.Handler(), ClientActionReport.class, 3, Side.SERVER);
        wrapper.registerMessage(new ServerHello.Handler(), ServerHello.class, 4, Side.CLIENT);
        wrapper.registerMessage(new LocalJoinProof.Handler(), LocalJoinProof.class, 5, Side.SERVER);
        wrapper.registerMessage(new PlayerActionRequest.Handler(), PlayerActionRequest.class, 6, Side.CLIENT);
        wrapper.registerMessage(new PromptPanelMessage.Handler(), PromptPanelMessage.class, 7, Side.CLIENT);
        wrapper.registerMessage(new InputRequest.Handler(), InputRequest.class, 8, Side.CLIENT);
        wrapper.registerMessage(new ScreenRequest.Handler(), ScreenRequest.class, 9, Side.CLIENT);
        wrapper.registerMessage(new ScreenshotReport.Handler(), ScreenshotReport.class, 10, Side.SERVER);
        wrapper.registerMessage(new ToolkitNotice.Handler(), ToolkitNotice.class, 11, Side.CLIENT);
        wrapper.registerMessage(new LogWatchRequest.Handler(), LogWatchRequest.class, 12, Side.CLIENT);
        wrapper.registerMessage(new LogWatchReport.Handler(), LogWatchReport.class, 13, Side.SERVER);
        wrapper.registerMessage(new PictureReport.Handler(), PictureReport.class, 14, Side.SERVER);
        wrapper.registerMessage(new OpenScreenReport.Handler(), OpenScreenReport.class, 15, Side.SERVER);
        wrapper.registerMessage(new WalkState.Handler(), WalkState.class, 16, Side.CLIENT);
        wrapper.registerMessage(new WalkPress.Handler(), WalkPress.class, 17, Side.SERVER);
        channel = wrapper;
    }

    public static void setReportReceiver(ReportReceiver receiver) {
        reportReceiver = receiver;
    }

    static ReportReceiver reportReceiver() {
        return reportReceiver;
    }

    public static void setOpenScreenReceiver(OpenScreenReceiver receiver) {
        openScreenReceiver = receiver;
    }

    static OpenScreenReceiver openScreenReceiver() {
        return openScreenReceiver;
    }

    public static void setNoticeReceiver(NoticeReceiver receiver) {
        noticeReceiver = receiver;
    }

    static NoticeReceiver noticeReceiver() {
        return noticeReceiver;
    }

    public static void setLogWatchReceiver(LogWatchReceiver receiver) {
        logWatchReceiver = receiver;
    }

    static LogWatchReceiver logWatchReceiver() {
        return logWatchReceiver;
    }

    public static void setWalkReceiver(WalkReceiver receiver) {
        walkReceiver = receiver;
    }

    static WalkReceiver walkReceiver() {
        return walkReceiver;
    }

    public static void setLogWatchReportReceiver(LogWatchReportReceiver receiver) {
        logWatchReportReceiver = receiver;
    }

    static LogWatchReportReceiver logWatchReportReceiver() {
        return logWatchReportReceiver;
    }

    public static void setPlayerActionReceiver(PlayerActionReceiver receiver) {
        playerActionReceiver = receiver;
    }

    static PlayerActionReceiver playerActionReceiver() {
        return playerActionReceiver;
    }

    public static void setInputReceiver(InputReceiver receiver) {
        inputReceiver = receiver;
    }

    static InputReceiver inputReceiver() {
        return inputReceiver;
    }

    public static void setScreenReceiver(ScreenReceiver receiver) {
        screenReceiver = receiver;
    }

    static ScreenReceiver screenReceiver() {
        return screenReceiver;
    }

    public static void setPanelReceiver(PanelReceiver receiver) {
        panelReceiver = receiver;
    }

    static PanelReceiver panelReceiver() {
        return panelReceiver;
    }

    public static void setClientReceiver(ClientReceiver clientReceiver) {
        receiver = clientReceiver;
    }

    static ClientReceiver clientReceiver() {
        return receiver;
    }

    public static void setActionReceiver(ActionReceiver receiver) {
        actionReceiver = receiver;
    }

    static ActionReceiver actionReceiver() {
        return actionReceiver;
    }

    /**
     * Whether this player's client can read the toolkit's messages: the integrated server's
     * own host shares the process, and any other client must list the toolkit in its handshake.
     */
    public static boolean canReceive(EntityPlayerMP player) {
        if (!hasRealConnection(player)) {
            return false;
        }
        NetworkManager manager = player.connection.getNetworkManager();
        NetworkDispatcher dispatcher = NetworkDispatcher.get(manager);
        return hasToolkit(dispatcher == null ? null : dispatcher.getModList(), manager.isLocalChannel());
    }

    /** The first toolkit version that reads {@link ServerHello} and the client-action messages. */
    static final int[] FIRST_ACTIONS_VERSION = {1, 4, 0};

    /**
     * Whether this player's client understands the client-action messages. An older toolkit has
     * no handler for them and would drop the connection with a decoding error, so the server
     * says {@link ServerHello} only when this is true. The host of single player is this very
     * build. Server side only: there the handshake's mod list is the client's real one, while a
     * client's copy of the server's list stays empty in 1.12.2.
     */
    public static boolean clientSpeaksActions(EntityPlayerMP player) {
        if (!hasRealConnection(player)) {
            return false;
        }
        NetworkManager manager = player.connection.getNetworkManager();
        NetworkDispatcher dispatcher = NetworkDispatcher.get(manager);
        return speaksActions(dispatcher == null ? null : dispatcher.getModList(), manager.isLocalChannel());
    }

    /** The decision of {@link #clientSpeaksActions}, apart from the connection, for tests. */
    static boolean speaksActions(Map<String, String> mods, boolean localChannel) {
        if (localChannel) {
            return true;
        }
        String version = mods == null ? null : mods.get(MOD_ID);
        return version != null && atLeast(version, FIRST_ACTIONS_VERSION);
    }

    /** 1.5.0: a client that takes `quit`, and a server that reads a local-join proof. */
    public static final int[] VERSION_1_5_0 = {1, 5, 0};

    /**
     * 1.7.0: a client that reads player actions, and a server that reads the extra fields of a
     * report. An older client has no handler for the player-action message and would drop the
     * connection on it.
     */
    public static final int[] VERSION_1_7_0 = {1, 7, 0};

    /**
     * 1.8.0: a client that reads a screenshot's {@code hide}. An older client would take the
     * picture with the chat and HUD it was asked to leave out, so it is refused instead.
     */
    public static final int[] VERSION_1_8_0 = {1, 8, 0};

    /**
     * 1.9.0: a client that reads the input, screen and prompt-panel messages. An older client has
     * no handler for them and would drop the connection on one, so it is refused instead.
     */
    public static final int[] VERSION_1_9_0 = {1, 9, 0};

    /**
     * 1.10.0: a client that reads notices and reports its saved pictures. An older client has no
     * handler for a notice and would drop the connection on one, and was never asked to report.
     */
    public static final int[] VERSION_1_10_0 = {1, 10, 0};

    /**
     * 1.11.0: a client that reads the log watch message, the hover, pointer, typing and config
     * screen steps, a click's {@code route=}, and the trailing {@code forwardedBy} of the step
     * messages. An older client has no handler for the log watch and does not parse the new step
     * words, so it is refused at once instead, and the trailing field is never written to it.
     */
    public static final int[] VERSION_1_11_0 = {1, 11, 0};

    /**
     * 1.12.0: a client that parses a hover's {@code probe=}, the {@code camera} and {@code hud}
     * steps, and reports the fields they add. An older client would answer those words
     * {@code badArguments}, so it is refused at once with the versions instead, and the new report
     * fields go only to a server that reads them.
     */
    public static final int[] VERSION_1_12_0 = {1, 12, 0};

    /**
     * 1.13.0: a server that reads the report fields of a refused button click and of the game's own
     * and forced focus, so those fields go only to a server that said hello with this version, and
     * that reads a client step's picture report ({@link #reportsStepPictures}). The
     * client words that need a 1.13.0 client are gated on this version by the change that adds each
     * word, so an older client is refused at once with the versions rather than answering
     * {@code badArguments}.
     */
    public static final int[] VERSION_1_13_0 = {1, 13, 0};

    /**
     * 1.14.0: a client that records its own input, sounds, particles, camera and frames, reads a
     * body's pose, and takes a picture with the measuring, burst, camera and clip options. A
     * word that needs it must be refused to an older client before anything is sent.
     */
    public static final int[] VERSION_1_14_0 = {1, 14, 0};

    /**
     * 1.15.0: a server that reads whether the game held the person's mouse and which holds a step
     * ended, that takes a hover's first answer as its start rather than its end, and that keeps the
     * class of the client's open screen.
     */
    public static final int[] VERSION_1_15_0 = {1, 15, 0};

    /**
     * 1.16.0: a client that says how much land a picture had, waits for the land around a place, and
     * waits for a number of drawn players. A word that needs it is refused to an older client before
     * anything is sent or anyone is moved, and the new report fields go only to a server that reads
     * them.
     */
    public static final int[] VERSION_1_16_0 = {1, 16, 0};

    /** 1.17.0: a client that reads a key's name in quotes. */
    public static final int[] VERSION_1_17_0 = {1, 17, 0};

    /** Whether a client or server that said hello with this version is at least that version; null is no hello. */
    public static boolean saidAtLeast(String helloVersion, int[] minimum) {
        return helloVersion != null && atLeast(helloVersion, minimum);
    }

    /** A version as a person reads it, such as {@code 1.9.0}. */
    public static String versionText(int[] version) {
        StringBuilder out = new StringBuilder();
        for (int part : version) {
            out.append(out.length() == 0 ? "" : ".").append(part);
        }
        return out.toString();
    }

    /** Numeric parts compared in order; anything unreadable counts as older. */
    public static boolean atLeast(String version, int[] minimum) {
        String[] parts = version.split("[.-]");
        for (int i = 0; i < minimum.length; i++) {
            int value;
            try {
                value = i < parts.length ? Integer.parseInt(parts[i]) : 0;
            } catch (NumberFormatException notNumeric) {
                return false;
            }
            if (value != minimum[i]) {
                return value > minimum[i];
            }
        }
        return true;
    }

    /** A player with a network channel behind it; another mod's fake player has none. */
    private static boolean hasRealConnection(EntityPlayerMP player) {
        return player != null && !(player instanceof net.minecraftforge.common.util.FakePlayer)
                && player.connection != null && player.connection.getNetworkManager() != null
                && player.connection.getNetworkManager().channel() != null;
    }

    /** The decision of {@link #canReceive}, apart from the connection so it is tested without one. */
    static boolean hasToolkit(Map<String, String> modList, boolean localChannel) {
        return localChannel || (modList != null && modList.containsKey(MOD_ID));
    }

    /** Sends a request. The caller has checked {@link #canReceive} first. */
    public static void send(ScreenshotRequest request, EntityPlayerMP player) {
        channel.sendTo(request, player);
    }

    /**
     * Sends a lifecycle step. The caller has checked {@link #canReceive} first. The trailing
     * {@code forwardedBy} goes only to a client that reads it.
     */
    public static void send(ClientActionRequest request, EntityPlayerMP player) {
        request.keepForwardedByFor(ClientCapabilities.helloVersion(player));
        channel.sendTo(request, player);
    }

    /**
     * Sends a player action. The caller has checked the client said hello at 1.7.0 or later. The
     * trailing {@code forwardedBy} goes only to a client that reads it.
     */
    public static void send(PlayerActionRequest request, EntityPlayerMP player) {
        request.keepForwardedByFor(ClientCapabilities.helloVersion(player));
        channel.sendTo(request, player);
    }

    /**
     * Sends an input step, only to a client that said hello with 1.9.0 or later: an older one has
     * no handler for it and would drop the connection. False when it was not sent; the command
     * has refused such a client earlier, with the versions in its message.
     */
    public static boolean send(InputRequest request, EntityPlayerMP player) {
        request.keepForwardedByFor(ClientCapabilities.helloVersion(player));
        return sendTo19(request, player);
    }

    /** Sends a step on the open screen, under the same rule as {@link #send(InputRequest, EntityPlayerMP)}. */
    public static boolean send(ScreenRequest request, EntityPlayerMP player) {
        request.keepForwardedByFor(ClientCapabilities.helloVersion(player));
        return sendTo19(request, player);
    }

    /** Sends the prompt panel, under the same rule as {@link #send(InputRequest, EntityPlayerMP)}. */
    public static boolean send(PromptPanelMessage message, EntityPlayerMP player) {
        return sendTo19(message, player);
    }

    private static boolean sendTo19(net.minecraftforge.fml.common.network.simpleimpl.IMessage message,
                                    EntityPlayerMP player) {
        if (!readsNewMessages(ClientCapabilities.helloVersion(player))) {
            return false;
        }
        channel.sendTo(message, player);
        return true;
    }

    /** Whether a client that said hello with this version reads the 1.9.0 messages; null is no hello. */
    public static boolean readsNewMessages(String helloVersion) {
        return helloVersion != null && atLeast(helloVersion, VERSION_1_9_0);
    }

    /**
     * Sends a notice, only to a client that said hello with 1.10.0 or later: an older one has no
     * handler for it and would drop the connection. False when it was not sent.
     */
    public static boolean send(ToolkitNotice notice, EntityPlayerMP player) {
        if (!readsNoticesAndSendsReports(ClientCapabilities.helloVersion(player))) {
            return false;
        }
        channel.sendTo(notice, player);
        return true;
    }

    /**
     * Whether a client that said hello with this version reads notices and sends picture reports;
     * null is no hello. The server also ignores a picture report from a client this says no to.
     *
     * <p>The other direction holds as well: a 1.10.0 client sends a {@link ScreenshotReport} only
     * to a server whose hello said 1.10.0 or newer, since an older server has no handler for it
     * and would drop the connection on it.
     */
    public static boolean readsNoticesAndSendsReports(String helloVersion) {
        return helloVersion != null && atLeast(helloVersion, VERSION_1_10_0);
    }

    /**
     * Whether a client or server that said hello with this version reports, or awaits, the picture
     * a client step takes ({@code screenshot=} on a step, or a hover's last-tick picture); null is
     * no hello. A 1.13.0 client sends that report only to a 1.13.0 server, so an older server,
     * which never asked for it, gets no new traffic from it; and a server waits for it only from a
     * 1.13.0 client, since an older one never sends it.
     */
    public static boolean reportsStepPictures(String helloVersion) {
        return saidAtLeast(helloVersion, VERSION_1_13_0);
    }

    /** Whether a client that said hello with this version reads a picture's options and measures it: from 1.14.0. */
    public static boolean measuresPictures(String helloVersion) {
        return saidAtLeast(helloVersion, VERSION_1_14_0);
    }

    /**
     * Sends a watch for a line of the client's own log, only to a client that said hello with
     * 1.11.0 or later: an older one has no handler for it and would drop the connection. False when
     * it was not sent.
     */
    public static boolean send(LogWatchRequest request, EntityPlayerMP player) {
        if (!saidAtLeast(ClientCapabilities.helloVersion(player), VERSION_1_11_0)) {
            return false;
        }
        channel.sendTo(request, player);
        return true;
    }

    /** Server to client: where the player's own tour stands. Only to one that said hello with 1.17.0 or later. */
    public static void send(WalkState state, EntityPlayerMP player) {
        if (saidAtLeast(ClientCapabilities.helloVersion(player), VERSION_1_17_0)) {
            channel.sendTo(state, player);
        }
    }

    /** Server to client: the server's hello. The caller has checked {@link #clientSpeaksActions}. */
    public static void send(ServerHello hello, EntityPlayerMP player) {
        channel.sendTo(hello, player);
    }

    /** Client to server: a hello or a report. Called only on a client. */
    public static void sendToServer(net.minecraftforge.fml.common.network.simpleimpl.IMessage message) {
        SimpleNetworkWrapper current = channel;
        if (current != null) {
            current.sendToServer(message);
        }
    }
}
