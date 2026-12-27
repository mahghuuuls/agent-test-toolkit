package com.mahghuuuls.agenttesttoolkit.work;

import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.function.Predicate;

/** The server's one work queue, listening to the server's ticks only while it has a job. */
public final class ServerWork {

    private static final WorkQueue QUEUE = new WorkQueue(System::nanoTime, WorkQueue.BUDGET_NANOS);
    private static Ticker ticker;

    private ServerWork() {
    }

    public static void start(ServerJob job) {
        QUEUE.add(job);
        if (ticker == null) {
            ticker = new Ticker();
            MinecraftForge.EVENT_BUS.register(ticker);
        }
    }

    /** See {@link WorkQueue#any}. */
    public static boolean any(Predicate<ServerJob> question) {
        return QUEUE.any(question);
    }

    /** See {@link WorkQueue#getUnitsRun}. */
    public static long unitsRun() {
        return QUEUE.getUnitsRun();
    }

    /** After a server that ended without its stop: its jobs belong to worlds that are gone, so none ends. */
    public static void serverStarting() {
        QUEUE.forgetAll();
        stopListening();
    }

    /** Before the worlds are saved and unloaded, so no job reads a world that is going away. */
    public static void serverStopping() {
        QUEUE.failAll("serverStopping");
        stopListening();
    }

    private static void stopListening() {
        if (ticker != null) {
            MinecraftForge.EVENT_BUS.unregister(ticker);
            ticker = null;
        }
    }

    /**
     * At the tick's end with a high priority, so a bundle that waits for a job sees it end in the
     * same tick: the bundles advance later in this phase.
     */
    public static final class Ticker {
        @SubscribeEvent(priority = EventPriority.HIGH)
        public void onServerTick(TickEvent.ServerTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
            // The game wrote this tick's time just before this event, so it holds none of the work below.
            long gameNanos = server == null ? 0L : server.tickTimeArray[server.getTickCounter() % 100];
            QUEUE.runTick(gameNanos);
            if (QUEUE.isEmpty()) {
                stopListening();
            }
        }
    }
}
