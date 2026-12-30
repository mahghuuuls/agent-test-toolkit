package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.files.FileKeeper;
import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.settings.GameSettings;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.util.LinkedHashMap;
import java.util.Map;

/** {@code client distance}: how far this client shows the land, and the moments the player's own value comes back. */
public final class ViewDistance {

    static final String NOTE_NAME = "view-distance.note";
    static final String REASON_TOO_FAR = "tooFar";
    static final String REASON_NOT_KEPT = "noteNotWritten";
    static final String REASON_WAITING = "distanceWaiting";
    static final String REASON_RESET = "reset";
    static final String REASON_PLAYER = "changedByPlayer";
    private static final int LOOK_AGAIN_TICKS = 20;
    private static final String SAVED_AS = "renderDistance:";
    private static final String NOTE_FAILED = "The player's view distance could not be noted";

    private final DistanceKeeper keeper = new DistanceKeeper(new Options(), new NoteFile());
    /** The step that waits for the note; null when none does. */
    private Asked waiting;
    private int waitingBefore;
    private HeldInputs.Records records;
    /** The connection the value was set on: with it gone, the player left. */
    private NetHandlerPlayClient connection;
    private int lookAgain;
    private boolean worldWent;

    private static final class Options implements DistanceKeeper.Game {
        @Override
        public int distance() {
            return Minecraft.getMinecraft().gameSettings.renderDistanceChunks;
        }

        @Override
        public void setDistance(int chunks) {
            Minecraft mc = Minecraft.getMinecraft();
            mc.gameSettings.renderDistanceChunks = chunks;
            if (mc.renderGlobal != null) {
                // As the game's own video settings do it.
                mc.renderGlobal.setDisplayListEntitiesDirty();
            }
        }

        @Override
        public void save() {
            Minecraft.getMinecraft().gameSettings.saveOptions();
        }

        @Override
        public Integer savedDistance() {
            try {
                for (String line : Files.readAllLines(new File(Minecraft.getMinecraft().gameDir, "options.txt").toPath(),
                        StandardCharsets.UTF_8)) {
                    if (line.startsWith(SAVED_AS)) {
                        return Integer.valueOf(line.substring(SAVED_AS.length()).trim());
                    }
                }
            } catch (IOException | NumberFormatException unreadable) {
                return null;
            }
            return null;
        }
    }

    private static final class NoteFile implements DistanceKeeper.Note {
        private static File file() {
            return new File(ToolkitConfigLoader.getConfigDirectory(), NOTE_NAME);
        }

        @Override
        public void write(String text) {
            FileKeeper.keepLatest(file(), text.getBytes(StandardCharsets.UTF_8), NOTE_FAILED);
        }

        @Override
        public boolean isWriting() {
            return FileKeeper.isWaiting(file());
        }

        @Override
        public String read() throws IOException {
            try {
                return new String(Files.readAllBytes(file().toPath()), StandardCharsets.UTF_8);
            } catch (NoSuchFileException none) {
                return null;
            }
        }

        @Override
        public void remove() {
            FileKeeper.remove(file(), "The note of the player's view distance could not be deleted");
        }
    }

    /** Takes the step; answers it now, or once the note is on the disk. */
    void take(Minecraft mc, Asked asked, InputOptions options, String screen, HeldInputs.Records answers) {
        records = answers;
        int before = mc.gameSettings.renderDistanceChunks;
        boolean reset = InputOptions.RESET.equals(options.getMode());
        if ((keeper.isAsked() || keeper.isLeft()) && !reset) {
            refuse(mc, asked, REASON_WAITING, before, screen);
            return;
        }
        if (keeper.isUnread()) {
            // An earlier game's value may still be set, and nobody knows yet what the player's was.
            lookBack(before);
            if (keeper.isUnread()) {
                refuse(mc, asked, REASON_WAITING, before, screen);
                return;
            }
        }
        // Here too: the player may have changed it in this very tick.
        noticePlayer(mc);
        if (reset) {
            Asked dropped = waiting;
            waiting = null;
            keeper.restore();
            if (dropped != null) {
                // Its value must not come after the reset that was asked later.
                finish(mc, dropped, "failed", REASON_RESET, before, screen);
            }
            finish(mc, asked, "done", null, before, screen);
            return;
        }
        if (options.getDistance() > (int) GameSettings.Options.RENDER_DISTANCE.getValueMax()) {
            refuse(mc, asked, REASON_TOO_FAR, before, screen);
            return;
        }
        connection = mc.getConnection();
        waiting = asked;
        waitingBefore = before;
        settle(mc, keeper.set(options.getDistance()));
    }

    private void settle(Minecraft mc, DistanceKeeper.Answer answer) {
        if (answer == DistanceKeeper.Answer.WAITING) {
            return;
        }
        Asked asked = waiting;
        waiting = null;
        String screen = PlayerInput.screenName(mc.currentScreen);
        if (answer == DistanceKeeper.Answer.DONE) {
            finish(mc, asked, "done", null, waitingBefore, screen);
        } else {
            finish(mc, asked, "failed", REASON_NOT_KEPT, waitingBefore, screen);
        }
    }

    private void refuse(Minecraft mc, Asked asked, String reason, int before, String screen) {
        finish(mc, asked, "refused", reason, before, screen);
    }

    private void finish(Minecraft mc, Asked asked, String result, String reason, int before, String screen) {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("before", String.valueOf(before));
        fields.put("now", String.valueOf(mc.gameSettings.renderDistanceChunks));
        records.finish(mc, asked, result, reason, screen, null, fields);
    }

    private void noticePlayer(Minecraft mc) {
        Integer test = keeper.testValue();
        if (!keeper.playerChanged()) {
            return;
        }
        if (test != null) {
            record("changedByPlayer", null, test.intValue());
        }
        if (waiting != null) {
            Asked dropped = waiting;
            waiting = null;
            finish(mc, dropped, "failed", REASON_PLAYER, waitingBefore, PlayerInput.screenName(mc.currentScreen));
        }
    }

    private void lookBack(int before) {
        if (keeper.lookBack() == DistanceKeeper.Left.RESTORED) {
            record("restored", "crash", before);
        }
    }

    /** A change that no step's answer tells. */
    private static void record(String action, String reason, int before) {
        LogRecord record = LogRecord.of(EventType.CLIENT_ACTION).add("side", "CLIENT").add("action", action)
                .add("step", InputOptions.DISTANCE).add("reason", reason).add("before", before)
                .add("now", Minecraft.getMinecraft().gameSettings.renderDistanceChunks);
        ToolkitLog.write(record);
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote) {
            keeper.worldGoes();
            worldWent = true;
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        int before = mc.gameSettings.renderDistanceChunks;
        if (keeper.isLeft() && --lookAgain <= 0) {
            lookAgain = LOOK_AGAIN_TICKS;
            lookBack(before);
        }
        if (worldWent) {
            worldWent = false;
            if (mc.world == null || mc.getConnection() != connection) {
                // Whoever asked is on the connection that is gone.
                waiting = null;
                connection = null;
                if (keeper.restore()) {
                    record("restored", "leftWorld", before);
                }
                return;
            }
        }
        noticePlayer(mc);
        if (waiting != null) {
            settle(mc, keeper.poll());
        }
    }
}
