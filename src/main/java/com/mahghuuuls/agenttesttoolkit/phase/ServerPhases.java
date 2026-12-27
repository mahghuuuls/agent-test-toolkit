package com.mahghuuuls.agenttesttoolkit.phase;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.work.ServerWork;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.terraingen.PopulateChunkEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.File;

/** The server's phases, listening to the game only while one runs. */
public final class ServerPhases {

    private static final Phases PHASES = new Phases(System::nanoTime, ServerWork::unitsRun);
    private static Listener listener;

    private ServerPhases() {
    }

    public static boolean isRunning(String name) {
        return PHASES.isRunning(name);
    }

    public static boolean isFull() {
        return PHASES.isFull();
    }

    public static void start(String name, File directory, RecordContext.Snapshot context) {
        PHASES.start(name, context);
        if (listener == null) {
            listener = new Listener(directory);
            MinecraftForge.EVENT_BUS.register(listener);
        }
    }

    public static LogRecord stop(String name, File directory, RecordContext.Snapshot context) {
        LogRecord record = PHASES.stop(name, directory, context);
        stopListeningWhenDone();
        return record;
    }

    /** While the world still has its tick for the record. */
    public static void serverStopping() {
        if (listener != null) {
            PHASES.serverStopping(listener.directory, overworld(FMLCommonHandler.instance().getMinecraftServerInstance()));
        }
        stopListeningWhenDone();
    }

    /** A server that ended without its stop leaves no phase to the next one. */
    public static void serverStarting() {
        PHASES.clear();
        stopListeningWhenDone();
    }

    private static void stopListeningWhenDone() {
        if (listener != null && PHASES.isEmpty()) {
            MinecraftForge.EVENT_BUS.unregister(listener);
            listener = null;
        }
    }

    private static RecordContext.Snapshot overworld(MinecraftServer server) {
        return server == null ? RecordContext.Snapshot.NONE : RecordContext.snapshot(server.getEntityWorld());
    }

    public static final class Listener {

        private final File directory;

        Listener(File directory) {
            this.directory = directory;
        }

        /** First at the tick's end, so a step that stops the phase in the same tick has this tick too. */
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onServerTick(TickEvent.ServerTickEvent event) {
            MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (event.phase != TickEvent.Phase.END || server == null) {
                return;
            }
            // The game stored this tick's time just before this event; it is what /forge tps reads.
            PHASES.tick(server.tickTimeArray[server.getTickCounter() % server.tickTimeArray.length],
                    server.getCurrentPlayerCount(), directory, overworld(server));
            stopListeningWhenDone();
        }

        @SubscribeEvent
        public void onChunkLoad(ChunkEvent.Load event) {
            // In single player the client's world loads its own copies, on its own thread.
            if (!event.getWorld().isRemote) {
                PHASES.chunkLoaded();
            }
        }

        @SubscribeEvent
        public void onChunkDecorated(PopulateChunkEvent.Post event) {
            if (!event.getWorld().isRemote) {
                PHASES.chunkDecorated();
            }
        }
    }
}
