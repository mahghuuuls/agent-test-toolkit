package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.Tags;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.land.GameGround;
import com.mahghuuuls.agenttesttoolkit.land.Ground;
import com.mahghuuuls.agenttesttoolkit.land.LandArea;
import com.mahghuuuls.agenttesttoolkit.land.LandHold;
import com.mahghuuuls.agenttesttoolkit.land.LandLimit;
import com.mahghuuuls.agenttesttoolkit.land.Lands;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.wait.WorkWait;
import com.mahghuuuls.agenttesttoolkit.work.ServerWork;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * {@code devtool land hold|watch|release|list}: keeps land loaded without a player, or reports when
 * tested land unloads. The rules are {@link Lands}'s; this class reads the words and finds the world.
 *
 * <p>A hold in a bundle waits until the land is ready. Typed by a person nothing can wait, so the
 * {@code LAND} record tells it later.
 */
public final class LandSubCommand implements SubCommand {

    static final String WAIT_TICKS = "waitTicks";
    static final int MAX_WAIT = 12_000;
    static final int DEFAULT_WAIT = 2_400;
    /** Longer than the hold's own limit, whose failure names the missing chunks. */
    private static final int WAIT_MARGIN = 40;

    @Override
    public String getName() {
        return "land";
    }

    @Override
    public String getDescription() {
        return "Keep land loaded without a player, or report when it unloads (in a test session)";
    }

    @Override
    public String getUsage() {
        return "land hold <name> <x1> <z1> <x2> <z2> [dimension=<id>] [waitTicks=<1-" + MAX_WAIT + ">]"
                + " | land watch <name> <x1> <z1> <x2> <z2> [dimension=<id>] | land release <name> | land list";
    }

    @Override
    public boolean requiresPlayer() {
        return false;
    }

    /** What a hold's or watch's words ask for. */
    static final class Request {
        final boolean hold;
        final String name;
        final LandArea area;
        final Integer dimension;
        final int waitTicks;

        Request(boolean hold, String name, LandArea area, Integer dimension, int waitTicks) {
            this.hold = hold;
            this.name = name;
            this.area = area;
            this.dimension = dimension;
            this.waitTicks = waitTicks;
        }
    }

    Request parse(boolean hold, String[] words) throws CommandException {
        OptionWords read = hold ? new OptionWords(words, getUsage(), StepDimension.OPTION, WAIT_TICKS)
                : new OptionWords(words, getUsage(), StepDimension.OPTION);
        List<String> plain = read.plain(5);
        LandArea area = new LandArea(block(plain.get(1)), block(plain.get(2)), block(plain.get(3)), block(plain.get(4)));
        Integer wait = read.number(WAIT_TICKS, 1, MAX_WAIT);
        return new Request(hold, OptionWords.name(plain.get(0)), area,
                read.number(StepDimension.OPTION, Integer.MIN_VALUE, Integer.MAX_VALUE), wait == null ? DEFAULT_WAIT : wait);
    }

    /** A block coordinate inside the world's own border of 30 million. */
    private static int block(String word) throws CommandException {
        return CommandBase.parseInt(word, -30_000_000, 30_000_000);
    }

    @Override
    public LineNeeds needs(String[] args) {
        String word = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if ("list".equals(word) && args.length == 1) {
            return LineNeeds.right();
        }
        if ("release".equals(word) && args.length == 2) {
            return LineNeeds.right();
        }
        if ("hold".equals(word) || "watch".equals(word)) {
            return WordCheck.of(args, () -> parse("hold".equals(word), Arrays.copyOfRange(args, 1, args.length)))
                    .needsSession();
        }
        return WordCheck.wrong(this);
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        String word = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if ("list".equals(word) && args.length == 1) {
            Replies.send(sender, "[DevToolkit] " + Lands.list() + " held or watched area(s); see the LAND records.");
        } else if ("release".equals(word) && args.length == 2) {
            if (!Lands.end(args[1], Lands.REASON_RELEASED)) {
                throw refused(Lands.KEY_UNKNOWN, "No such held or watched land", args[1]);
            }
            Replies.send(sender, "[DevToolkit] Land '" + args[1] + "' released.");
        } else if ("hold".equals(word) || "watch".equals(word)) {
            Request request = parse("hold".equals(word), Arrays.copyOfRange(args, 1, args.length));
            SessionSubCommand.requireTestSession("land " + word);
            if (request.hold) {
                hold(sender, request);
            } else {
                watch(sender, request);
            }
        } else {
            throw new net.minecraft.command.WrongUsageException("/devtool " + getUsage());
        }
    }

    private static void hold(ICommandSender sender, Request request) throws CommandException {
        WorldServer world = StepDimension.started(StepDimension.id(sender, request.dimension));
        // Released before the check: its tickets count against the limit of the new area.
        Lands.end(request.name, Lands.REASON_REPLACED);
        LandLimit limit = GameGround.limit(world, request.area, Tags.MOD_ID);
        if (!limit.allows()) {
            // An ended area can still be on its way back.
            Lands.finishReleases();
            limit = GameGround.limit(world, request.area, Tags.MOD_ID);
        }
        Ground ground = limit.allows() ? GameGround.toHold(world, limit, Tags.MOD_ID) : null;
        if (ground == null) {
            throw refused(Lands.KEY_LIMIT, "Forge's limits do not allow this area", limit.describe());
        }
        LandHold hold = Lands.hold(request.name, request.area, ground, request.waitTicks);
        ServerWork.start(hold);
        BundleExecution execution = Bundles.scheduler().getCurrentExecution();
        if (execution != null) {
            execution.await(new WorkWait(hold), request.waitTicks + WAIT_MARGIN);
        }
        Replies.send(sender, "[DevToolkit] Loading land '" + request.name + "': " + request.area.chunks()
                + " chunks. LAND action=ready follows.");
    }

    private static void watch(ICommandSender sender, Request request) throws CommandException {
        if (request.area.chunks() > Lands.MAX_WATCHED) {
            throw refused(Lands.KEY_LIMIT, "Too much land to watch", "asked=" + request.area.chunks()
                    + " chunks, at most " + Lands.MAX_WATCHED);
        }
        WorldServer world = StepDimension.loaded(StepDimension.id(sender, request.dimension));
        Lands.watch(request.name, request.area, GameGround.toWatch(world));
        Replies.send(sender, "[DevToolkit] Watching land '" + request.name + "': " + request.area.chunks() + " chunks.");
    }

    private static CommandException refused(String key, String message, String detail) {
        ToolkitLog.error(message, detail);
        return new CommandException(key, detail);
    }
}
