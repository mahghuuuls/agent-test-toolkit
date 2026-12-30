package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.hold.HoldTicker;
import com.mahghuuuls.agenttesttoolkit.hold.Holds;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import com.mahghuuuls.agenttesttoolkit.tour.TourPlace;
import com.mahghuuuls.agenttesttoolkit.tour.Tours;
import com.mahghuuuls.agenttesttoolkit.wait.WalkWait;
import com.mahghuuuls.agenttesttoolkit.walk.WalkPlace;
import com.mahghuuuls.agenttesttoolkit.walk.WalkRun;
import com.mahghuuuls.agenttesttoolkit.walk.Walks;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * {@code /devtool walk}: takes a person to places they judge themselves. They walk there freely and
 * answer with a key, and nothing in it is ever answered for them.
 */
public final class WalkSubCommand implements SubCommand {

    public static final String KEY_NO_PLACES = "devtool.walk.noPlaces";
    public static final String KEY_FULL = "devtool.walk.full";
    public static final String KEY_PLAYER_REQUIRED = "devtool.walk.playerRequired";
    static final int DEFAULT_LIMIT_TICKS = 72000;
    static final int MIN_LIMIT_TICKS = 1200;
    static final int MAX_LIMIT_TICKS = 144000;
    private static final String ADD = "add";
    private static final String START = "start";
    private static final String STOP = "stop";
    private static final String PLAYER = "player";

    @Override
    public String getName() {
        return "walk";
    }

    @Override
    public String getDescription() {
        return "Let a person walk to up to " + Walks.MAX_PLACES + " places and answer at each with a key";
    }

    @Override
    public String getUsage() {
        return "walk add <label> <name>@<x>,<y>,<z>,<yaw>,<pitch> <text> | walk start <label> [player=<name>] "
                + "[keys=arrows|numpad] [limitTicks=<" + MIN_LIMIT_TICKS + "-" + MAX_LIMIT_TICKS
                + ">] [wait=done] | walk stop [player=<name>]";
    }

    @Override
    public boolean requiresPlayer() {
        // The player may be named, so the console and the server's inbox can ask someone to walk.
        return false;
    }

    static final class Request {
        String action;
        String label;
        /** Only for {@code add}. */
        WalkPlace place;
        String player;
        String keys = "";
        int limitTicks = DEFAULT_LIMIT_TICKS;
        boolean waitDone;
    }

    Request parse(String[] args) throws CommandException {
        Request request = new Request();
        request.action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        String[] rest = args.length == 0 ? args : Arrays.copyOfRange(args, 1, args.length);
        if (ADD.equals(request.action)) {
            // The text is the person's to read, so a word with "=" in it is no option.
            OptionWords none = new OptionWords(new String[0], getUsage());
            if (rest.length < 3) {
                throw none.wrong();
            }
            request.label = rest[0];
            String text = String.join(" ", Arrays.copyOfRange(rest, 2, rest.length)).trim();
            int at = rest[1].indexOf('@');
            if (at < 1 || text.isEmpty() || !WalkPlace.isText(text)) {
                throw none.wrong();
            }
            TourPlace place = TourSubCommand.place(request.label, 0, rest[1], none);
            request.place = new WalkPlace(rest[1].substring(0, at), text, place.getX(), place.getY(), place.getZ(),
                    place.getYaw(), place.getPitch());
        } else if (START.equals(request.action)) {
            OptionWords words = new OptionWords(rest, getUsage(), PLAYER, "keys", "limitTicks", "wait");
            request.label = words.plain(1).get(0);
            request.player = words.text(PLAYER);
            String keys = words.text("keys");
            String wait = words.text("wait");
            if (keys != null && !keys.equals("arrows") && !keys.equals("numpad")
                    || wait != null && !wait.equals("done")) {
                throw words.wrong();
            }
            request.keys = keys == null ? "" : keys;
            request.waitDone = wait != null;
            Integer limit = words.number("limitTicks", MIN_LIMIT_TICKS, MAX_LIMIT_TICKS);
            request.limitTicks = limit == null ? DEFAULT_LIMIT_TICKS : limit.intValue();
        } else {
            OptionWords words = new OptionWords(rest, getUsage(), PLAYER);
            if (!STOP.equals(request.action)) {
                throw words.wrong();
            }
            words.plain(0);
            request.player = words.text(PLAYER);
        }
        return request;
    }

    /** The refusal of a person whose client cannot show a tour; it names both versions when the client has a toolkit. */
    static CommandException noClient(String player, boolean toolkit, String helloVersion) {
        return new CommandException(ClientSubCommand.KEY_NO_CLIENT, toolkit
                ? ClientRequestGate.versionArguments(player, helloVersion, ToolkitChannel.VERSION_1_17_0, "a tour to answer")
                : new Object[] {player});
    }

    private static boolean isTooOld(String helloVersion) {
        return helloVersion == null || !ToolkitChannel.atLeast(helloVersion, ToolkitChannel.VERSION_1_17_0);
    }

    @Override
    public LineNeeds needs(String[] args) {
        Request[] read = new Request[1];
        LineNeeds needs = WordCheck.of(args, () -> read[0] = parse(args));
        Request request = read[0];
        return request == null || !START.equals(request.action) || request.player == null ? needs
                : needs.client(request.player, WalkSubCommand::isTooOld);
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        Request request = parse(args);
        if (request.place != null) {
            int places = Walks.prepare(request.label, request.place);
            if (places == 0) {
                throw refused(KEY_FULL, request.label);
            }
            Replies.send(sender, "[DevToolkit] The walk '" + request.label + "' has " + places
                    + (places == 1 ? " place." : " places."));
            return;
        }
        EntityPlayerMP player = TourSubCommand.player(server, sender, request.player, KEY_PLAYER_REQUIRED);
        if (STOP.equals(request.action)) {
            WalkRun stopped = Walks.end(player.getUniqueID(), WalkRun.STOPPED);
            Replies.send(sender, "[DevToolkit] " + player.getName() + (stopped == null ? " is on no walk."
                    : (stopped.isReturned() ? " is back from the walk '" : " could not be brought back from the walk '")
                            + stopped.getLabel() + "'."));
            return;
        }
        start(server, sender, request, player);
    }

    private static void start(MinecraftServer server, ICommandSender sender, Request request, EntityPlayerMP player)
            throws CommandException {
        List<WalkPlace> places = Walks.prepared(request.label);
        if (places.isEmpty()) {
            throw refused(KEY_NO_PLACES, request.label);
        }
        String busy = HoldSubCommand.onTour(player);
        if (busy == null) {
            busy = Holds.isHeld(player.getUniqueID()) ? Holds.KEY_ACTIVE : HoldSubCommand.refusal(HoldTicker.of(player));
        }
        if (busy != null) {
            throw refused(busy, player.getName());
        }
        String version = ClientCapabilities.helloVersion(player);
        boolean toolkit = ToolkitChannel.canReceive(player);
        if (!toolkit || isTooOld(version)) {
            ToolkitLog.error("The walk's player has no toolkit of 1.17.0 or later", player.getName());
            throw noClient(player.getName(), toolkit, version);
        }
        BundleExecution run = Bundles.scheduler().getCurrentExecution();
        if (request.waitDone && run == null) {
            // Only a bundle can pause for the walk's end; a typed command must not block the server.
            throw refused(ClientSubCommand.KEY_WAIT_OUTSIDE_BUNDLE, player.getName());
        }
        WalkRun walk = Walks.start(player.getUniqueID(), player.getName(), request.label,
                new WalkGround(server, player, request.keys), request.limitTicks);
        if (request.waitDone) {
            // Longer than the walk's own limit, so the walk ends by that and says how.
            run.await(new WalkWait(player.getUniqueID(), walk), request.limitTicks + 20);
        }
        Replies.send(sender, "[DevToolkit] " + player.getName() + " sees the walk '" + request.label + "' of "
                + places.size() + (places.size() == 1 ? " place" : " places") + " and starts it with a key.");
    }

    private static CommandException refused(String key, String about) {
        ToolkitLog.error("Walk refused (" + key + ")", about);
        return new CommandException(key, about);
    }
}
