package com.mahghuuuls.agenttesttoolkit.client.record;

import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISoundEventListener;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.IWorldEventListener;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

/**
 * The life of every client recording: one of each kind at a time, started and ended by
 * {@code client record}, ended by itself at its time or line limit or when the world is left.
 *
 * <p>Writes the {@code RECORDING} records, and is the only place that registers a recorder with
 * the game and takes it off again, so a kind that is not recording costs nothing and cannot touch
 * an event. Time is counted on the system's clock, also while the game is paused. Client thread only.
 */
public final class Recordings {

    static final String REASON_ALREADY = "alreadyRecording";
    static final String REASON_NO_PLAYERS = "playersNotDrawn";
    static final String ENDED_OFF = "off";
    static final String ENDED_TIME = "timeUp";
    static final String ENDED_LEFT = "leftWorld";
    static final String ENDED_LINES = "lineLimit";

    /** The most lines of one recording: a log somebody can still open. */
    static final int MAX_LINES = 20000;

    private final Map<String, Running> running = new LinkedHashMap<String, Running>();
    /** The {@code frames} recording that waits for its players; null when none does. */
    private PlayersWait waiting;
    private final IntSupplier picturesSaved;
    private final Consumer<ITextComponent> player;

    /**
     * @param picturesSaved how many pictures the toolkit has saved since the game started
     * @param player        says a line to the player where they see it, also while the chat is hidden
     */
    public Recordings(IntSupplier picturesSaved, Consumer<ITextComponent> player) {
        this.picturesSaved = picturesSaved;
        this.player = player;
    }

    private Recorder make(String kind, int players) {
        if (InputOptions.RECORD_INPUT.equals(kind)) {
            return new InputRecorder();
        }
        if (InputOptions.RECORD_SOUNDS.equals(kind)) {
            return new SoundRecorder();
        }
        if (InputOptions.RECORD_PARTICLES.equals(kind)) {
            return new ParticleRecorder();
        }
        if (InputOptions.RECORD_CAMERA.equals(kind)) {
            return new CameraRecorder();
        }
        if (InputOptions.RECORD_FRAMES.equals(kind)) {
            return new FrameRecorder(picturesSaved, players);
        }
        throw new IllegalArgumentException("no recorder for " + kind);
    }

    /**
     * Starts one kind in the open world.
     *
     * @param kind one of {@link InputOptions#RECORD_KINDS}
     * @return why it was refused; null when it records
     */
    public String start(Minecraft mc, String kind, int seconds, long requestTick) {
        return start(mc, kind, seconds, requestTick, 0);
    }

    /**
     * Starts a {@code frames} recording once one frame drew this many other players.
     *
     * @param over told when it started, or why it did not; never for a refusal this returns
     * @return why it was refused at once; null when it waits
     */
    public String startWithPlayers(int seconds, long requestTick, int players, int ticks, PlayersOver over) {
        if (isUnderWay(InputOptions.RECORD_FRAMES)) {
            return REASON_ALREADY;
        }
        waiting = new PlayersWait(seconds, requestTick, players, ticks, over);
        MinecraftForge.EVENT_BUS.register(waiting);
        return null;
    }

    private boolean isUnderWay(String kind) {
        return running.containsKey(kind) || waiting != null && InputOptions.RECORD_FRAMES.equals(kind);
    }

    private void endWait(Minecraft mc, String refusal) {
        PlayersWait ended = waiting;
        waiting = null;
        MinecraftForge.EVENT_BUS.unregister(ended);
        String why = refusal != null ? refusal
                : start(mc, InputOptions.RECORD_FRAMES, ended.seconds, ended.requestTick, ended.asked);
        ended.over.over(mc, why, ended.highest());
    }

    private String start(Minecraft mc, String kind, int seconds, long requestTick, int players) {
        if (isUnderWay(kind)) {
            return REASON_ALREADY;
        }
        Recorder recorder = make(kind, players);
        String refusal = recorder.refusal(mc);
        if (refusal != null) {
            return refusal;
        }
        ToolkitLog.write(stamped(EventType.RECORDING).add("action", "started").add("kind", kind)
                .add("seconds", seconds).add("requestTick", requestTick));
        Running started = new Running(kind, recorder, seconds);
        running.put(kind, started);
        recorder.begin(mc, started);
        watch(mc, started, true);
        tell(recorder, new TextComponentTranslation("devtool.client.record.inputStarted", seconds));
        return null;
    }

    /**
     * Ends one kind, or all for an empty name.
     *
     * @return how many were recording
     */
    public int stop(Minecraft mc, String kind) {
        int stopped = 0;
        if (waiting != null && (kind.isEmpty() || InputOptions.RECORD_FRAMES.equals(kind))) {
            // It never recorded, so it is not counted; its own step says that it was ended.
            endWait(mc, ENDED_OFF);
        }
        for (Running one : new ArrayList<Running>(running.values())) {
            if (kind.isEmpty() || kind.equals(one.kind)) {
                end(mc, one, ENDED_OFF);
                stopped++;
            }
        }
        return stopped;
    }

    /** After every other listener, so what the toolkit lets go at a tick's end still belongs to that tick. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || running.isEmpty() && waiting == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        boolean left = mc.world == null || mc.player == null;
        for (Running one : new ArrayList<Running>(running.values())) {
            if (!left) {
                listen(one, mc.world);
                one.recorder.tickEnd(mc);
            }
            one.budget.tickEnd();
            String reason = endReason(left, one.budget.isFull(), System.nanoTime() - one.startNanos, one.limitSeconds);
            if (reason != null) {
                end(mc, one, reason);
            }
        }
        if (waiting != null) {
            if (left) {
                endWait(mc, ENDED_LEFT);
            } else if (waiting.isMet()) {
                endWait(mc, null);
            } else if (!waiting.tick()) {
                endWait(mc, REASON_NO_PLAYERS);
            }
        }
    }

    /** Why a recording ends now; null while it goes on. */
    static String endReason(boolean leftWorld, boolean linesFull, long elapsedNanos, int limitSeconds) {
        if (leftWorld) {
            return ENDED_LEFT;
        }
        if (linesFull) {
            return ENDED_LINES;
        }
        return elapsedNanos >= limitSeconds * 1000000000L ? ENDED_TIME : null;
    }

    private void end(Minecraft mc, Running one, String reason) {
        running.remove(one.kind);
        watch(mc, one, false);
        one.recorder.finish(mc);
        ToolkitLog.write(stamped(EventType.RECORDING).add("action", "ended").add("kind", one.kind)
                .add("reason", reason).add("lines", one.budget.getLines())
                .addDecimal("seconds", (System.nanoTime() - one.startNanos) / 1.0e9)
                .add("omitted", one.budget.getOmitted()));
        tell(one.recorder, new TextComponentTranslation("devtool.client.record.inputEnded"));
    }

    /** A person whose input is recorded must know it, so this has no switch and no quiet form. */
    private void tell(Recorder recorder, ITextComponent text) {
        if (recorder.tellsPlayer()) {
            player.accept(text);
        }
    }

    /** Registers a recorder with what it listens to, or takes it off. */
    private static void watch(Minecraft mc, Running one, boolean on) {
        Recorder recorder = one.recorder;
        listen(one, on ? mc.world : null);
        if (on) {
            MinecraftForge.EVENT_BUS.register(recorder);
        } else {
            MinecraftForge.EVENT_BUS.unregister(recorder);
        }
        if (recorder instanceof ISoundEventListener) {
            if (on) {
                mc.getSoundHandler().addListener((ISoundEventListener) recorder);
            } else {
                mc.getSoundHandler().removeListener((ISoundEventListener) recorder);
            }
        }
    }

    /** A recorder that listens to the world follows the player into another dimension, which is another world. */
    private static void listen(Running one, World world) {
        if (!(one.recorder instanceof IWorldEventListener) || one.listenedTo == world) {
            return;
        }
        if (one.listenedTo != null) {
            one.listenedTo.removeEventListener((IWorldEventListener) one.recorder);
        }
        if (world != null) {
            world.addEventListener((IWorldEventListener) one.recorder);
        }
        one.listenedTo = world;
    }

    private static LogRecord stamped(EventType type) {
        LogRecord record = LogRecord.of(type).add("side", "CLIENT");
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world != null) {
            record.add("clientTick", mc.world.getTotalWorldTime());
        }
        return record;
    }

    private static final class Running implements Lines {
        final String kind;
        final Recorder recorder;
        final int limitSeconds;
        final LineBudget budget;
        final long startNanos = System.nanoTime();
        /** The world a recorder that listens to one is registered with. */
        World listenedTo;

        Running(String kind, Recorder recorder, int limitSeconds) {
            this.kind = kind;
            this.recorder = recorder;
            this.limitSeconds = limitSeconds;
            this.budget = new LineBudget(recorder.linesPerTick(), MAX_LINES);
        }

        @Override
        public LogRecord next(EventType type) {
            return budget.take() ? stamped(type) : null;
        }

        @Override
        public void omit(int entries) {
            budget.omit(entries);
        }

        @Override
        public void takeBack() {
            budget.takeBack();
        }
    }
}
