package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.blocks.BlockBox;
import com.mahghuuuls.agenttesttoolkit.blocks.BlockFilter;
import com.mahghuuuls.agenttesttoolkit.blocks.CompareJob;
import com.mahghuuuls.agenttesttoolkit.blocks.CountFilter;
import com.mahghuuuls.agenttesttoolkit.blocks.CountJob;
import com.mahghuuuls.agenttesttoolkit.blocks.GameBlocks;
import com.mahghuuuls.agenttesttoolkit.blocks.Snapshots;
import com.mahghuuuls.agenttesttoolkit.blocks.UpdateJob;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.inspect.LoadedPositions;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import com.mahghuuuls.agenttesttoolkit.wait.WorkWait;
import com.mahghuuuls.agenttesttoolkit.work.ServerJob;
import com.mahghuuuls.agenttesttoolkit.work.ServerWork;
import net.minecraft.block.Block;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * {@code devtool blocks snapshot|compare|forget|count|update}: remembers a box of blocks and says
 * what changed in it, counts an area, and gives the blocks of one kind an update.
 *
 * <p>Each works in parts over several ticks and loads nothing. In a bundle, and for a request of an
 * inbox, the step waits for the end; typed by a person the records tell it.
 */
public final class BlocksSubCommand implements SubCommand {

    public static final String KEY_OTHER_WORLD = "devtool.blocks.otherWorld";
    public static final String KEY_UNKNOWN = "devtool.blocks.unknown";
    public static final String KEY_TOO_LARGE = "devtool.blocks.tooLarge";
    /** Another step still works on the snapshot of this name. */
    public static final String KEY_BUSY = "devtool.blocks.busy";
    /** The file of a remembered box could not be read or removed. */
    public static final String KEY_FILE = "devtool.blocks.failed";

    static final long MAX_BLOCKS = 16_777_216L;
    static final int MAX_COUNT_CHUNKS = 4_096;
    static final int MAX_PLACES = 64;
    static final int MAX_LISTED = 1_024;
    static final int DEFAULT_LISTED = 16;
    /** Ten minutes: far longer than the largest box takes, so only a server that stands still meets it. */
    private static final int WAIT_TICKS = 12_000;

    private static final String BOX = "<x1> <y1> <z1> <x2> <y2> <z2> [dimension=<id>]";

    @Override
    public String getName() {
        return "blocks";
    }

    @Override
    public String getDescription() {
        return "Remember and compare a box of blocks, count its blocks, or give them an update";
    }

    @Override
    public String getUsage() {
        return "blocks snapshot <name> " + BOX
                + " | blocks compare <name> [from=<block>] [to=<block>] [limit=<0-" + MAX_LISTED + ">] [expect=<n>]"
                + " | blocks forget <name> | blocks count " + BOX
                + " [states=true] [block=<block>] [blockLight=<min>-<max>] [skyLight=<min>-<max>] [positions=<0-" + MAX_PLACES + ">]"
                + " | blocks update <block> " + BOX;
    }

    @Override
    public boolean requiresPlayer() {
        return false;
    }

    /** What the words ask for; the fields a word does not use stay null. */
    static final class Request {
        final String word;
        String name;
        BlockBox box;
        Integer dimension;
        boolean byState;
        BlockFilter block;
        CountFilter only;
        int places;
        CompareJob.Request compare;

        Request(String word) {
            this.word = word;
        }
    }

    /** Reads the words alone; whether a block exists is asked of the game when the step runs. */
    Request parse(String[] args) throws CommandException {
        Request request = new Request(args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT));
        String[] rest = args.length == 0 ? args : Arrays.copyOfRange(args, 1, args.length);
        if ("snapshot".equals(request.word)) {
            OptionWords words = new OptionWords(rest, getUsage(), StepDimension.OPTION);
            List<String> plain = words.plain(7);
            request.name = OptionWords.name(plain.get(0));
            box(request, words, plain.subList(1, 7));
        } else if ("count".equals(request.word)) {
            OptionWords words = new OptionWords(rest, getUsage(), StepDimension.OPTION, "states", "block",
                    "blockLight", "skyLight", "positions");
            box(request, words, words.plain(6));
            String states = words.text("states");
            if (states != null && !"true".equals(states) && !"false".equals(states)) {
                throw words.wrong();
            }
            request.byState = "true".equals(states);
            request.only = new CountFilter(filter(words, words.text("block")), range(words, "blockLight"),
                    range(words, "skyLight"));
            Integer places = words.number("positions", 0, MAX_PLACES);
            request.places = places == null ? 0 : places;
            if (request.box.chunks() > MAX_COUNT_CHUNKS) {
                throw tooLarge(request.box.chunks() + " chunks, at most " + MAX_COUNT_CHUNKS);
            }
        } else if ("update".equals(request.word)) {
            OptionWords words = new OptionWords(rest, getUsage(), StepDimension.OPTION);
            List<String> plain = words.plain(7);
            request.block = filter(words, plain.get(0));
            box(request, words, plain.subList(1, 7));
        } else if ("compare".equals(request.word)) {
            OptionWords words = new OptionWords(rest, getUsage(), "from", "to", "limit", "expect");
            request.name = OptionWords.name(words.plain(1).get(0));
            Integer limit = words.number("limit", 0, MAX_LISTED);
            request.compare = new CompareJob.Request(filter(words, words.text("from")), filter(words, words.text("to")),
                    limit == null ? DEFAULT_LISTED : limit, words.number("expect", 0, Integer.MAX_VALUE));
        } else if ("forget".equals(request.word) && rest.length == 1) {
            request.name = OptionWords.name(rest[0]);
        } else {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        if (request.box != null && !"count".equals(request.word) && request.box.volume() > MAX_BLOCKS) {
            throw tooLarge(request.box.volume() + " blocks, at most " + MAX_BLOCKS);
        }
        return request;
    }

    private static BlockFilter filter(OptionWords words, String word) throws CommandException {
        if (word == null) {
            return null;
        }
        BlockFilter filter = BlockFilter.parse(word);
        if (filter == null) {
            throw words.wrong();
        }
        return filter;
    }

    private static CountFilter.Range range(OptionWords words, String option) throws CommandException {
        String word = words.text(option);
        CountFilter.Range range = word == null ? null : CountFilter.Range.parse(word);
        if (word != null && range == null) {
            throw words.wrong();
        }
        return range;
    }

    private static void box(Request request, OptionWords words, List<String> corners) throws CommandException {
        int[] at = new int[6];
        for (int i = 0; i < 6; i++) {
            boolean height = i % 3 == 1;
            at[i] = CommandBase.parseInt(corners.get(i), height ? 0 : -30_000_000, height ? 255 : 30_000_000);
        }
        request.box = new BlockBox(at[0], at[1], at[2], at[3], at[4], at[5]);
        request.dimension = words.number(StepDimension.OPTION, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    private static CommandException tooLarge(String detail) {
        return new CommandException(KEY_TOO_LARGE, detail);
    }

    @Override
    public LineNeeds needs(String[] args) {
        return WordCheck.of(args, () -> parse(args));
    }

    private static File directory(String name) {
        return new File(ToolkitConfigLoader.getConfigDirectory(), name);
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        Request request = parse(args);
        if (request.name != null && ServerWork.any(Snapshots.uses(request.name))) {
            throw refused(KEY_BUSY, "Another step still works on this snapshot", request.name);
        }
        try {
            if ("forget".equals(request.word)) {
                if (!Snapshots.forget(request.name, directory("snapshots"))) {
                    throw refused(KEY_UNKNOWN, "No such snapshot of blocks", request.name);
                }
                Replies.send(sender, "[DevToolkit] Snapshot '" + request.name + "' deleted.");
                return;
            }
            start(sender, request, "compare".equals(request.word) ? compare(request) : onBox(sender, request));
        } catch (IOException e) {
            throw refused(KEY_FILE, "The snapshot's file failed", request.name + ": " + e.getMessage());
        }
    }

    private static void start(ICommandSender sender, Request request, ServerJob job) {
        ServerWork.start(job);
        BundleExecution execution = Bundles.scheduler().getCurrentExecution();
        if (execution != null) {
            execution.await(new WorkWait(job), WAIT_TICKS);
        }
        Replies.send(sender, "[DevToolkit] blocks " + request.word + " started; its records follow.");
    }

    private static ServerJob onBox(ICommandSender sender, Request request) throws CommandException {
        GameBlocks source = new GameBlocks(StepDimension.loaded(StepDimension.id(sender, request.dimension)));
        if ("count".equals(request.word)) {
            if (request.only.getBlock() != null) {
                requireBlock(request.only.getBlock());
            }
            return new CountJob(request.box, source, request.byState, directory("results"), request.only, request.places);
        }
        if ("update".equals(request.word)) {
            requireBlock(request.block);
            requireLoaded(UpdateJob.firstChunkMissing(request.box, source), source);
            return new UpdateJob(request.block, request.box, source);
        }
        requireLoaded(Snapshots.firstChunkMissing(request.box, source), source);
        return Snapshots.save(request.name, request.box, source, worldKey(), directory("snapshots"));
    }

    private static ServerJob compare(Request request) throws CommandException, IOException {
        CompareJob.Opened opened = CompareJob.open(request.name, directory("snapshots"), MAX_BLOCKS);
        if (opened == null) {
            throw refused(KEY_UNKNOWN, "No such snapshot of blocks", request.name);
        }
        boolean started = false;
        try {
            if (!opened.getWorld().equals(worldKey())) {
                throw refused(KEY_OTHER_WORLD, "The snapshot is of another world", request.name);
            }
            // A block that is gone with its mod is still a name in the file.
            for (BlockFilter filter : opened.unknownIn(request.compare)) {
                requireBlock(filter);
            }
            GameBlocks source = new GameBlocks(StepDimension.loaded(opened.getDimension()));
            requireLoaded(Snapshots.firstChunkMissing(opened.getBox(), source), source);
            started = true;
            return opened.compare(source, request.compare);
        } finally {
            if (!started) {
                opened.close();
            }
        }
    }

    /** The world as the session knows it: its save folder and seed. */
    private static String worldKey() {
        String key = ToolkitState.getCurrentWorldKey();
        return key == null ? "" : key;
    }

    /** A wrong name must not read as "no such change". */
    private static void requireBlock(BlockFilter filter) throws CommandException {
        if (!Block.REGISTRY.containsKey(new ResourceLocation(filter.getBlock()))) {
            throw refused(FindSubCommand.KEY_UNKNOWN_BLOCK, "Unknown block", filter.getBlock());
        }
    }

    private static void requireLoaded(String chunk, GameBlocks source) throws CommandException {
        if (chunk != null) {
            throw refused(LoadedPositions.KEY_NOT_LOADED, "Land not loaded",
                    "chunk " + chunk + " in dimension " + source.dimension());
        }
    }

    private static CommandException refused(String key, String message, String detail) {
        ToolkitLog.error(message, detail);
        return new CommandException(key, detail);
    }
}
