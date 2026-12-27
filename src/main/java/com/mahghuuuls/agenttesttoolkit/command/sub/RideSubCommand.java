package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.hold.Holds;
import com.mahghuuuls.agenttesttoolkit.inspect.EntityTarget;
import com.mahghuuuls.agenttesttoolkit.logging.EntityNames;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.AbstractHorse;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * {@code devtool ride mount <player> <selector|uuid> [force=true]} and
 * {@code devtool ride dismount <player>}, in a test session: the player mounts exactly one loaded
 * entity in their dimension within {@link #MAX_DISTANCE} blocks, or gets off, through the game's own
 * riding calls, so mods see Forge's mount event and clients the passengers packet, as for a real
 * mount.
 *
 * <p>{@code force=true} skips the vehicle's room check and the rider's cooldown, as the game's
 * forced riding does; a mod can still refuse it. Taming and saddles are not checked: the game
 * checks them only when a player clicks the animal, so an untamed horse can be mounted here and
 * then throws its rider at random, as it would anyway.
 */
public final class RideSubCommand implements SubCommand {

    public static final String KEY_CANCELLED = "devtool.ride.cancelled";
    public static final String KEY_NOT_RIDING = "devtool.ride.notRiding";
    public static final String KEY_TOO_FAR = "devtool.ride.tooFar";
    public static final String KEY_OTHER_DIMENSION = "devtool.ride.otherDimension";
    public static final String KEY_FULL = "devtool.ride.full";
    public static final String KEY_LOOP = "devtool.ride.loop";

    /** The farthest vehicle, in blocks: one the player's client surely tracks, so it sees the mount. */
    public static final double MAX_DISTANCE = 16.0D;

    static final String MOUNT = "mount";
    static final String DISMOUNT = "dismount";
    static final String FORCE = "force=true";

    /** {@code Entity.canFitPassenger}, protected in the game: whether the vehicle has room. */
    private static final String CAN_FIT_PASSENGER = "func_184219_q";
    private static volatile Method canFitPassenger;
    private static volatile boolean canFitUnreadable;

    @Override
    public String getName() {
        return "ride";
    }

    @Override
    public String getDescription() {
        return "Mount a player on an entity, or dismount them (in a test session)";
    }

    @Override
    public String getUsage() {
        return "ride mount <player> <selector|uuid> [force=true] | ride dismount <player>";
    }

    @Override
    public boolean requiresPlayer() {
        // The rider is named, so the console and its bundles may mount someone.
        return false;
    }

    @Override
    public LineNeeds needs(String[] args) {
        return WordCheck.of(args, () -> checkWords(args)).needsSession();
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        checkWords(args);
        String action = args[0].toLowerCase(Locale.ROOT);
        SessionSubCommand.requireTestSession("ride " + action);
        EntityPlayerMP player = CommandBase.getPlayer(server, sender, args[1]);
        if (MOUNT.equals(action)) {
            mount(server, sender, player, args[2], args.length == 4);
        } else {
            dismount(sender, player);
        }
    }

    private void checkWords(String[] args) throws CommandException {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        boolean mount = MOUNT.equals(action) && (args.length == 3
                || (args.length == 4 && FORCE.equals(args[3].toLowerCase(Locale.ROOT))));
        if (!mount && !(DISMOUNT.equals(action) && args.length == 2)) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
    }

    private void mount(MinecraftServer server, ICommandSender sender, EntityPlayerMP player, String target,
                       boolean force) throws CommandException {
        refuseIfHeld(player);
        Entity vehicle = EntityTarget.requireExactlyOne(server, sender, target);
        String refused = mountRefusal(player, vehicle, force);
        if (refused != null) {
            refuse(refused, player, vehicle);
        }
        if (!player.startRiding(vehicle, force)) {
            // Room and loops were checked above, so a refusal now is Forge's mount event, cancelled by
            // a mod, or for an unforced mount a rider still on the game's cooldown.
            refuse(KEY_CANCELLED, player, vehicle);
        }
        LogRecord record = record(player, "mounted", vehicle);
        record.add("forced", force);
        ToolkitLog.write(record);
        Replies.send(sender, "[DevToolkit] " + player.getName() + " rides " + EntityNames.typeOf(vehicle) + ".");
    }

    /**
     * Refuses a mount of a held player with the hold's key: a vehicle sets its rider's position
     * every tick, which the hold would fight or end as a move. The hold is released first.
     */
    static void refuseIfHeld(EntityPlayerMP player) throws CommandException {
        if (Holds.isHeld(player.getUniqueID())) {
            ToolkitLog.error("Mount refused, the player is held", player.getName());
            throw new CommandException(HoldSubCommand.heldKey(player),
                    player.getName());
        }
    }

    /**
     * Why this player may not mount this vehicle, as a key; null when they may try. Loops, distance,
     * dimension and room are checked here so each gets its own key; anything else the game refuses
     * is a cancelled mount.
     */
    static String mountRefusal(EntityPlayerMP player, Entity vehicle, boolean force) {
        if (vehicle.dimension != player.dimension || vehicle.world != player.world) {
            return KEY_OTHER_DIMENSION;
        }
        if (isLoop(player, vehicle)) {
            return KEY_LOOP;
        }
        if (player.getDistance(vehicle) > MAX_DISTANCE) {
            return KEY_TOO_FAR;
        }
        if (!force && Boolean.FALSE.equals(hasRoom(vehicle, player))) {
            return KEY_FULL;
        }
        return null;
    }

    /** Whether mounting would make the player ride itself, directly or through what rides it. */
    static boolean isLoop(Entity player, Entity vehicle) {
        for (Entity at = vehicle; at != null; at = at.getRidingEntity()) {
            if (at == player) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the vehicle has room for the rider, as the game asks it; null when the game's method
     * cannot be reached, and the mount itself then decides.
     */
    private static Boolean hasRoom(Entity vehicle, Entity rider) {
        Method method = canFitPassenger();
        if (method == null) {
            return null;
        }
        try {
            return (Boolean) method.invoke(vehicle, rider);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Method canFitPassenger() {
        Method method = canFitPassenger;
        if (method != null || canFitUnreadable) {
            return method;
        }
        try {
            method = ObfuscationReflectionHelper.findMethod(Entity.class, CAN_FIT_PASSENGER, boolean.class,
                    Entity.class);
            canFitPassenger = method;
            return method;
        } catch (RuntimeException e) {
            canFitUnreadable = true;
            ToolkitLog.error("A vehicle's room cannot be read; a full vehicle is reported as a cancelled mount",
                    e.toString());
            return null;
        }
    }

    private void dismount(ICommandSender sender, EntityPlayerMP player) throws CommandException {
        Entity vehicle = player.getRidingEntity();
        if (vehicle == null) {
            ToolkitLog.error("Dismount refused, the player rides nothing", player.getName());
            throw new CommandException(KEY_NOT_RIDING, player.getName());
        }
        // The same chain as sneaking off: the game finds a safe place beside the vehicle.
        player.dismountRidingEntity();
        LogRecord record = record(player, "dismounted", vehicle);
        ToolkitLog.write(record);
        Replies.send(sender, "[DevToolkit] " + player.getName() + " got off " + EntityNames.typeOf(vehicle) + ".");
    }

    private static void refuse(String key, EntityPlayerMP player, Entity vehicle) throws CommandException {
        ToolkitLog.error("Mount refused (" + key + ")", player.getName() + " on " + EntityNames.typeOf(vehicle) + " "
                + vehicle.getUniqueID());
        throw new CommandException(key, player.getName() + " on " + EntityNames.typeOf(vehicle));
    }

    /** The {@code RIDE} record's common fields; a horse adds whether it is tame and saddled. */
    private static LogRecord record(EntityPlayerMP player, String action, Entity vehicle) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.RIDE), RecordContext.snapshot(player.world));
        SessionStamp.apply(record);
        record.add("action", action);
        record.add("player", player.getName());
        record.add("playerUuid", player.getUniqueID().toString());
        record.add("vehicle", EntityNames.typeOf(vehicle));
        record.add("vehicleUuid", vehicle.getUniqueID().toString());
        if (vehicle instanceof AbstractHorse) {
            AbstractHorse horse = (AbstractHorse) vehicle;
            record.add("tame", horse.isTame());
            record.add("saddled", horse.isHorseSaddled());
        }
        return record;
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args) {
        if (args.length == 1) {
            return CommandBase.getListOfStringsMatchingLastWord(args, Arrays.asList(MOUNT, DISMOUNT));
        }
        if (args.length == 2) {
            return CommandBase.getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
        }
        if (args.length == 4 && MOUNT.equals(args[0].toLowerCase(Locale.ROOT))) {
            return CommandBase.getListOfStringsMatchingLastWord(args, FORCE);
        }
        return Collections.emptyList();
    }
}
