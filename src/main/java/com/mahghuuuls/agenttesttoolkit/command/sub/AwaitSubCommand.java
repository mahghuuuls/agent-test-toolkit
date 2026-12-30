package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.command.Senders;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.land.Lands;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.net.LogWatchRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import com.mahghuuuls.agenttesttoolkit.wait.ChunkReadiness;
import com.mahghuuuls.agenttesttoolkit.wait.ChunkPopulation;
import com.mahghuuuls.agenttesttoolkit.wait.ChunkRegion;
import com.mahghuuuls.agenttesttoolkit.wait.ClientPresentWait;
import com.mahghuuuls.agenttesttoolkit.wait.LogLineWait;
import com.mahghuuuls.agenttesttoolkit.wait.RecordWait;
import com.mahghuuuls.agenttesttoolkit.wait.ScreenshotWait;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Makes a bundle wait for something, with a deadline.
 *
 * <p>Inside a bundle the command registers a condition with the execution that is dispatching
 * it, exactly as {@code devtool run} registers a nested bundle, and returns at once; the
 * scheduler polls from then on. Typed by the operator there is no execution to park, so the
 * command checks once, reports, and never blocks the server thread. The record shape is the
 * same in both cases, with the bundle fields simply absent in the second.
 *
 * <p>The first check happens here, before parking. A region that is already loaded is
 * satisfied on the same tick with nothing waited, which is what a bundle running in a
 * prepared arena sees almost every time.
 */
public final class AwaitSubCommand implements SubCommand {

    private static final List<String> CONDITIONS = Arrays.asList("chunks", "screenshot", ClientPresentWait.KIND,
            RecordWait.KIND, LogLineWait.KIND);

    /** Ten seconds. Long enough for chunks near a teleport target, short enough to notice. */
    public static final int DEFAULT_TIMEOUT_TICKS = 200;
    /** Ten minutes. A wait longer than this is a hung bundle, not a slow one. */
    public static final int MAX_TIMEOUT_TICKS = 12000;
    /**
     * Five minutes, for a record or a log line: the longest a client watches its log, and a line
     * that has not come by then is not coming.
     */
    public static final int MAX_TEXT_TIMEOUT_TICKS = LogWatchRequest.MAX_DEADLINE_TICKS;
    /**
     * A client watches a little longer than the server waits, so a line seen at the last tick still
     * reaches the server, and never longer than a watch may last.
     */
    static final int CLIENT_WATCH_MARGIN_TICKS = 20;
    /**
     * Failure key for {@code await log client} asked of a client that cannot watch its log: no
     * toolkit, or one older than 1.11.0, which has no handler for the watch.
     */
    public static final String KEY_NO_CLIENT_REPORT = "devtool.await.noClientReport";

    /** The player a picture was asked of, if online, and the toolkit version their client said hello with. */
    interface PictureClients {
        EntityPlayerMP online(MinecraftServer server, UUID player);

        String helloVersion(EntityPlayerMP player);
    }

    /** The running server's players and the hellos their clients sent. */
    private static final PictureClients GAME_CLIENTS = new PictureClients() {
        @Override
        public EntityPlayerMP online(MinecraftServer server, UUID player) {
            return server.getPlayerList().getPlayerByUUID(player);
        }

        @Override
        public String helloVersion(EntityPlayerMP player) {
            return ClientCapabilities.helloVersion(player);
        }
    };

    private final PictureClients clients;

    public AwaitSubCommand() {
        this(GAME_CLIENTS);
    }

    /** For tests: the players and hellos come from the test, not a running server. */
    AwaitSubCommand(PictureClients clients) {
        this.clients = clients;
    }

    @Override
    public String getName() {
        return "await";
    }

    @Override
    public String getDescription() {
        return "Wait, with a timeout, until a region of chunks is loaded, a requested screenshot is saved, "
                + "a player's toolkit client is ready, a toolkit record is written, or a log line appears";
    }

    @Override
    public String getUsage() {
        return "await chunks <x1> <z1> <x2> <z2> [timeoutTicks] [populated] | await screenshot <label> [timeoutTicks]"
                + " | await client <player> [timeoutTicks] | await record <TYPE> [<field>=<value> ...] [timeoutTicks]"
                + " | await log server|client <text> [timeoutTicks]";
    }

    @Override
    public boolean requiresPlayer() {
        // The console can wait too; its dimension is the overworld and cannot change.
        return false;
    }

    @Override
    public LineNeeds needs(String[] args) {
        String kind = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (ScreenshotWait.KIND.equals(kind)) {
            return WordCheck.of(args, () -> readTimeout(args, SCREENSHOT_USAGE));
        }
        if (ClientPresentWait.KIND.equals(kind)) {
            LineNeeds needs = WordCheck.of(args, () -> readTimeout(args, CLIENT_USAGE));
            return args.length < 2 ? needs : needs.mayJoin(args[1]);
        }
        if (RecordWait.KIND.equals(kind)) {
            return WordCheck.of(args, () -> checkRecord(args, readRecord(args)));
        }
        if (LogLineWait.KIND.equals(kind)) {
            return WordCheck.of(args, () -> readLog(args));
        }
        return WordCheck.of(args, () -> new Chunks(args, 0.0D, 0.0D));
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        if (args.length >= 1 && ScreenshotWait.KIND.equals(args[0].toLowerCase(Locale.ROOT))) {
            awaitScreenshot(server, sender, args);
            return;
        }
        if (args.length >= 1 && ClientPresentWait.KIND.equals(args[0].toLowerCase(Locale.ROOT))) {
            awaitClient(server, sender, args);
            return;
        }
        if (args.length >= 1 && RecordWait.KIND.equals(args[0].toLowerCase(Locale.ROOT))) {
            awaitRecord(server, sender, args);
            return;
        }
        if (args.length >= 1 && LogLineWait.KIND.equals(args[0].toLowerCase(Locale.ROOT))) {
            awaitLog(server, sender, args);
            return;
        }
        String command = "devtool " + getName() + " " + String.join(" ", args);
        // Tilde-relative like every vanilla coordinate argument, so a bundle can name a region
        // around wherever the caller stands.
        Chunks chunks = new Chunks(args, sender.getPosition().getX(), sender.getPosition().getZ());
        boolean populated = chunks.populated;
        int timeout = chunks.timeout;
        ChunkRegion region = chunks.region;

        EntityPlayerMP player = Senders.asServerPlayer(sender);
        int dimension = sender.getEntityWorld().provider.getDimension();
        ChunkReadiness condition = new ChunkReadiness(server, region, dimension,
                player == null ? null : player.getUniqueID(), populated,
                (chunkX, chunkZ) -> Lands.isHeld(dimension, chunkX, chunkZ));

        BundleExecution execution = Bundles.scheduler().getCurrentExecution();
        RecordContext.Snapshot context = RecordContext.snapshot(sender);

        WaitCondition.Poll first = condition.poll(0);
        if (first.getStatus() == WaitCondition.Status.SATISFIED) {
            BundleRecorder.recordAwait(context,
                    execution == null ? null : execution.getBundleName(),
                    execution == null ? null : execution.getHash(),
                    execution == null ? -1 : execution.getLastDispatchedIndex(),
                    command, condition, "satisfied", null, 0, timeout);
            Replies.send(sender, "[DevToolkit] All "
                    + region.chunkCount() + " chunks in dimension " + dimension
                    + (populated ? " are loaded and decorated." : " are loaded."));
            return;
        }

        if (execution == null) {
            // One check, one report. Nothing to park, and blocking here would stall the
            // very server the chunks are supposed to load on.
            BundleRecorder.recordAwait(context, null, null, -1, command, condition,
                    "pending", null, 0, timeout);
            Replies.send(sender, "[DevToolkit] Not ready: "
                    + describeShortfall(condition, region)
                    + ". Outside a bundle this command checks once and does not wait.");
            return;
        }

        execution.await(condition, timeout);
        Replies.send(sender, "[DevToolkit] Waiting up to " + timeout
                + " ticks for " + region.chunkCount() + " chunks in dimension " + dimension
                + "; " + describeShortfall(condition, region) + ".");
    }

    /**
     * The refusal's text when this run asked no picture under the label, naming the two ways a
     * picture is asked so the writer can tell a misspelt label from a picture asked another way.
     */
    static String noPictureText(String label) {
        return "[DevToolkit] No screenshot labelled " + label + " was requested in this bundle, so there is none"
                + " to await. The wait tracks the pictures this run asked with devtool screenshot and with a"
                + " client step's screenshot=.";
    }

    /**
     * {@code await screenshot <label> [timeoutTicks]}: inside a bundle, parks it until the client
     * reports the latest picture this run asked under that label, with {@code devtool screenshot}
     * or a client step's {@code screenshot=}. Refused at once when the run asked none, and with
     * {@code devtool.screenshot.noReport} when the picture's client is too old to report it
     * (older than 1.10.0, or for a client step's picture older than 1.13.0), rather than left to
     * time out.
     */
    private void awaitScreenshot(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        int timeout = readTimeout(args, SCREENSHOT_USAGE);
        String label = args[1];
        BundleExecution execution = Bundles.scheduler().getCurrentExecution();
        if (execution == null) {
            // A picture is waited on only by the run that asked it; typed, there is none, and a typed
            // command must not hold the server. The same key as every other client wait typed outside one.
            ToolkitLog.error("A screenshot wait needs a bundle", sender.getName());
            throw new CommandException(ClientSubCommand.KEY_WAIT_OUTSIDE_BUNDLE, sender.getName());
        }
        ScreenshotWait condition = ScreenshotWait.forLatest(execution, label);
        if (condition == null) {
            ToolkitLog.error("No screenshot to await", label);
            throw new CommandException(noPictureText(label));
        }
        EntityPlayerMP target = clients.online(server, condition.getPlayer());
        // A player who has left is not judged by version: the logout already marked the picture as
        // never to be reported, so the wait below is cancelled on its first poll, as any wait is.
        String helloVersion = target == null ? null : clients.helloVersion(target);
        boolean fromStep = condition.isFromStep();
        String refusal = target == null ? null : ScreenshotSubCommand.reportRefusal(helloVersion, fromStep);
        if (refusal != null) {
            // The record names the version needed as the command's text does: a quiet bundle never
            // shows that text.
            Object[] arguments = ScreenshotSubCommand.reportRefusalArguments(target.getName(), helloVersion, fromStep);
            ToolkitLog.error(fromStep
                    ? "Screenshot cannot be awaited, the client does not report a client step's picture"
                    : "Screenshot cannot be awaited, the client does not report pictures", String.valueOf(arguments[0]));
            throw new CommandException(refusal, arguments);
        }
        execution.await(condition, timeout);
        Replies.send(sender, "[DevToolkit] Waiting up to " + timeout + " ticks for screenshot '" + label
                + "' to be saved.");
    }

    /**
     * {@code await client <player> [timeoutTicks]}: inside a bundle, parks it until that player is
     * online with a toolkit client that has said hello, so a step sent to it next is not refused only
     * because it is still joining. Typed, it is refused as every client wait is: only a bundle can
     * pause. Already ready, it passes at once, with its record.
     */
    private void awaitClient(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        int timeout = readTimeout(args, CLIENT_USAGE);
        String name = args[1];
        BundleExecution execution = Bundles.scheduler().getCurrentExecution();
        if (execution == null) {
            ToolkitLog.error("A client wait needs a bundle", sender.getName());
            throw new CommandException(ClientSubCommand.KEY_WAIT_OUTSIDE_BUNDLE, sender.getName());
        }
        ClientPresentWait condition = new ClientPresentWait(server, name);
        String command = "devtool " + getName() + " " + String.join(" ", args);
        if (condition.poll(0).getStatus() == WaitCondition.Status.SATISFIED) {
            BundleRecorder.recordAwait(RecordContext.snapshot(sender), execution.getBundleName(),
                    execution.getHash(), execution.getLastDispatchedIndex(), command, condition,
                    "satisfied", null, 0, timeout);
            Replies.send(sender, "[DevToolkit] " + name + " is online with a toolkit client.");
            return;
        }
        execution.await(condition, timeout);
        Replies.send(sender, "[DevToolkit] Waiting up to " + timeout + " ticks for " + name
                + " to be online with a toolkit client.");
    }

    /**
     * {@code await record <TYPE> [<field>=<value> ...] [timeoutTicks]}: inside a bundle, parks it until
     * the server writes a record of that type whose named fields have exactly those values. Only
     * records written from now on count. Typed, it is refused as every waiting step is.
     */
    private void awaitRecord(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        TimedWords words = readRecord(args);
        int timeout = words.timeout;
        BundleExecution execution = waitingRun(sender);
        checkRecord(args, words);
        park(execution, RecordWait.start(args[1], words.words, serverTick(server)), timeout);
        Replies.send(sender, "[DevToolkit] Waiting up to " + timeout + " ticks for a " + args[1] + " record.");
    }

    /**
     * {@code await log server|client <text> [timeoutTicks]}: inside a bundle, parks it until a log line
     * that is not the toolkit's own contains the text: in the server's log, or in the log of the
     * operator's client, which needs toolkit 1.11.0 to watch it. The text is the rest of the words,
     * joined by single spaces; quotes around it are taken off, so a text that ends in a number is
     * not read as the time limit.
     */
    private void awaitLog(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        TimedWords read = readLog(args);
        String where = args[1].toLowerCase(Locale.ROOT);
        int timeout = read.timeout;
        String text = logText(read.words);
        BundleExecution execution = waitingRun(sender);
        if (LogLineWait.SOURCE_SERVER.equals(where)) {
            LogLineWait condition = LogLineWait.onServer(text, serverTick(server));
            if (condition == null) {
                ToolkitLog.error("The server's log cannot be watched", text);
                throw new CommandException("[DevToolkit] The server's log cannot be watched here: its logging"
                        + " system is not log4j2's.");
            }
            park(execution, condition, timeout);
            // The text is left out of the reply: a dedicated server logs what it says to the console,
            // and the reply must not be a line the wait could match.
            Replies.send(sender, "[DevToolkit] Waiting up to " + timeout + " ticks for a server log line.");
            return;
        }
        EntityPlayerMP operator = Senders.asServerPlayer(sender);
        String helloVersion = operator == null ? null : ClientCapabilities.helloVersion(operator);
        if (operator == null || clientWatchRefusal(helloVersion) != null) {
            String who = (operator == null ? sender.getName() : operator.getName()) + " (client toolkit "
                    + (helloVersion == null ? "none" : helloVersion) + ", watching the client's log needs "
                    + ToolkitChannel.versionText(ToolkitChannel.VERSION_1_11_0) + ")";
            ToolkitLog.error("A client log line cannot be awaited, the client cannot watch its log", who);
            recordRefusedWatch(sender, execution, args, operator, text, timeout);
            throw new CommandException(KEY_NO_CLIENT_REPORT, who);
        }
        String token = ClientSubCommand.newToken();
        LogLineWait condition = LogLineWait.onClient(operator.getUniqueID(), operator.getName(), token, text,
                serverTick(server));
        int deadline = Math.min(LogWatchRequest.MAX_DEADLINE_TICKS, timeout + CLIENT_WATCH_MARGIN_TICKS);
        if (!ToolkitChannel.send(new LogWatchRequest(token, text, deadline), operator)) {
            // The version was checked above; a client the channel still will not send to is refused
            // the same way, rather than left to time out.
            condition.ended();
            recordRefusedWatch(sender, execution, args, operator, text, timeout);
            throw new CommandException(KEY_NO_CLIENT_REPORT, operator.getName());
        }
        park(execution, condition, timeout);
        // Without the text: the client logs its chat, and the reply must not be a line the watch matches.
        Replies.send(sender, "[DevToolkit] Waiting up to " + timeout + " ticks for a line in your client's log.");
    }

    /**
     * The {@code AWAIT} record of a client log wait that failed before the run could park on it, so
     * a reader who counts waits by their records finds this one too.
     */
    private void recordRefusedWatch(ICommandSender sender, BundleExecution execution, String[] args,
                                    EntityPlayerMP operator, String text, int timeout) {
        RecordContext.Snapshot context = sender.getEntityWorld() == null ? execution.getContext()
                : RecordContext.snapshot(sender);
        BundleRecorder.recordAwait(context, execution.getBundleName(), execution.getHash(),
                execution.getLastDispatchedIndex(), "devtool " + getName() + " " + String.join(" ", args),
                LogLineWait.refusedClient(operator == null ? null : operator.getName(), text), "failed",
                KEY_NO_CLIENT_REPORT, 0, timeout);
    }

    /**
     * Parks the run on a record or log wait; when the run cannot take it, the wait is ended before
     * the failure goes on, so no listener or appender is left armed by a wait nobody polls.
     */
    private static void park(BundleExecution execution, WaitCondition condition, int timeout) {
        try {
            execution.await(condition, timeout);
        } catch (RuntimeException refused) {
            condition.ended();
            throw refused;
        }
    }

    /**
     * The refusal's key for {@code await log client} on a client whose hello said this version: one
     * without a hello, or older than 1.11.0, cannot watch its log. Null when it can.
     */
    static String clientWatchRefusal(String helloVersion) {
        return ToolkitChannel.saidAtLeast(helloVersion, ToolkitChannel.VERSION_1_11_0) ? null : KEY_NO_CLIENT_REPORT;
    }

    /**
     * Takes a trailing time limit off the words of a record or log wait, 1 to
     * {@link #MAX_TEXT_TIMEOUT_TICKS}, or gives the default when the last word is not a number.
     */
    static int takeTimeout(List<String> words) throws CommandException {
        if (words.isEmpty()) {
            return DEFAULT_TIMEOUT_TICKS;
        }
        String last = words.get(words.size() - 1);
        if (!last.matches("[0-9]+")) {
            return DEFAULT_TIMEOUT_TICKS;
        }
        words.remove(words.size() - 1);
        return CommandBase.parseInt(last, 1, MAX_TEXT_TIMEOUT_TICKS);
    }

    /**
     * The text a log wait looks for: the words joined by single spaces, a pair of surrounding quotes
     * taken off; null when it is empty, too long for a watch, or holds a control character.
     */
    static String logText(List<String> words) {
        String text = String.join(" ", words);
        if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            text = text.substring(1, text.length() - 1);
        }
        if (text.isEmpty() || text.length() > LogWatchRequest.MAX_TEXT) {
            return null;
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isISOControl(text.charAt(i))) {
                return null;
            }
        }
        return text;
    }

    /** The run that is dispatching this wait; a typed wait is refused, since only a bundle can pause. */
    private static BundleExecution waitingRun(ICommandSender sender) throws CommandException {
        BundleExecution execution = Bundles.scheduler().getCurrentExecution();
        if (execution == null) {
            ToolkitLog.error("A record or log wait needs a bundle", sender.getName());
            throw new CommandException(ClientSubCommand.KEY_WAIT_OUTSIDE_BUNDLE, sender.getName());
        }
        return execution;
    }

    private static final String SCREENSHOT_USAGE = "/devtool await screenshot <label> [timeoutTicks]";
    private static final String RECORD_USAGE =
            "/devtool await record <TYPE> [<field>=<value> ...] [timeoutTicks]";
    private static final String CLIENT_USAGE = "/devtool await client <player> [timeoutTicks]";

    /** The words of {@code await chunks}, read. */
    private final class Chunks {
        final ChunkRegion region;
        final int timeout;
        /** The last word when given: loaded is not decorated, and a test that clears an area needs the
         * generator to have finished writing into it. */
        final boolean populated;

        Chunks(String[] args, double baseX, double baseZ) throws CommandException {
            populated = args.length > 5 && POPULATED.equals(args[args.length - 1].toLowerCase(Locale.ROOT));
            int words = populated ? args.length - 1 : args.length;
            if (words < 5 || !"chunks".equals(args[0].toLowerCase(Locale.ROOT))) {
                throw new WrongUsageException("/devtool " + getUsage());
            }
            region = ChunkRegion.ofBlocks(floor(CommandBase.parseCoordinate(baseX, args[1], false).getResult()),
                    floor(CommandBase.parseCoordinate(baseZ, args[2], false).getResult()),
                    floor(CommandBase.parseCoordinate(baseX, args[3], false).getResult()),
                    floor(CommandBase.parseCoordinate(baseZ, args[4], false).getResult()));
            timeout = words > 5 ? CommandBase.parseInt(args[5], 1, MAX_TIMEOUT_TICKS) : DEFAULT_TIMEOUT_TICKS;
            if (!region.isWithinCap()) {
                // Refused before any waiting, so an oversized region is a usage mistake the
                // author sees at once rather than a slow server they notice later.
                throw new CommandException("Region covers " + region.chunkCount()
                        + " chunks; the most a barrier may watch is " + ChunkRegion.MAX_CHUNKS + ".");
            }
        }
    }

    /** The timeout after a wait's one name. */
    private static int readTimeout(String[] args, String usage) throws CommandException {
        if (args.length < 2 || args.length > 3) {
            throw new WrongUsageException(usage);
        }
        return args.length > 2 ? CommandBase.parseInt(args[2], 1, MAX_TIMEOUT_TICKS) : DEFAULT_TIMEOUT_TICKS;
    }

    /** The words after a wait's first two, and the timeout taken off their end. */
    private static final class TimedWords {
        final List<String> words;
        final int timeout;

        TimedWords(String[] args) throws CommandException {
            words = new ArrayList<String>(Arrays.asList(args).subList(2, args.length));
            timeout = takeTimeout(words);
        }
    }

    private static TimedWords readRecord(String[] args) throws CommandException {
        if (args.length < 2) {
            throw new WrongUsageException(RECORD_USAGE);
        }
        return new TimedWords(args);
    }

    /** Whether the type and the fields are ones a record can have. */
    private static void checkRecord(String[] args, TimedWords read) throws CommandException {
        try {
            RecordWait.check(args[1], read.words);
        } catch (IllegalArgumentException wrong) {
            throw new CommandException("[DevToolkit] " + wrong.getMessage() + " Usage: " + RECORD_USAGE);
        }
    }

    private static TimedWords readLog(String[] args) throws CommandException {
        String usage = "/devtool await log server|client <text> [timeoutTicks]";
        String where = args.length < 3 ? "" : args[1].toLowerCase(Locale.ROOT);
        if (!LogLineWait.SOURCE_SERVER.equals(where) && !LogLineWait.SOURCE_CLIENT.equals(where)) {
            throw new WrongUsageException(usage);
        }
        TimedWords read = new TimedWords(args);
        if (logText(read.words) == null) {
            throw new WrongUsageException(usage + " (the text is 1 to " + LogWatchRequest.MAX_TEXT
                    + " characters without control characters)");
        }
        return read;
    }

    /** The overworld's tick, the clock a matched line is stamped with; -1 without a server. */
    private static LongSupplier serverTick(final MinecraftServer server) {
        return new LongSupplier() {
            @Override
            public long getAsLong() {
                World overworld = server == null ? null : server.getEntityWorld();
                return overworld == null ? -1L : overworld.getTotalWorldTime();
            }
        };
    }

    private static String describeShortfall(ChunkReadiness condition, ChunkRegion region) {
        String loaded = condition.getLoadedCount() + " of " + region.chunkCount() + " chunks in "
                + region.bounds() + " are loaded";
        if (condition.getFirstUnloaded() != null) {
            return loaded + ", first missing " + condition.getFirstUnloaded();
        }
        ChunkPopulation.Result population = condition.getPopulation();
        return population == null ? loaded : loaded + "; " + population.getDecoratedCount() + " of "
                + population.getCheckedCount() + " decorated, first not yet " + population.getFirstNotDecorated();
    }

    private static final String POPULATED = "populated";

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender,
                                          String[] args) {
        if (args.length <= 1) {
            return CommandBase.getListOfStringsMatchingLastWord(args, CONDITIONS);
        }
        return Collections.emptyList();
    }
}
