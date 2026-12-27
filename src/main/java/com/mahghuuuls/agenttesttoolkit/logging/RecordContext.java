package com.mahghuuuls.agenttesttoolkit.logging;

import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.thread.SidedThreadGroup;

/**
 * Stamps the runtime context fields that every record carries: the logical side and the
 * world tick.
 *
 * <p>{@code side} is the logical side. This version only observes the logical server, so the
 * value is effectively constant, but it is emitted anyway so the format does not change when
 * client side observation is added.
 *
 * <p>{@code worldTick} is taken from the dimension in which the event occurred.
 * Dimensions keep independent tick counts, so a single global counter would be wrong: an
 * event in the Nether and one in the Overworld are not comparable through a shared clock.
 *
 * <p>Lives in {@code logging} rather than {@code command} on purpose. The event handlers in
 * {@code observe} need exactly this, and {@code observe} is not allowed to depend on
 * {@code command}. Every subsystem may depend on {@code logging}, so this is the only
 * placement that serves both without duplicating the logic or breaking the dependency graph.
 */
public final class RecordContext {

    public static final String SERVER = "SERVER";
    public static final String CLIENT = "CLIENT";

    /**
     * Whether this process is a game client, single player included. Set once at mod start from
     * Forge's own answer; a dedicated server, and a unit test, leave it false.
     */
    private static volatile boolean physicalClient;

    private RecordContext() {
    }

    /** Records whether this process is a game client; called once at mod start. */
    public static void setPhysicalClient(boolean client) {
        physicalClient = client;
    }

    /**
     * The logical side of the calling thread, for a record with no world or sender to ask, such as
     * an error. Forge starts some threads in a thread group that names a side, and that group
     * answers first: the server thread, its network threads and every thread they start are the
     * server's, while single player's "Netty Local Server IO" threads are in the client's group.
     * Any other thread takes the process's side: on a client it is the client's, and on a dedicated
     * server every thread is the server's. The process's side is known from mod preInit on, so an
     * error a client writes from such a thread before then says {@code SERVER}.
     */
    public static String currentThreadSide() {
        ThreadGroup group = Thread.currentThread().getThreadGroup();
        if (group instanceof SidedThreadGroup) {
            return ((SidedThreadGroup) group).getSide().isClient() ? CLIENT : SERVER;
        }
        return physicalClient ? CLIENT : SERVER;
    }

    public static String side(ICommandSender sender) {
        return side(worldOf(sender));
    }

    public static String side(World world) {
        return (world != null && world.isRemote) ? CLIENT : SERVER;
    }

    /**
     * @return the total elapsed tick count of the given world, or -1 when no world is
     * available. Callers omit the field rather than emitting -1.
     */
    public static long worldTick(World world) {
        return world == null ? -1L : world.getTotalWorldTime();
    }

    public static long worldTick(ICommandSender sender) {
        return worldTick(worldOf(sender));
    }

    /**
     * The sender's world, or null for none. A server that has stopped has no worlds left, and as a
     * sender it fails when it is asked for its first one: a run it started can still end then.
     */
    private static World worldOf(ICommandSender sender) {
        if (sender == null) {
            return null;
        }
        MinecraftServer server = sender.getCommandSenderEntity() == null ? sender.getServer() : null;
        boolean worldsGone = server != null && (server.worlds == null || server.worlds.length == 0);
        return worldsGone ? null : sender.getEntityWorld();
    }

    /**
     * Adds {@code side} and, when a world is available, {@code worldTick}.
     *
     * <p>Called first when building a record so these fields lead consistently, which is what
     * keeps field order stable across every event type.
     */
    public static LogRecord stamp(LogRecord record, ICommandSender sender) {
        return stamp(record, snapshot(sender));
    }

    public static LogRecord stamp(LogRecord record, Snapshot context) {
        record.add("side", context.side);
        if (context.worldTick >= 0L) {
            record.add("worldTick", context.worldTick);
        }
        return record;
    }

    public static Snapshot snapshot(ICommandSender sender) {
        return new Snapshot(side(sender), worldTick(sender));
    }

    /** Context for an observed game event, which has a world but no command sender. */
    public static Snapshot snapshot(World world) {
        return new Snapshot(side(world), worldTick(world));
    }

    /**
     * An immutable capture of the context fields, taken at the moment of the event.
     *
     * <p>Exists so components that must stay free of Minecraft types can still stamp records
     * correctly. {@code SessionManager} previously took a bare tick value, which meant it was
     * structurally unable to emit {@code side} at all, and silently omitted it on two
     * event types. Passing the whole context instead of one field makes that failure mode
     * impossible rather than merely fixed.
     */
    public static final class Snapshot {

        /** Context with no world, used before a world exists or from a worldless sender. */
        public static final Snapshot NONE = new Snapshot(SERVER, -1L);

        private final String side;
        private final long worldTick;

        public Snapshot(String side, long worldTick) {
            this.side = side == null ? SERVER : side;
            this.worldTick = worldTick;
        }

        /** @return the world tick this context was taken at, or -1 when there was no world. */
        public long getWorldTick() {
            return worldTick;
        }
    }
}
