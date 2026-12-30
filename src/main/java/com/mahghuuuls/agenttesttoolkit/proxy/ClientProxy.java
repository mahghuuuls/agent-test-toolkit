package com.mahghuuuls.agenttesttoolkit.proxy;

import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfig;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
// net.minecraft.util, not net.minecraft.client.audio. SoundCategory is a common type; only
// GameSettings, which reads and writes the levels, is client only.
import net.minecraft.util.SoundCategory;
import net.minecraft.client.settings.GameSettings;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Applies display and audio defaults on a physical client.
 *
 * <p>Loaded only on a client. Nothing in common code references this class as a type; Forge
 * resolves it from the class name string in {@code @SidedProxy}. See {@link CommonProxy} for
 * why that matters.
 *
 * <p><b>Off by default.</b> These are the operator's own application settings, not game state,
 * and a diagnostic tool rewriting them unasked would be a surprising thing for a mod to do.
 * Master, weather, hostile, friendly and ambient volume change only when a level is configured:
 * brightness and music serve a test environment, but these are preferences, so their defaults
 * leave them alone. The pause on lost focus is only ever turned off, and only when asked for.
 *
 * <p>Applied once per launch, at the first world join; they are saved to {@code options.txt},
 * so they hold for every later world in the launch.
 */
public class ClientProxy extends CommonProxy {

    private boolean applied;

    @Override
    public void constructed() {
        com.mahghuuuls.agenttesttoolkit.client.HeldKeyListener.register();
    }

    @Override
    public void loaded() {
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.client.HeldKeyListener.Reader());
    }

    @Override
    public void applyClientDefaults() {
        MinecraftForge.EVENT_BUS.register(this);
        if (ToolkitConfigLoader.get().isClientLeaveMouseAlone()) {
            // The game has made its own mouse helper by now, and no world was open yet.
            com.mahghuuuls.agenttesttoolkit.client.mouse.FreeMouseHelper.install(Minecraft.getMinecraft(),
                    com.mahghuuuls.agenttesttoolkit.client.ToolkitEvents::isOwn);
        }
        // The lifecycle steps' executor is made first: it knows the server's version, which the
        // screenshot taker reads before it reports a picture. Registered after the taker, as before.
        com.mahghuuuls.agenttesttoolkit.client.ClientActionExecutor executor =
                new com.mahghuuuls.agenttesttoolkit.client.ClientActionExecutor();
        // Whether the person keeps the chat history hidden. Made before the screenshot taker, whose
        // chat handler leaves the chat out of every frame while it is.
        com.mahghuuuls.agenttesttoolkit.client.ChatHistory history = new com.mahghuuuls.agenttesttoolkit.client.ChatHistory();
        // The client-only handlers besides this class (rule 12): screenshots on request.
        com.mahghuuuls.agenttesttoolkit.client.ScreenshotTaker taker =
                new com.mahghuuuls.agenttesttoolkit.client.ScreenshotTaker(executor, history);
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setClientReceiver(taker);
        MinecraftForge.EVENT_BUS.register(taker);
        // And the lifecycle steps of ARC-022, the same way.
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setActionReceiver(executor);
        MinecraftForge.EVENT_BUS.register(executor);
        // And Forge's HUD heights, recorded while the configuration or a client step turns them on.
        com.mahghuuuls.agenttesttoolkit.client.HudHeights hudHeights = new com.mahghuuuls.agenttesttoolkit.client.HudHeights();
        MinecraftForge.EVENT_BUS.register(hudHeights);
        // And the recordings a client step starts: only their owner, which registers a recorder while it records.
        // It tells the player through the hidden chat history's listener, which knows when no chat line is drawn.
        com.mahghuuuls.agenttesttoolkit.client.PromptPanel panel = new com.mahghuuuls.agenttesttoolkit.client.PromptPanel();
        com.mahghuuuls.agenttesttoolkit.client.ChatHistoryListener historyListener =
                new com.mahghuuuls.agenttesttoolkit.client.ChatHistoryListener(history, panel);
        com.mahghuuuls.agenttesttoolkit.client.record.Recordings recordings =
                new com.mahghuuuls.agenttesttoolkit.client.record.Recordings(taker::picturesSaved, historyListener::tell);
        MinecraftForge.EVENT_BUS.register(recordings);
        // And the small player actions, which wait while a reconnect runs; their hud step switches the
        // heights, and their record step the recordings.
        com.mahghuuuls.agenttesttoolkit.client.ViewDistance viewDistance =
                new com.mahghuuuls.agenttesttoolkit.client.ViewDistance();
        MinecraftForge.EVENT_BUS.register(viewDistance);
        com.mahghuuuls.agenttesttoolkit.client.PlayerInput input =
                new com.mahghuuuls.agenttesttoolkit.client.PlayerInput(executor, taker, hudHeights, viewDistance,
                        recordings);
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setPlayerActionReceiver(input);
        // The input and screen steps share the player actions' holds and delay, so the same
        // object takes them.
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setInputReceiver(input);
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setScreenReceiver(input);
        MinecraftForge.EVENT_BUS.register(input);
        // And the note beside the two inboxes while single player is paused. Registered before
        // the request channel: listeners of one priority run in the order registered, and the
        // channel's close reads the pause state this note updates in the same tick.
        com.mahghuuuls.agenttesttoolkit.client.PauseNote pauseNote = new com.mahghuuuls.agenttesttoolkit.client.PauseNote();
        MinecraftForge.EVENT_BUS.register(pauseNote);
        // And the client request channel, which steps aside while a reconnect runs,
        // pictures a menu through the same taker, closes a screen only while the game is paused,
        // and hovers or parks the pointer through the same screen steps as a world's.
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.client.menu.MenuChannel(executor, taker,
                pauseNote, input.screenSteps()));
        // And the tutorial's toasts set aside at the first title screen, when the key asks it.
        MinecraftForge.EVENT_BUS.register(new com.mahghuuuls.agenttesttoolkit.client.TutorialDismiss());
        // And the checkpoint prompt panel, drawn on the HUD while the server keeps it shown.
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setPanelReceiver(panel);
        MinecraftForge.EVENT_BUS.register(panel);
        // And the hidden chat history: its key, the plain chat screen's swap, and the failure
        // notices it shows in the panel. Its state comes from the configuration loaded before this.
        historyListener.start(ToolkitConfigLoader.get().isClientHideChatHistory());
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setNoticeReceiver(historyListener);
        MinecraftForge.EVENT_BUS.register(historyListener);
        // And the person's own key to mark what they look at, with a picture through the same taker.
        com.mahghuuuls.agenttesttoolkit.client.look.LookMarks lookMarks =
                new com.mahghuuuls.agenttesttoolkit.client.look.LookMarks(taker);
        lookMarks.start();
        MinecraftForge.EVENT_BUS.register(lookMarks);
        // And the person's side of a tour that they answer themselves.
        com.mahghuuuls.agenttesttoolkit.client.walk.Walk walk =
                new com.mahghuuuls.agenttesttoolkit.client.walk.Walk(taker, panel);
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setWalkReceiver(walk);
        MinecraftForge.EVENT_BUS.register(walk);
        // And the watches of this client's own log that a server's bundle waits on; they end with
        // the connection, and the answer goes only to a server that reads it.
        com.mahghuuuls.agenttesttoolkit.client.LogWatches logWatches =
                new com.mahghuuuls.agenttesttoolkit.client.LogWatches(executor);
        com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel.setLogWatchReceiver(logWatches);
        MinecraftForge.EVENT_BUS.register(logWatches);
    }

    @SubscribeEvent
    public void onJoinWorld(EntityJoinWorldEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.player == null || event.getEntity() != mc.player) {
            return;
        }
        if (applied) {
            return;
        }
        applied = true;

        ToolkitConfig config = ToolkitConfigLoader.get();
        if (!config.isClientDefaultsEnabled()) {
            return;
        }

        GameSettings settings = mc.gameSettings;
        float previousGamma = settings.gammaSetting;
        float previousMusic = settings.getSoundLevel(SoundCategory.MUSIC);
        // Only the categories with a configured level; the rest are left as they were.
        java.util.List<ToolkitConfig.Volume> set = new java.util.ArrayList<ToolkitConfig.Volume>();
        float[] previous = new float[ToolkitConfig.Volume.values().length];
        for (ToolkitConfig.Volume volume : ToolkitConfig.Volume.values()) {
            if (config.isClientVolumeSet(volume)) {
                set.add(volume);
                previous[volume.ordinal()] = settings.getSoundLevel(category(volume));
            }
        }

        settings.gammaSetting = config.getClientBrightness();
        settings.setSoundLevel(SoundCategory.MUSIC, config.getClientMusicVolume());
        for (ToolkitConfig.Volume volume : set) {
            settings.setSoundLevel(category(volume), config.getClientVolume(volume));
        }
        boolean previousPause = settings.pauseOnLostFocus;
        boolean setPause = config.isClientNoPauseOnLostFocus();
        if (setPause) {
            // Only ever turned off: a test keeps running while another window has focus.
            settings.pauseOnLostFocus = false;
        }
        settings.saveOptions();

        // An operator whose brightness changed must be able to find out why from the log rather
        // than by guessing. Both the old and new values are recorded so the change can be
        // undone by hand.
        LogRecord record = LogRecord.of(EventType.ENVIRONMENT)
                .add("side", "CLIENT")
                .add("clientDefaultsApplied", true)
                .addDecimal("brightnessWas", previousGamma)
                .addDecimal("brightnessNow", settings.gammaSetting)
                .addDecimal("musicWas", previousMusic)
                .addDecimal("musicNow", config.getClientMusicVolume());
        for (ToolkitConfig.Volume volume : set) {
            // Only when changed, so an absent field always means "left as it was".
            record.addDecimal(volume.getRecordPrefix() + "Was", previous[volume.ordinal()])
                    .addDecimal(volume.getRecordPrefix() + "Now", settings.getSoundLevel(category(volume)));
        }
        if (setPause) {
            record.add("pauseOnLostFocusWas", previousPause).add("pauseOnLostFocusNow", settings.pauseOnLostFocus);
        }
        ToolkitLog.write(record);
    }

    @Override
    public boolean isOpenToLan(net.minecraft.server.MinecraftServer server) {
        return server instanceof net.minecraft.server.integrated.IntegratedServer
                && ((net.minecraft.server.integrated.IntegratedServer) server).getPublic();
    }

    private static SoundCategory category(ToolkitConfig.Volume volume) {
        return SoundCategory.getByName(volume.getCategoryName());
    }
}
