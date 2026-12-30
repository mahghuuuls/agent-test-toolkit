package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.Senders;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.hold.HoldTicker;
import com.mahghuuuls.agenttesttoolkit.hold.Holds;
import com.mahghuuuls.agenttesttoolkit.inbox.HideSet;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import com.mahghuuuls.agenttesttoolkit.tour.TourPlace;
import com.mahghuuuls.agenttesttoolkit.tour.TourRun;
import com.mahghuuuls.agenttesttoolkit.tour.Tours;
import com.mahghuuuls.agenttesttoolkit.wait.TourWait;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * {@code /devtool tour <label> <place> ...}: one picture from each place in order, and the player back
 * at the first place whatever happens. In a bundle the run waits until the tour is over.
 */
public final class TourSubCommand implements SubCommand {

    public static final String KEY_PLAYER_REQUIRED = "devtool.tour.playerRequired";
    static final int MAX_PLACES = 64;
    static final int DEFAULT_LAND_TICKS = 200;
    static final int MAX_LAND_TICKS = 1200;
    /** What a picture may take beyond its settling and its land: a client that draws slowly still answers in it. */
    static final int ANSWER_TICKS = 100;
    private static final String STOP = "stop";
    private static final String PLAYER = "player";

    @Override
    public String getName() {
        return "tour";
    }

    @Override
    public String getDescription() {
        return "Take one screenshot from each of up to " + MAX_PLACES + " places and bring the player back";
    }

    @Override
    public String getUsage() {
        return "tour <label> <place> ... [player=<name>] [hide=chat|hud|toasts[,...]] [landTicks=<0-" + MAX_LAND_TICKS
                + ">] [refuseInBlock=true], with 1 to " + MAX_PLACES + " places as [<name>@]<x>,<y>,<z>,<yaw>,<pitch> | tour stop [player=<name>]";
    }

    @Override
    public boolean requiresPlayer() {
        // The player may be named, so the console and the server's inbox can send someone on a tour.
        return false;
    }

    static final class Request {
        /** Null for {@code tour stop}. */
        String label;
        final List<TourPlace> places = new ArrayList<TourPlace>();
        String player;
        String hide = ScreenshotRequest.HIDE_NONE;
        int landTicks = DEFAULT_LAND_TICKS;
        boolean refuseInBlock;

        /** The toolkit the player's client needs for it. */
        int[] neededVersion() {
            return refuseInBlock ? ToolkitChannel.VERSION_1_17_0 : ToolkitChannel.VERSION_1_16_0;
        }
    }

    Request parse(String[] args) throws CommandException {
        Request request = new Request();
        if (args.length > 0 && STOP.equals(args[0].toLowerCase(Locale.ROOT))) {
            OptionWords words = new OptionWords(Arrays.copyOfRange(args, 1, args.length), getUsage(), PLAYER);
            words.plain(0);
            request.player = words.text(PLAYER);
            return request;
        }
        OptionWords words = new OptionWords(args, getUsage(), PLAYER, "hide", "landTicks",
                PictureOptions.REFUSE_IN_BLOCK);
        int count = words.plainCount() - 1;
        if (count < 1 || count > MAX_PLACES) {
            throw words.wrong();
        }
        List<String> plain = words.plain(count + 1);
        request.label = plain.get(0);
        Set<String> labels = new HashSet<String>();
        for (int i = 1; i <= count; i++) {
            TourPlace place = place(request.label, i, plain.get(i), words);
            // The records and the files of two places with one label could not be told apart.
            if (!labels.add(place.getLabel().toLowerCase(Locale.ROOT))) {
                throw words.wrong();
            }
            request.places.add(place);
        }
        request.player = words.text(PLAYER);
        if (words.text("hide") != null) {
            request.hide = HideSet.canonical(words.text("hide"));
            if (request.hide == null || ScreenshotRequest.HIDE_NONE.equals(request.hide)) {
                throw words.wrong();
            }
        }
        Integer ticks = words.number("landTicks", 0, MAX_LAND_TICKS);
        String refuse = words.text(PictureOptions.REFUSE_IN_BLOCK);
        if (refuse != null && !"true".equals(refuse)) {
            throw words.wrong();
        }
        request.refuseInBlock = refuse != null;
        request.landTicks = ticks == null ? DEFAULT_LAND_TICKS : ticks.intValue();
        return request;
    }

    /** Reads {@code [<name>@]<x>,<y>,<z>,<yaw>,<pitch>}; a place without a name is called by its number. */
    static TourPlace place(String tour, int number, String word, OptionWords words) throws CommandException {
        int at = word.indexOf('@');
        String label = tour + "-" + (at < 0 ? String.valueOf(number) : word.substring(0, at));
        String[] numbers = word.substring(at + 1).split(",", -1);
        if (at == 0 || numbers.length != 5 || !ScreenshotRequest.isValidLabel(label)) {
            throw words.wrong();
        }
        return new TourPlace(label, coordinate(numbers[0], true, words), height(numbers[1], words),
                coordinate(numbers[2], true, words), (float) coordinate(numbers[3], false, words),
                (float) CommandBase.parseDouble(numbers[4], -90.0D, 90.0D));
    }

    /** As the game's own teleport reads it: a whole number of x or z is the middle of its block. */
    private static double coordinate(String word, boolean centre, OptionWords words) throws CommandException {
        if (word.startsWith("~")) {
            // Counted from what? The player is somewhere else at every place.
            throw words.wrong();
        }
        return CommandBase.parseDouble(0.0D, word, centre);
    }

    private static double height(String word, OptionWords words) throws CommandException {
        if (word.startsWith("~")) {
            throw words.wrong();
        }
        return CommandBase.parseDouble(0.0D, word, -4096, 4096, false);
    }

    private static boolean isTooOld(String helloVersion, Request request) {
        return helloVersion == null || !ToolkitChannel.atLeast(helloVersion, request.neededVersion());
    }

    @Override
    public LineNeeds needs(String[] args) {
        Request[] read = new Request[1];
        LineNeeds needs = WordCheck.of(args, () -> read[0] = parse(args));
        Request request = read[0];
        return request == null || request.label == null || request.player == null ? needs
                : needs.client(request.player, version -> isTooOld(version, request));
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        Request request = parse(args);
        EntityPlayerMP player = player(server, sender, request.player, KEY_PLAYER_REQUIRED);
        if (request.label == null) {
            TourRun stopped = Tours.end(player.getUniqueID(), TourRun.STOPPED);
            Replies.send(sender, "[DevToolkit] " + player.getName() + (stopped == null ? " is on no tour."
                    : (stopped.isReturned() ? " is back from the tour '" : " could not be brought back from the tour '")
                            + stopped.getLabel() + "'."));
            return;
        }
        String tour = HoldSubCommand.onTour(player);
        String refused = tour != null ? tour
                : Holds.isHeld(player.getUniqueID()) ? Holds.KEY_ACTIVE : HoldSubCommand.refusal(HoldTicker.of(player));
        if (refused != null) {
            ToolkitLog.error("Tour refused (" + refused + ")", player.getName());
            throw new CommandException(refused, player.getName());
        }
        refuseClient(player, request);

        BundleExecution run = Bundles.scheduler().getCurrentExecution();
        int limit = TourGround.SETTLE_TICKS + request.landTicks + ANSWER_TICKS;
        TourRun started = Tours.start(player.getUniqueID(), player.getName(), request.label, request.places,
                new TourGround(server, sender, run, player, request.hide, request.landTicks,
                        request.refuseInBlock), limit);
        if (run != null) {
            // Longer than all its pictures together, so the tour ends by its own limits and says how.
            run.await(new TourWait(player.getUniqueID(), started), (limit + 2) * (request.places.size() + 1));
        }
        Replies.send(sender, "[DevToolkit] " + player.getName() + (started.isOver() ? " could not start the tour '"
                : " is on the tour '") + request.label + "' of " + request.places.size() + " places.");
    }

    static EntityPlayerMP player(MinecraftServer server, ICommandSender sender, String named, String required)
            throws CommandException {
        if (named != null) {
            return CommandBase.getPlayer(server, sender, named);
        }
        EntityPlayer self = Senders.asPlayer(sender);
        if (!(self instanceof EntityPlayerMP)) {
            throw new CommandException(required);
        }
        return (EntityPlayerMP) self;
    }

    private static void refuseClient(EntityPlayerMP player, Request request) throws CommandException {
        String version = ClientCapabilities.helloVersion(player);
        boolean toolkit = ToolkitChannel.canReceive(player);
        if (toolkit && !isTooOld(version, request)) {
            return;
        }
        Object[] arguments = toolkit ? ClientRequestGate.versionArguments(player.getName(), version,
                request.neededVersion(), "this tour") : new Object[] {player.getName()};
        ToolkitLog.error(toolkit ? "A tour needs a newer toolkit on the client" : "Tour target has no toolkit",
                String.valueOf(arguments[0]));
        throw new CommandException(ScreenshotSubCommand.KEY_NO_CLIENT, arguments);
    }
}
