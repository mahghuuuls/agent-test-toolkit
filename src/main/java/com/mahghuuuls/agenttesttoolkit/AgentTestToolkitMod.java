package com.mahghuuuls.agenttesttoolkit;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleRegistry;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleTicker;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.command.DevToolCommand;
import com.mahghuuuls.agenttesttoolkit.command.JoinAutomation;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.observe.BlockPlaceObserver;
import com.mahghuuuls.agenttesttoolkit.observe.DiscreteActionObserver;
import com.mahghuuuls.agenttesttoolkit.observe.EntitySpawnObserver;
import com.mahghuuuls.agenttesttoolkit.observe.damage.DamageObserver;
import com.mahghuuuls.agenttesttoolkit.proxy.CommonProxy;
import com.mahghuuuls.agenttesttoolkit.session.OperatorLogoutListener;
import com.mahghuuuls.agenttesttoolkit.session.SessionTicker;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppedEvent;

import java.util.List;

/**
 * Entry point.
 *
 * <p>{@code acceptableRemoteVersions = "*"} is deliberate: the toolkit is required on the
 * server and optional on the client, and a client without it must still be able to connect.
 * Without this attribute Forge would refuse such a client, which would make the toolkit
 * unusable for testing against a dedicated server.
 */
@Mod(
        modid = Tags.MOD_ID,
        name = Tags.MOD_NAME,
        version = Tags.VERSION,
        acceptableRemoteVersions = "*",
        // Ordering only, with no version: Baubles is optional (ARC-018).
        dependencies = "after:baubles"
)
public class AgentTestToolkitMod {

    /**
     * The client class is named as a string, never referenced as a type from common
     * code, so a dedicated server never attempts to load it.
     *
     * <p>{@link CommonProxy} is imported because it is common. {@code ClientProxy} deliberately
     * is not, and must never be: importing it here would put a client only class on the
     * server's load path and stop a dedicated server booting.
     */
    @SidedProxy(
            clientSide = "com.mahghuuuls.agenttesttoolkit.proxy.ClientProxy",
            serverSide = "com.mahghuuuls.agenttesttoolkit.proxy.CommonProxy")
    public static CommonProxy proxy;

    /** Held so its pending correlations can be discarded when the server stops. */
    private DamageObserver damageObserver;

    @Mod.EventHandler
    public void construct(net.minecraftforge.fml.common.event.FMLConstructionEvent event) {
        proxy.constructed();
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        // First, so an error written from here on by a thread outside the server's says the side
        // of the process it runs in.
        com.mahghuuuls.agenttesttoolkit.logging.RecordContext.setPhysicalClient(event.getSide().isClient());

        // Both loaders return their problems rather than logging as they go, so that the one
        // startup record can be written first and carry the bundle count. ToolkitStartup owns
        // that ordering and is tested directly.
        List<String> configProblems =
                ToolkitConfigLoader.load(event.getModConfigurationDirectory());

        // Bundles load after configuration, since the bundles directory sits inside the
        // toolkit configuration directory that the loader establishes.
        BundleRegistry.LoadReport bundles = Bundles.reload();

        // The channel is registered on both sides before any connection exists (ARC-017).
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.register();

        ToolkitStartup.announce(Tags.VERSION, bundles, configProblems);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        // Subscribed once and never unsubscribed. The resting cost is a null check, and
        // always-registered handlers remove a whole class of lifecycle bug.
        damageObserver = new DamageObserver();

        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.files.FileTicker());
        if (event.getSide().isClient()) {
            com.mahghuuuls.agenttesttoolkit.files.FileKeeper.drainWhenTheGameCloses();
        }
        MinecraftForge.EVENT_BUS.register(new SessionTicker());
        // Before any world loads: Forge hands back the land a killed server held only to a mod that
        // has answered for it by then.
        com.mahghuuuls.agenttesttoolkit.land.GameGround.install(this);
        com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder.setLandAsleep(
                com.mahghuuuls.agenttesttoolkit.land.Lands::asleepDuring);
        // Holds run at the tick's end, at a higher priority than the bundles, so a bundle waiting
        // for a hold sees it end in the same tick.
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.hold.HoldTicker());
        // After the holds of the same tick: a tour reads there whether its player is still held.
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.tour.TourTicker());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.walk.WalkTicker());
        // The client steps held for a teleport are checked by the bundle ticker just before the
        // bundles advance, so a step sent in a tick is seen sent by the bundle waiting on it in that
        // same tick; a leaving player's held steps are dropped.
        MinecraftForge.EVENT_BUS.register(new BundleTicker(new Runnable() {
            @Override
            public void run() {
                com.mahghuuuls.agenttesttoolkit.wait.DeferredSends.tickGame();
            }
        }));
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.wait.DeferredSends.LogoutListener());
        // Last at the tick's end: the server learns where the steps of this tick put a player.
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.net.TeleportArrival());
        MinecraftForge.EVENT_BUS.register(new BlockPlaceObserver());
        MinecraftForge.EVENT_BUS.register(new DiscreteActionObserver());
        // Always on, outside every logging category: an operator's death stops the bundles it runs.
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.observe.OperatorDeathObserver());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.observe.ItemPickupObserver());
        MinecraftForge.EVENT_BUS.register(new EntitySpawnObserver());
        // Adds itself to each server world as it loads; Forge has no event for an entity leaving.
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.observe.RemovalListener());
        MinecraftForge.EVENT_BUS.register(damageObserver);
        com.mahghuuuls.agenttesttoolkit.logging.PendingRecords.install(damageObserver);
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.fixture.FixtureRemovals());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities.LogoutListener());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.command.sub.TestDistances.LogoutListener());
        // A returning client's reconnect report resumes a suspended inbox. Wired here, so inbox
        // does not depend on net.
        com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities.addReportListener(
                new com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities.ReportListener() {
                    @Override
                    public void onReport(net.minecraft.entity.player.EntityPlayerMP player,
                                         com.mahghuuuls.agenttesttoolkit.net.ClientActionReport report) {
                        if (!"reconnect".equals(report.getStep())) {
                            return;
                        }
                        if ("left".equals(report.getResult())) {
                            com.mahghuuuls.agenttesttoolkit.inbox.InboxGate.onReconnectLeaving(
                                    player.getUniqueID(), report.getRequestTick(), System.currentTimeMillis());
                        } else if ("refused".equals(report.getResult()) || "failed".equals(report.getResult())) {
                            // A failed leave keeps the player in the world, so no leave is coming.
                            com.mahghuuuls.agenttesttoolkit.inbox.InboxGate.onReconnectRefused(
                                    player.getUniqueID(), report.getRequestTick());
                        } else if ("done".equals(report.getResult())) {
                            com.mahghuuuls.agenttesttoolkit.inbox.InboxGate.onReturn(player.getUniqueID(),
                                    player.getName(), report.getToken(),
                                    com.mahghuuuls.agenttesttoolkit.logging.RecordContext.snapshot(player));
                        }
                    }
                });
        // A client step a single inbox request sent answers after the request did; its failure
        // still gets the request's one chat line. Its marks go when the player leaves.
        com.mahghuuuls.agenttesttoolkit.command.InboxClientFailures clientFailures =
                new com.mahghuuuls.agenttesttoolkit.command.InboxClientFailures();
        com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities.addReportListener(clientFailures);
        MinecraftForge.EVENT_BUS.register(clientFailures);
        // Bundle steps that wait on a client's answer read it from here; a player's tokens go when
        // they leave, so a client that comes back never answers one from before.
        com.mahghuuuls.agenttesttoolkit.wait.ClientReports.install();
        com.mahghuuuls.agenttesttoolkit.wait.OpenScreens.install();
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.wait.OpenScreens.LogoutListener());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.inspect.ItemSnapshots.LogoutListener());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.wait.ClientReports.LogoutListener());
        // A 1.10.0 client's report of a requested picture: the server's record, and the waits.
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setReportReceiver(
                new com.mahghuuuls.agenttesttoolkit.command.sub.ScreenshotSubCommand.ReportRecorder());
        // A 1.11.0 client's matched line for a log wait, and the watches its player leaves behind.
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setLogWatchReportReceiver(
                com.mahghuuuls.agenttesttoolkit.wait.LogLineWait.receiver());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.wait.LogLineWait.LogoutListener());
        MinecraftForge.EVENT_BUS.register(new JoinAutomation());
        MinecraftForge.EVENT_BUS.register(new OperatorLogoutListener());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.inbox.InboxPoller());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.inbox.InboxLogoutListener());
        com.mahghuuuls.agenttesttoolkit.inbox.Inbox.COMMAND.setHandler(
                new com.mahghuuuls.agenttesttoolkit.command.InboxDispatch());
        // The server inbox's requests run as the server, so a request needs no player online; it
        // opens only at a dedicated server's start.
        com.mahghuuuls.agenttesttoolkit.inbox.Inbox.SERVER.setHandler(
                com.mahghuuuls.agenttesttoolkit.command.InboxDispatch.forServer());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.scenario.Scenarios());
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.session.WorldChangeListener());
        // Beside the world listener: a warning at a single-player join whose name differs from
        // the owner's only in case.
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.session.HostNameListener());
        // After the world listener, so the WORLD record and the current world key come first.
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.inbox.InboxRejoinListener());
        // After the world and rejoin listeners: a local join opens the inbox only once the world
        // key is current and a suspended opening has had its chance to resume (ARC-029).
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.inbox.LocalJoinListener());
        // Rights given at a proven local join end with that player's session.
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.inbox.LocalJoinOperators.LogoutListener());
        // Checkpoints belong to the session but live in wait, which session may not depend on.
        // Installed here so every stop forgets them: the command, a replacing start, and a
        // world change alike.
        com.mahghuuuls.agenttesttoolkit.session.SessionManager.setStopHook(new Runnable() {
            @Override
            public void run() {
                com.mahghuuuls.agenttesttoolkit.wait.OperatorCheckpoints.reset();
                // Before the holds, whose end would say less than the tour's own.
                com.mahghuuuls.agenttesttoolkit.tour.Tours.endAll(
                        com.mahghuuuls.agenttesttoolkit.tour.TourRun.SESSION_STOPPED);
                com.mahghuuuls.agenttesttoolkit.walk.Walks.endAll(
                        com.mahghuuuls.agenttesttoolkit.walk.WalkRun.SESSION_STOPPED);
                // A hold is test state too: it ends with the session it ran in.
                com.mahghuuuls.agenttesttoolkit.hold.Holds.endAll(
                        com.mahghuuuls.agenttesttoolkit.hold.Holds.REASON_SESSION_STOPPED,
                        com.mahghuuuls.agenttesttoolkit.hold.HoldTicker.GAME);
                com.mahghuuuls.agenttesttoolkit.land.Lands.endAll(
                        com.mahghuuuls.agenttesttoolkit.land.Lands.REASON_SESSION_STOPPED);
                com.mahghuuuls.agenttesttoolkit.command.sub.TestDistances.endAll();
            }
        });
        // The prompt panels' owner is free of game types; it reaches a player's screen through
        // the checkpoint command, and forgets a panel whose player leaves.
        com.mahghuuuls.agenttesttoolkit.wait.PromptPanels.setHider(
                new com.mahghuuuls.agenttesttoolkit.wait.PromptPanels.Hider() {
                    @Override
                    public void hide(java.util.UUID player, String token) {
                        com.mahghuuuls.agenttesttoolkit.command.sub.CheckpointSubCommand.sendHide(player, token);
                    }
                });
        MinecraftForge.EVENT_BUS.register(
                new com.mahghuuuls.agenttesttoolkit.command.sub.CheckpointSubCommand.PanelLogoutListener());

        // No-op on a server. The client implementation registers its own handler.
        proxy.applyClientDefaults();
    }

    @Mod.EventHandler
    public void loadComplete(net.minecraftforge.fml.common.event.FMLLoadCompleteEvent event) {
        proxy.loaded();
    }

    @Mod.EventHandler
    public void postInit(net.minecraftforge.fml.common.event.FMLPostInitializationEvent event) {
        // Decided once every mod has loaded; the bridge class is loaded only when Baubles is here.
        String problem = com.mahghuuuls.agenttesttoolkit.integration.Integrations.init(
                net.minecraftforge.fml.common.Loader.isModLoaded(
                        com.mahghuuuls.agenttesttoolkit.integration.Integrations.BAUBLES_MOD_ID));
        if (problem != null) {
            com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog.error("Baubles integration unavailable", problem);
        }
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        // A new world starts with no hold, also after a server that ended without its stop.
        com.mahghuuuls.agenttesttoolkit.tour.Tours.clear();
        com.mahghuuuls.agenttesttoolkit.walk.Walks.clear();
        com.mahghuuuls.agenttesttoolkit.hold.Holds.clear();
        com.mahghuuuls.agenttesttoolkit.land.Lands.serverStarting();
        com.mahghuuuls.agenttesttoolkit.phase.ServerPhases.serverStarting();
        com.mahghuuuls.agenttesttoolkit.work.ServerWork.serverStarting();
        com.mahghuuuls.agenttesttoolkit.inspect.ItemSnapshots.clear();
        // Files may have changed since the game started, as when an agent edits a bundle while
        // the owner sits at the title screen. Reloading here makes a world run them as they are
        // on disk, without anyone typing devtool reload (REQ-199).
        // Contained: a broken file must never stop a world from opening, and the command below
        // must still be registered.
        try {
            net.minecraft.world.World overworld = event.getServer().getEntityWorld();
            com.mahghuuuls.agenttesttoolkit.command.sub.ReloadSubCommand.reloadFromDisk(
                    overworld == null ? com.mahghuuuls.agenttesttoolkit.logging.RecordContext.Snapshot.NONE
                            : com.mahghuuuls.agenttesttoolkit.logging.RecordContext.snapshot(overworld),
                    com.mahghuuuls.agenttesttoolkit.command.sub.ReloadSubCommand.TRIGGER_SERVER_START);
        } catch (RuntimeException e) {
            com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog.error("Reload at server start failed", String.valueOf(e));
        }

        // A status file left by a crash or a killed process would say "open" for an inbox that
        // is closed. Only the toolkit's own file is touched.
        if (!com.mahghuuuls.agenttesttoolkit.inbox.InboxGate.isOpen()) {
            com.mahghuuuls.agenttesttoolkit.inbox.InboxStatus.delete(
                    com.mahghuuuls.agenttesttoolkit.inbox.InboxPoller.directory());
        }
        if (event.getServer().isDedicatedServer()) {
            // A fresh secret for a client on this same computer (ARC-029).
            com.mahghuuuls.agenttesttoolkit.inbox.LocalJoinListener.writeSecret();
            // Operator rights a crash left behind are taken back before anyone joins.
            com.mahghuuuls.agenttesttoolkit.inbox.LocalJoinOperators.revokeLeftovers(event.getServer());
        }
        event.registerServerCommand(new DevToolCommand());
    }

    /**
     * Once the server has started and its worlds are loaded: a dedicated server with
     * {@code inbox.serverInbox}, or a single-player world with {@code inbox.serverInboxSinglePlayer},
     * opens the server inbox, which runs requests as the server. The keys are read here, at each start.
     */
    @Mod.EventHandler
    public void serverStarted(net.minecraftforge.fml.common.event.FMLServerStartedEvent event) {
        net.minecraft.server.MinecraftServer server =
                net.minecraftforge.fml.common.FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null) {
            return;
        }
        net.minecraft.world.World overworld = server.getEntityWorld();
        // Every mod has registered its commands by now, so an entry no command has is a mistake.
        com.mahghuuuls.agenttesttoolkit.inbox.ListedCommands.listRead(server);
        com.mahghuuuls.agenttesttoolkit.inbox.ServerInbox.atServerStart(server.isDedicatedServer(),
                ToolkitConfigLoader.get().isInboxServerInbox(),
                ToolkitConfigLoader.get().isInboxServerInboxSinglePlayer(), () -> proxy.isOpenToLan(server),
                server.getFolderName(),
                overworld == null ? com.mahghuuuls.agenttesttoolkit.logging.RecordContext.Snapshot.NONE
                        : com.mahghuuuls.agenttesttoolkit.logging.RecordContext.snapshot(overworld));
    }

    /**
     * Before the integrated server saves its worlds and stops: the single-player host gets no
     * logout event when its own server stops, so the leave its reconnect announced is
     * suspended here, before a long save could outlast the grace (ARC-023). An opening whose
     * operator is not the host, a LAN guest, cannot outlive the host's world and closes.
     */
    @Mod.EventHandler
    public void serverStopping(net.minecraftforge.fml.common.event.FMLServerStoppingEvent event) {
        // Before the players are saved, so nobody is saved away from where their tour began.
        com.mahghuuuls.agenttesttoolkit.tour.Tours.endAll(
                com.mahghuuuls.agenttesttoolkit.tour.TourRun.SERVER_STOPPING);
        com.mahghuuuls.agenttesttoolkit.walk.Walks.endAll(
                com.mahghuuuls.agenttesttoolkit.walk.WalkRun.SERVER_STOPPING);
        // While the players are still listed, so each hold's end is stamped with its world.
        com.mahghuuuls.agenttesttoolkit.hold.Holds.endAll(
                com.mahghuuuls.agenttesttoolkit.hold.Holds.REASON_SERVER_STOPPING,
                com.mahghuuuls.agenttesttoolkit.hold.HoldTicker.GAME);
        // Before the worlds are saved, so no ticket of a test goes into the save.
        com.mahghuuuls.agenttesttoolkit.land.Lands.endAll(
                com.mahghuuuls.agenttesttoolkit.land.Lands.REASON_SERVER_STOPPING);
        com.mahghuuuls.agenttesttoolkit.work.ServerWork.serverStopping();
        com.mahghuuuls.agenttesttoolkit.phase.ServerPhases.serverStopping();
        com.mahghuuuls.agenttesttoolkit.inspect.ItemSnapshots.clear();
        if (!net.minecraftforge.fml.common.FMLCommonHandler.instance().getSide().isClient()) {
            // A dedicated server takes back the operator rights it gave, while it can still write ops.json.
            com.mahghuuuls.agenttesttoolkit.inbox.LocalJoinOperators.revokeAtStop(
                    net.minecraftforge.fml.common.FMLCommonHandler.instance().getMinecraftServerInstance());
            return;
        }
        com.mahghuuuls.agenttesttoolkit.state.InboxOpening opening =
                com.mahghuuuls.agenttesttoolkit.inbox.InboxGate.current();
        if (opening == null) {
            return;
        }
        net.minecraft.server.MinecraftServer server =
                net.minecraftforge.fml.common.FMLCommonHandler.instance().getMinecraftServerInstance();
        String host = server == null ? null : server.getServerOwner();
        if (!com.mahghuuuls.agenttesttoolkit.inbox.LocalJoin.isHostAtStop(host, opening.getOperatorName())) {
            com.mahghuuuls.agenttesttoolkit.inbox.InboxGate.close("serverStopped",
                    com.mahghuuuls.agenttesttoolkit.logging.RecordContext.Snapshot.NONE);
            return;
        }
        if (!opening.isSuspended()) {
            com.mahghuuuls.agenttesttoolkit.inbox.InboxGate.suspendIfLeaving(opening.getOperatorUuid(),
                    System.currentTimeMillis(), ToolkitConfigLoader.get().getInboxRejoinWindowSeconds() * 1000L,
                    com.mahghuuuls.agenttesttoolkit.logging.RecordContext.Snapshot.NONE);
        }
    }

    @Mod.EventHandler
    public void serverStopped(FMLServerStoppedEvent event) {
        // Discard in-flight, server-bound transient state. Pending damage
        // correlations hold entity references from a world that is unloading, and the observer
        // is registered permanently, so leaving them would leak stale entries into the next
        // world's first tick.
        //
        // This handler must NEVER clear ToolkitState. Leaving a single player world stops the
        // integrated server, and Forge documents this event as the place to reset static
        // state. Doing that here would destroy the active session and break testing a
        // disconnect and reconnect inside one session. Session and logging category state are
        // meant to die with the JVM and nothing sooner.
        if (damageObserver != null) {
            damageObserver.discardPending();
        }
        com.mahghuuuls.agenttesttoolkit.fixture.FixtureRemovals.discardPending();
        com.mahghuuuls.agenttesttoolkit.inbox.LocalJoinListener.removeSecret();
        // Every player has left with the server, and each client dropped its panel as it
        // disconnected; a panel remembered here would be hidden on someone in the next world.
        com.mahghuuuls.agenttesttoolkit.wait.PromptPanels.forgetAll();

        // Same rule, same reason: an in-flight bundle holds a sender from the world that is
        // unloading, and the scheduler is registered permanently, so an execution left here
        // would resume against the next world.
        try {
            for (BundleExecution abandoned : Bundles.scheduler().discardAll()) {
                BundleRecorder.recordDiscarded(abandoned);
            }
        } finally {
            // The inbox is the exception to keeping state: with no server there is nothing to
            // run requests on, and in single player the opener has already left. Closed with a
            // record, in a finally so a failure above cannot leave it open into the next world.
            // A suspended opening survives the integrated server's stop: its operator, the host,
            // left on the toolkit's request and reopens the world in this same process
            // (suspended in serverStopping). A dedicated server's stop always closes it.
            com.mahghuuuls.agenttesttoolkit.state.InboxOpening opening =
                    com.mahghuuuls.agenttesttoolkit.inbox.InboxGate.current();
            boolean keep = opening != null && opening.isSuspended()
                    && net.minecraftforge.fml.common.FMLCommonHandler.instance().getSide().isClient();
            if (!keep) {
                com.mahghuuuls.agenttesttoolkit.inbox.InboxGate.close("serverStopped",
                        com.mahghuuuls.agenttesttoolkit.logging.RecordContext.Snapshot.NONE);
            }
            // The server inbox never outlives its server; opening the world to LAN may have closed it already.
            com.mahghuuuls.agenttesttoolkit.inbox.ServerInbox.close("serverStopped",
                    com.mahghuuuls.agenttesttoolkit.logging.RecordContext.Snapshot.NONE);
            if (!net.minecraftforge.fml.common.FMLCommonHandler.instance().getSide().isClient()) {
                // Its last tick is over. A client goes on ticking after its world has closed.
                com.mahghuuuls.agenttesttoolkit.files.FileKeeper.drainGame();
            }
        }
    }
}
