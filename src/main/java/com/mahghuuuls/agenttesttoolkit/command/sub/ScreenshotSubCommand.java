package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.Senders;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.inbox.HideSet;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.PictureReport;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotReport;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import com.mahghuuuls.agenttesttoolkit.wait.ScreenshotWait;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;

/**
 * Asks a player's client to save a screenshot after a delay (REQ-187).
 *
 * <p>The target is the named player, or else the sender, which in a bundle is the player who
 * ran it and through the inbox is its operator. A client without the toolkit is never sent
 * anything: the command fails with {@code devtool.screenshot.noClient} instead.
 */
public final class ScreenshotSubCommand implements SubCommand {

    /** Failure key for a target whose client cannot receive the request. Tolerable by declaration. */
    public static final String KEY_NO_CLIENT = "devtool.screenshot.noClient";
    /**
     * Failure key for a wait on a picture whose client cannot report it: one whose hello said a
     * version older than 1.10.0, or none. Refused at once rather than left to time out.
     */
    public static final String KEY_NO_REPORT = "devtool.screenshot.noReport";
    /**
     * Failure key for a picture asked of a player under a label and request tick a run already
     * keeps a picture under, from {@code devtool screenshot} or a client step's {@code screenshot=}:
     * both would share one file and one report. Refused before anything is sent.
     */
    public static final String KEY_LABEL_IN_USE = "devtool.screenshot.labelInUse";
    /**
     * Failure key for a picture asked with {@code refuseInBlock=true} whose view a block hid: no file is
     * made. Said at a wait on it.
     */
    public static final String KEY_IN_BLOCK = ScreenshotWait.KEY_IN_BLOCK;
    private static final String HIDE_PREFIX = "hide=";

    @Override
    public String getName() {
        return "screenshot";
    }

    @Override
    public String getDescription() {
        return "Ask a player's client to save a labelled screenshot after a delay";
    }

    @Override
    public String getUsage() {
        return "screenshot <label> [delayTicks] [player] [hide=chat|hud|toasts[,...]]"
                + " [find=#RRGGBB[,...] [tolerance=<0-64>]] [region=<x>,<y>,<width>,<height> [anchor=<point>]]"
                + " [camera=<yaw>,<pitch>,<distance>] [burst=<2-100> every=<1-20> [clip=mp4|gif|sheet[,...] [slow=<1-20>]]]"
                + " [land=<x>,<z>[,<x2>,<z2>] [landTicks=<1-1200>]] [refuseInBlock=true]";
    }

    @Override
    public boolean requiresPlayer() {
        // A named player is enough; checked below.
        return false;
    }

    /**
     * The refusal's arguments when the client's hello is older than what this {@code hide} or an option needs,
     * by the version rule the client steps share; null when the picture may be asked. An older
     * client would take the picture with what it was asked to leave out, or drop a set it cannot
     * read. The message names both versions, in the one argument an older client's own language
     * file shows.
     *
     * @param helloVersion the version the client said hello with; null before any hello
     */
    static Object[] tooOld(String player, String helloVersion, String hide, PictureOptions options) {
        int[] needed = options.isRefuseInBlock() ? ToolkitChannel.VERSION_1_17_0 : options.isEmpty() ? ClientRequestGate.hideVersion(hide)
                : options.getLandChunks() == null ? ToolkitChannel.VERSION_1_14_0 : ToolkitChannel.VERSION_1_16_0;
        if (needed == null || (helloVersion != null && ToolkitChannel.atLeast(helloVersion, needed))) {
            return null;
        }
        return ClientRequestGate.versionArguments(player, helloVersion, needed, "this screenshot");
    }

    /**
     * The refusal's key when a picture {@code devtool screenshot} asked of a client that said hello
     * with this version cannot be waited on, since that client never reports it; null when it can.
     */
    static String reportRefusal(String helloVersion) {
        return reportRefusal(helloVersion, false);
    }

    /**
     * The same for a picture of either source: a client reports a {@code devtool screenshot}
     * picture from 1.10.0, and a client step's picture from 1.13.0.
     *
     * @param fromStep whether a client step's {@code screenshot=} asked the picture
     */
    static String reportRefusal(String helloVersion, boolean fromStep) {
        boolean reports = fromStep ? ToolkitChannel.reportsStepPictures(helloVersion)
                : ToolkitChannel.readsNoticesAndSendsReports(helloVersion);
        return reports ? null : KEY_NO_REPORT;
    }

    /**
     * That refusal's arguments: the client's version and the one that reports such a picture,
     * folded into the first argument as every version refusal folds them.
     */
    static Object[] reportRefusalArguments(String player, String helloVersion, boolean fromStep) {
        return fromStep
                ? ClientRequestGate.versionArguments(player, helloVersion, ToolkitChannel.VERSION_1_13_0,
                        "reporting a client step's picture")
                : ClientRequestGate.versionArguments(player, helloVersion, ToolkitChannel.VERSION_1_10_0,
                        "reporting a picture");
    }

    /**
     * Refuses a picture asked of this player under a label and request tick a run still keeps a
     * picture under: both would be written to the same file, and the first report would settle a
     * wait on either, so the second is refused before it is asked, with a record and
     * {@link #KEY_LABEL_IN_USE}, whose text names the player, the label and the tick.
     */
    static void refuseIfAsked(EntityPlayerMP target, String label, long requestTick) throws CommandException {
        PictureAsk.Refusal refusal = PictureAsk.labelRefusal(target, label, requestTick);
        if (refusal != null) {
            throw refusal.recorded();
        }
    }

    @Override
    public LineNeeds needs(String[] args) {
        Words[] read = new Words[1];
        LineNeeds needs = WordCheck.of(args, () -> read[0] = read(args));
        Words words = read[0];
        return words == null || words.player == null ? needs : needs.client(words.player,
                version -> PictureAsk.clientRefusal(words.player, true, version, words.hide, words.options, false) != null);
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        Words words;
        try {
            words = read(args);
        } catch (LoggedRefusal refused) {
            throw refused.recorded();
        }
        EntityPlayerMP target;
        if (words.player != null) {
            target = CommandBase.getPlayer(server, sender, words.player);
        } else {
            EntityPlayer self = Senders.asPlayer(sender);
            if (!(self instanceof EntityPlayerMP)) {
                throw new CommandException("[DevToolkit] screenshot needs a player: name one, or run it as a player.");
            }
            target = (EntityPlayerMP) self;
        }

        PictureAsk ask = new PictureAsk(target, words.label, words.delay, words.hide, words.options);
        PictureAsk.Refusal refusal = ask.refusal(false);
        if (refusal != null) {
            throw refusal.recorded();
        }
        ask.send(sender);
        Replies.send(sender, "[DevToolkit] " + (words.options.getBurst() > 0 ? words.options.getBurst() + " screenshots '" : "Screenshot '")
                + words.label + "' requested from "
                + target.getName() + (words.delay > 0 ? " in " + words.delay + " ticks." : "."));
    }

    /** The command's words, read. */
    private static final class Words {
        String label;
        int delay;
        /** Null for the caller's own client. */
        String player;
        String hide;
        PictureOptions options;
    }

    private Words read(String[] args) throws CommandException {
        Words read = new Words();
        // The options are the last words, in any order, so the positional words keep their places.
        List<String> words = new ArrayList<String>();
        while (args.length > 1 && args[args.length - 1].indexOf('=') > 0) {
            String option = args[args.length - 1];
            if (!option.startsWith(HIDE_PREFIX)) {
                words.add(option);
            } else {
                String hide = HideSet.canonical(option.substring(HIDE_PREFIX.length()));
                if (read.hide != null || hide == null || ScreenshotRequest.HIDE_NONE.equals(hide)) {
                    throw new WrongUsageException("/devtool " + getUsage());
                }
                read.hide = hide;
            }
            args = java.util.Arrays.copyOf(args, args.length - 1);
        }
        if (read.hide == null) {
            read.hide = ScreenshotRequest.HIDE_NONE;
        }
        read.options = PictureOptions.parse(words);
        if (read.options == null || args.length < 1 || args.length > 3) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        read.label = args[0];
        if (!ScreenshotRequest.isValidLabel(read.label)) {
            throw new LoggedRefusal("Screenshot label refused", read.label, "A screenshot label is 1 to 48 letters, digits, '_' or '-'.");
        }
        read.delay = args.length >= 2 ? CommandBase.parseInt(args[1], 0, ScreenshotRequest.MAX_DELAY_TICKS) : 0;
        read.player = args.length == 3 ? args[2] : null;
        return read;
    }

    /**
     * Writes the server's record of a client's picture report and hands the report to the waits.
     * Installed as the channel's report receiver at mod start; called on the server thread with the
     * current player, only for a valid report from a 1.10.0 client or later.
     */
    public static final class ReportRecorder implements ToolkitChannel.ReportReceiver {
        @Override
        public void receive(EntityPlayerMP player, ScreenshotReport report) {
            LogRecord record = RecordContext.stamp(LogRecord.of(EventType.SCREENSHOT), player);
            SessionStamp.apply(record);
            record.add("side", "SERVER");
            record.add("action", report.isSaved() ? "saved" : "failed");
            record.add("player", player.getName());
            record.add("label", report.getLabel());
            record.add("requestTick", report.getRequestTick());
            record.add("file", report.getFile());
            record.add("frameClientTick", report.getFrameClientTick());
            record.add("reason", report.getReason());
            record.add("screen", report.getScreen());
            if (report.getViewCovered() != null) {
                record.add("eyesInBlock", report.getEyesInBlock()).add("viewCovered", report.getViewCovered().booleanValue());
            }
            ToolkitLog.write(record);
            ClientReports.pictureReported(player.getUniqueID(), report.getLabel(), report.getRequestTick(),
                    report.isSaved(), report.getFile(), report.getFrameClientTick(), report.getReason(),
                    report.getScreen(), report.getEyesInBlock(), report.getViewCovered());
        }

        /** Kept for the run's own assertions; the client's log has the records. */
        @Override
        public void receive(EntityPlayerMP player, PictureReport report) {
            ClientReports.pictureMeasured(player.getUniqueID(), report);
        }
    }
}
