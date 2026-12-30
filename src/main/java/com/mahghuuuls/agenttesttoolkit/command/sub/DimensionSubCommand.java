package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.wait.ArrivalWait;
import com.mahghuuuls.agenttesttoolkit.world.PlacingTeleporter;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.DimensionManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * {@code devtool dimension move <player> <dimension> [<x> <y> <z> [<yaw> <pitch>]] [same=teleport] [wait=arrived]}:
 * moves an online player to another dimension without a portal, in a test session. With
 * {@code same=teleport} a player who is there already is teleported to the place instead.
 *
 * <p>The move goes through the game's own dimension change, so every mod sees a real one (Forge's
 * travel event, which a mod may cancel, and the changed-dimension event), with a
 * {@link PlacingTeleporter} that only places the player: no portal is searched or built, and no
 * credits play. Without a position, the Overworld uses its spawn's top block; any other dimension,
 * the End included, needs one, since its spawn can be over nothing. Refused at once, with its key: no test session, a dimension that is
 * not registered (the transfer would crash on it), the player's own dimension, a player who rides
 * or is ridden (the game would carry the link across worlds), a dead player, and a missing position.
 */
public final class DimensionSubCommand implements SubCommand {

    public static final String KEY_UNKNOWN = "devtool.dimension.unknown";
    public static final String KEY_SAME = "devtool.dimension.same";
    public static final String KEY_RIDING = "devtool.dimension.riding";
    public static final String KEY_POSITION_REQUIRED = "devtool.dimension.positionRequired";
    public static final String KEY_DEAD = "devtool.dimension.dead";
    /** A mod cancelled the travel; the player stays where they were. */
    public static final String KEY_CANCELLED = "devtool.dimension.cancelled";

    static final String MOVE = "move";
    static final String WAIT_ARRIVED = "wait=arrived";
    /** A player who is in that dimension already is teleported there. */
    static final String SAME_TELEPORT = "same=teleport";
    static final String OUTCOME_MOVED = "moved";
    static final String OUTCOME_CANCELLED = "cancelled";
    /** The Overworld, the only dimension moved to without a position: to its spawn's top block. */
    static final int OVERWORLD = 0;

    @Override
    public String getName() {
        return "dimension";
    }

    @Override
    public String getDescription() {
        return "Move a player to another dimension without a portal (in a test session)";
    }

    @Override
    public String getUsage() {
        return "dimension move <player> <dimension> [<x> <y> <z> [<yaw> <pitch>]] [same=teleport] [wait=arrived]";
    }

    @Override
    public boolean requiresPlayer() {
        // The moved player is named, so the console and its bundles may move someone.
        return false;
    }

    /** What a move's words ask for. */
    static final class Request {
        final String player;
        final int dimension;
        /** x, y, z; null for the dimension's default. */
        final double[] position;
        /** yaw, pitch; null to keep the player's. */
        final float[] view;
        final boolean waitArrived;
        final boolean sameTeleport;

        Request(String player, int dimension, double[] position, float[] view, boolean waitArrived,
                boolean sameTeleport) {
            this.player = player;
            this.dimension = dimension;
            this.position = position;
            this.view = view;
            this.waitArrived = waitArrived;
            this.sameTeleport = sameTeleport;
        }
    }

    private static Request read(String[] args) throws CommandException {
        if (args.length < 3 || !MOVE.equals(args[0].toLowerCase(Locale.ROOT))) {
            throw usage();
        }
        return parse(Arrays.copyOfRange(args, 1, args.length));
    }

    /**
     * Reads the words after {@code move}. A position is absolute: there is no {@code ~}, since the
     * player's own place is in another dimension. A whole x or z is the block's centre, as for
     * {@code /tp}.
     */
    static Request parse(String[] words) throws CommandException {
        List<String> rest = new ArrayList<String>(Arrays.asList(words));
        boolean wait = takeLast(rest, WAIT_ARRIVED);
        boolean same = takeLast(rest, SAME_TELEPORT);
        if (!wait) {
            wait = takeLast(rest, WAIT_ARRIVED);
        }
        int numbers = rest.size() - 2;
        if (numbers != 0 && numbers != 3 && numbers != 5) {
            throw usage();
        }
        int dimension = CommandBase.parseInt(rest.get(1));
        double[] position = null;
        float[] view = null;
        if (numbers >= 3) {
            position = new double[] {coordinate(rest.get(2), true), coordinate(rest.get(3), false),
                    coordinate(rest.get(4), true)};
        }
        if (numbers == 5) {
            float yaw = (float) coordinate(rest.get(5), false);
            float pitch = (float) CommandBase.parseDouble(rest.get(6), -90.0D, 90.0D);
            view = new float[] {yaw, pitch};
        }
        return new Request(rest.get(0), dimension, position, view, wait, same);
    }

    private static boolean takeLast(List<String> words, String option) {
        int last = words.size() - 1;
        if (last < 0 || !option.equals(words.get(last).toLowerCase(Locale.ROOT))) {
            return false;
        }
        words.remove(last);
        return true;
    }

    private static double coordinate(String word, boolean centre) throws CommandException {
        if (word.startsWith("~")) {
            throw usage();
        }
        return CommandBase.parseDouble(0.0D, word, centre);
    }

    private static WrongUsageException usage() {
        return new WrongUsageException("/devtool dimension move <player> <dimension> [<x> <y> <z> [<yaw> <pitch>]]"
                + " [same=teleport] [wait=arrived]");
    }

    /**
     * The refusal's key for a move, in the order the checks are made; null when the move may go.
     * Free of game types, so each check and its order are tested.
     *
     * @param registered whether the target dimension is registered with Forge
     * @param from       the player's dimension now
     * @param riding     whether the player rides something or is ridden
     * @param same       whether a player who is there already may be teleported
     */
    static String refusal(boolean registered, int from, int to, boolean riding, boolean dead,
                          boolean hasPosition, boolean same) {
        if (!registered) {
            return KEY_UNKNOWN;
        }
        if (from == to && !same) {
            return KEY_SAME;
        }
        if (riding) {
            return KEY_RIDING;
        }
        if (dead) {
            return KEY_DEAD;
        }
        if (!hasPosition && !hasDefault(to)) {
            return KEY_POSITION_REQUIRED;
        }
        return null;
    }

    /**
     * Whether a dimension has a default place. Only the Overworld does, its spawn's top block:
     * another dimension's spawn can be over nothing, such as the End's without the platform the
     * game's portal builds, and the toolkit builds nothing.
     */
    static boolean hasDefault(int dimension) {
        return dimension == OVERWORLD;
    }

    @Override
    public LineNeeds needs(String[] args) {
        return WordCheck.of(args, () -> read(args)).needsSession();
    }

    @Override
    public void execute(final MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        Request request = read(args);
        SessionSubCommand.requireTestSession("dimension move");
        EntityPlayerMP player = CommandBase.getPlayer(server, sender, request.player);
        int from = player.dimension;
        int to = request.dimension;
        String refused = refusal(DimensionManager.isDimensionRegistered(to), from, to,
                player.isRiding() || player.isBeingRidden(), player.isDead || player.getHealth() <= 0.0F,
                request.position != null, request.sameTeleport);
        if (refused != null) {
            ToolkitLog.error("Dimension move refused (" + refused + ")", player.getName() + " to " + to);
            throw new CommandException(refused, player.getName() + " to dimension " + to);
        }
        BundleExecution run = Bundles.scheduler().getCurrentExecution();
        if (request.waitArrived && run == null) {
            ToolkitLog.error("A move's wait needs a bundle", player.getName());
            throw new CommandException(ClientSubCommand.KEY_WAIT_OUTSIDE_BUNDLE, player.getName());
        }

        // Asked before the move: the server loads a registered dimension that is not loaded yet.
        boolean neededLoad = DimensionManager.getWorld(to) == null;
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.DIMENSION_MOVE), RecordContext.snapshot(player.world));
        SessionStamp.apply(record);
        record.add("player", player.getName());
        record.add("playerUuid", player.getUniqueID().toString());
        record.add("from", from);
        record.add("to", to);
        record.add("asked", PlacingTeleporter.askedFor(request.position != null));
        if (request.position != null) {
            record.addEntityPos("asked", request.position[0], request.position[1], request.position[2]);
        }
        if (neededLoad) {
            record.add("loadedDimension", true);
        }

        PlacingTeleporter teleporter = new PlacingTeleporter(request.position, request.view);
        boolean home = from == to;
        if (home) {
            record.add("teleported", true);
            teleport(player, teleporter);
        } else {
            player.changeDimension(to, teleporter);
        }
        if (!home && player.dimension == from) {
            // Forge's travel event was cancelled by a mod; the game left the player where they were.
            ArrivalWait.writeNow(record, player, OUTCOME_CANCELLED);
            ToolkitLog.error("Dimension move cancelled by a mod", player.getName() + " to " + to);
            throw new CommandException(KEY_CANCELLED, player.getName() + " to dimension " + to);
        }
        if (request.waitArrived) {
            record.add("wait", "arrived");
            run.await(new ArrivalWait(player.getUniqueID(), player.getName(), to, record,
                    new java.util.function.Function<UUID, EntityPlayerMP>() {
                        @Override
                        public EntityPlayerMP apply(UUID id) {
                            return server.getPlayerList() == null ? null : server.getPlayerList().getPlayerByUUID(id);
                        }
                    }), ArrivalWait.TIMEOUT_TICKS);
        } else {
            ArrivalWait.writeNow(record, player, OUTCOME_MOVED);
        }
        Replies.send(sender, "[DevToolkit] " + (home ? "Teleported " + player.getName() + " in dimension " + to
                : "Moved " + player.getName() + " from dimension " + from + " to " + to)
                + (request.waitArrived ? "; waiting for the client to confirm the arrival." : "."));
    }

    /** To the place a move from another dimension would have ended at. */
    private static void teleport(EntityPlayerMP player, PlacingTeleporter teleporter) {
        double x = player.posX;
        double y = player.posY;
        double z = player.posZ;
        teleporter.placeEntity(player.world, player, player.rotationYaw);
        if (player.connection != null) {
            double[] to = {player.posX, player.posY, player.posZ};
            float yaw = player.rotationYaw;
            float pitch = player.rotationPitch;
            // The connection measures the way itself, from where the player was.
            player.setLocationAndAngles(x, y, z, yaw, pitch);
            player.connection.setPlayerLocation(to[0], to[1], to[2], yaw, pitch);
        }
        player.setRotationYawHead(player.rotationYaw);
        player.fallDistance = 0.0F;
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args) {
        if (args.length == 1) {
            return CommandBase.getListOfStringsMatchingLastWord(args, MOVE);
        }
        if (args.length == 2 && MOVE.equals(args[0].toLowerCase(Locale.ROOT))) {
            return CommandBase.getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
        }
        if (args.length == 3 && MOVE.equals(args[0].toLowerCase(Locale.ROOT))) {
            List<String> ids = new ArrayList<String>();
            for (Integer id : DimensionManager.getStaticDimensionIDs()) {
                ids.add(String.valueOf(id));
            }
            return CommandBase.getListOfStringsMatchingLastWord(args, ids);
        }
        if (args.length >= 4 && MOVE.equals(args[0].toLowerCase(Locale.ROOT))) {
            return CommandBase.getListOfStringsMatchingLastWord(args, SAME_TELEPORT, WAIT_ARRIVED);
        }
        return Collections.emptyList();
    }
}
