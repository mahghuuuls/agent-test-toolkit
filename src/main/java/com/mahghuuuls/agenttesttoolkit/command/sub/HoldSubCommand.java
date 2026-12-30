package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.hold.Hold;
import com.mahghuuuls.agenttesttoolkit.hold.HoldTicker;
import com.mahghuuuls.agenttesttoolkit.hold.Holds;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.tour.Tours;
import com.mahghuuuls.agenttesttoolkit.walk.Walks;
import com.mahghuuuls.agenttesttoolkit.wait.HoldWait;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.NumberInvalidException;
import net.minecraft.command.PlayerNotFoundException;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * {@code devtool hold <player> <x> <y> <z> [<yaw> <pitch>] ticks=<1-1200> [wait=done]} keeps an
 * online player at a position and view; {@code devtool hold release <player>} ends it. The rules
 * of the hold itself are {@link Holds}'s; this class reads the words and refuses what cannot be
 * held.
 *
 * <p>Coordinates and angles take {@code ~} for the player's own, as {@code /tp} does, and a whole
 * x or z is the block's centre, as there. Without a view, the player's view when the hold starts
 * is kept.
 */
public final class HoldSubCommand implements SubCommand {

    /** Failure key for a hold or release of a player who is not online. */
    public static final String KEY_NOT_ONLINE = "devtool.hold.notOnline";
    /** Failure key for a hold of a player who rides something: a teleport would carry the vehicle along or throw the player off it. */
    public static final String KEY_RIDING = "devtool.hold.riding";
    /** Failure key for a hold of a dead player: on the death screen there is nobody to keep in place. */
    public static final String KEY_DEAD = "devtool.hold.dead";

    static final String RELEASE = "release";
    static final String TICKS = "ticks=";
    static final String WAIT = "wait=";
    static final String WAIT_DONE = "done";

    @Override
    public String getName() {
        return "hold";
    }

    @Override
    public String getDescription() {
        return "Keep a player at a position and view for some ticks, or release them";
    }

    @Override
    public String getUsage() {
        return "hold <player> <x> <y> <z> [<yaw> <pitch>] ticks=<1-" + Holds.MAX_TICKS + "> [wait=done]"
                + " | hold release <player>";
    }

    @Override
    public boolean requiresPlayer() {
        // The held player is named, so the console and a bundle run by it may hold someone.
        return false;
    }

    /** What a hold's words ask for, with {@code ~} already read against the player. */
    static final class Request {
        final double x;
        final double y;
        final double z;
        final float yaw;
        final float pitch;
        final int ticks;
        final boolean waitDone;

        Request(double x, double y, double z, float yaw, float pitch, int ticks, boolean waitDone) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.ticks = ticks;
            this.waitDone = waitDone;
        }
    }

    /**
     * Reads the words after the player's name.
     *
     * @param words the coordinates, the optional view, then the options
     * @param base  the player's x, y, z, yaw and pitch, for {@code ~} and an absent view
     * @throws CommandException a usage error for a wrong shape, the game's number errors for a bad
     *                          number, a pitch beyond 90 or ticks outside 1 to 1200
     */
    static Request parse(String[] words, double[] base) throws CommandException {
        List<String> positional = new ArrayList<String>();
        Integer ticks = null;
        boolean waitDone = false;
        for (String word : words) {
            String lower = word.toLowerCase(Locale.ROOT);
            if (lower.startsWith(TICKS)) {
                if (ticks != null) {
                    throw usage();
                }
                ticks = CommandBase.parseInt(word.substring(TICKS.length()), 1, Holds.MAX_TICKS);
            } else if (lower.startsWith(WAIT)) {
                if (!WAIT_DONE.equals(lower.substring(WAIT.length()))) {
                    throw usage();
                }
                waitDone = true;
            } else if (ticks == null && !waitDone) {
                positional.add(word);
            } else {
                // The position comes before the options, as the usage shows.
                throw usage();
            }
        }
        if (ticks == null || (positional.size() != 3 && positional.size() != 5)) {
            throw usage();
        }
        double x = CommandBase.parseDouble(base[0], positional.get(0), true);
        double y = CommandBase.parseDouble(base[1], positional.get(1), false);
        double z = CommandBase.parseDouble(base[2], positional.get(2), true);
        float yaw = (float) base[3];
        float pitch = (float) base[4];
        if (positional.size() == 5) {
            yaw = (float) CommandBase.parseDouble(base[3], positional.get(3), false);
            pitch = (float) CommandBase.parseDouble(base[4], positional.get(4), false);
            if (pitch < -90.0F || pitch > 90.0F) {
                // The game's own wording for a number out of range.
                throw new NumberInvalidException(pitch < -90.0F ? "commands.generic.num.tooSmall"
                        : "commands.generic.num.tooBig", String.valueOf(pitch), pitch < -90.0F ? -90 : 90);
            }
        }
        return new Request(x, y, z, yaw, pitch, ticks, waitDone);
    }

    private static boolean isRelease(String[] args) {
        return args.length == 2 && RELEASE.equals(args[0].toLowerCase(Locale.ROOT));
    }

    private static WrongUsageException usage() {
        return new WrongUsageException("/devtool hold <player> <x> <y> <z> [<yaw> <pitch>] ticks=<1-"
                + Holds.MAX_TICKS + "> [wait=done] | /devtool hold release <player>");
    }

    @Override
    public LineNeeds needs(String[] args) {
        if (isRelease(args)) {
            return LineNeeds.right();
        }
        return args.length < 5 ? WordCheck.wrong(this)
                : WordCheck.of(args, () -> parse(Arrays.copyOfRange(args, 1, args.length), new double[5]));
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (isRelease(args)) {
            release(server, sender, args[1]);
            return;
        }
        if (args.length < 5) {
            throw usage();
        }
        EntityPlayerMP player = online(server, sender, args[0]);
        Request request = parse(Arrays.copyOfRange(args, 1, args.length), new double[] {
                player.posX, player.posY, player.posZ, player.rotationYaw, player.rotationPitch});
        Holds.HeldPlayer held = HoldTicker.of(player);
        String tour = onTour(player);
        String refused = tour != null ? tour : refusal(held);
        if (refused != null) {
            ToolkitLog.error("Hold refused (" + refused + ")", player.getName());
            throw new CommandException(refused, player.getName());
        }
        BundleExecution run = Bundles.scheduler().getCurrentExecution();
        if (request.waitDone && run == null) {
            // Only a bundle can pause for the hold's end; a typed command must not block the server.
            ToolkitLog.error("A hold's wait needs a bundle", player.getName());
            throw new CommandException(ClientSubCommand.KEY_WAIT_OUTSIDE_BUNDLE, player.getName());
        }
        Hold hold = new Hold(player.getUniqueID(), player.getName(), player.dimension, request.x, request.y,
                request.z, request.yaw, request.pitch, request.ticks);
        Holds.start(hold, held);
        if (request.waitDone) {
            run.await(new HoldWait(hold), HoldWait.timeoutFor(request.ticks));
        }
        Replies.send(sender, "[DevToolkit] Holding " + player.getName() + " for " + request.ticks + " ticks"
                + (request.waitDone ? "; waiting until the hold ends." : "."));
    }

    private static void release(MinecraftServer server, ICommandSender sender, String name) throws CommandException {
        EntityPlayerMP player = online(server, sender, name);
        if (Tours.isOn(player.getUniqueID())) {
            // The tour's own hold: letting go of it would leave the player falling at a far place.
            ToolkitLog.error("Hold release refused (" + Tours.KEY_ACTIVE + ")", player.getName());
            throw new CommandException(Tours.KEY_ACTIVE, player.getName());
        }
        Hold released = Holds.release(player.getUniqueID(), RecordContext.snapshot(player.world));
        // Releasing a player who is not held changes nothing and is not an error: the hold may have
        // ended on its own already, and its own record says how.
        Replies.send(sender, released == null ? "[DevToolkit] " + player.getName() + " is not held."
                : "[DevToolkit] Released " + player.getName() + " after " + released.getHeldTicks() + " ticks.");
    }

    /** The refusal of a step that would take a player from a tour that has them; null when none has. */
    static String onTour(EntityPlayerMP player) {
        return Tours.isOn(player.getUniqueID()) ? Tours.KEY_ACTIVE
                : Walks.isOn(player.getUniqueID()) ? Walks.KEY_ACTIVE : null;
    }

    /**
     * Why this online player may not be held, as a key; null when they may. A dead player is
     * refused before a riding one, since a hold of either would end at its first tick.
     */
    static String refusal(Holds.HeldPlayer player) {
        if (player.isDead()) {
            return KEY_DEAD;
        }
        if (player.isRiding()) {
            return KEY_RIDING;
        }
        return null;
    }

    /** The named online player, or the refusal with its key. */
    private static EntityPlayerMP online(MinecraftServer server, ICommandSender sender, String name)
            throws CommandException {
        try {
            return CommandBase.getPlayer(server, sender, name);
        } catch (PlayerNotFoundException notOnline) {
            ToolkitLog.error("Player to hold is not online", name);
            throw new CommandException(KEY_NOT_ONLINE, name);
        }
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args) {
        if (args.length == 1) {
            List<String> first = new ArrayList<String>(Arrays.asList(server.getOnlinePlayerNames()));
            first.add(RELEASE);
            return CommandBase.getListOfStringsMatchingLastWord(args, first);
        }
        if (args.length == 2 && RELEASE.equals(args[0].toLowerCase(Locale.ROOT))) {
            return CommandBase.getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
        }
        if (args.length >= 5) {
            return CommandBase.getListOfStringsMatchingLastWord(args, TICKS, WAIT + WAIT_DONE);
        }
        return Collections.emptyList();
    }

    /**
     * Why a player who is held cannot be turned or seated: a tour's hold is the tour's own, so the
     * refusal names the step that ends it.
     */
    static String heldKey(EntityPlayerMP player) {
        return Tours.isOn(player.getUniqueID()) ? Tours.KEY_ACTIVE : Holds.KEY_ACTIVE;
    }
}
