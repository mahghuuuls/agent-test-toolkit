package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.Senders;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.inspect.Assertions;
import com.mahghuuuls.agenttesttoolkit.inspect.ItemSnapshots;
import com.mahghuuuls.agenttesttoolkit.inspect.NbtDiff;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;

import java.util.Arrays;

/**
 * {@code devtool item snapshot|compare <name> [player]}: whether the items in both hands are still
 * what they were, in all that the game and the mods save of them.
 */
public final class ItemSubCommand implements SubCommand {

    public static final String KEY_UNKNOWN = "devtool.item.unknown";
    public static final String KEY_TOO_MANY = "devtool.item.tooMany";

    static final String SAME = "same";
    static final String CHANGED = "changed";
    static final String UNREADABLE = "unreadable";

    private static final String[] HANDS = {"mainHand", "offHand"};
    /** Enough to see the change; the whole value is one {@code nbt held path=} away. */
    private static final int VALUE_LENGTH = 200;

    @Override
    public String getName() {
        return "item";
    }

    @Override
    public String getDescription() {
        return "Remember the whole items in both hands, and say later whether they changed";
    }

    @Override
    public String getUsage() {
        return "item snapshot <name> [player] | item compare <name> [player] [expect=same|changed]";
    }

    @Override
    public boolean requiresPlayer() {
        return false;
    }

    private static final class Request {
        boolean compare;
        String name;
        /** Null for the player who runs the step. */
        String player;
        /** {@link #SAME}, {@link #CHANGED} or null. */
        String expect;
    }

    private Request parse(String[] args) throws CommandException {
        Request request = new Request();
        request.compare = args.length > 0 && "compare".equals(args[0]);
        if (!request.compare && (args.length == 0 || !"snapshot".equals(args[0]))) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        OptionWords words = request.compare ? new OptionWords(rest, getUsage(), "expect") : new OptionWords(rest, getUsage());
        request.expect = words.text("expect");
        if (words.plainCount() < 1 || words.plainCount() > 2
                || request.expect != null && !SAME.equals(request.expect) && !CHANGED.equals(request.expect)) {
            throw words.wrong();
        }
        request.name = OptionWords.name(words.plain(words.plainCount()).get(0));
        request.player = words.plainCount() == 2 ? words.plain(2).get(1) : null;
        return request;
    }

    @Override
    public LineNeeds needs(String[] args) {
        return WordCheck.of(args, () -> parse(args));
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        Request request = parse(args);
        EntityPlayer player = request.player == null ? Senders.asPlayer(sender)
                : CommandBase.getPlayer(server, sender, request.player);
        if (player == null) {
            throw new CommandException("[DevToolkit] Name a player: the console has no hands.");
        }
        ItemSnapshots.Form[] now = {ItemSnapshots.read(player.getHeldItemMainhand()),
                ItemSnapshots.read(player.getHeldItemOffhand())};
        if (request.compare) {
            ItemSnapshots.Form[] before = ItemSnapshots.get(player.getUniqueID(), request.name);
            if (before == null) {
                throw new CommandException(KEY_UNKNOWN, request.name);
            }
            compare(sender, player, request, before, now);
            return;
        }
        if (!ItemSnapshots.remember(player.getUniqueID(), request.name, now[0], now[1])) {
            throw new CommandException(KEY_TOO_MANY, request.name);
        }
        LogRecord record = record(EventType.ITEM_SNAPSHOT, sender, player, request.name);
        for (int hand = 0; hand < HANDS.length; hand++) {
            record.add(HANDS[hand], now[hand].getItem()).add(HANDS[hand] + "Error", now[hand].getError());
        }
        ToolkitLog.write(record);
        Replies.send(sender, "[DevToolkit] Items in the hands of " + player.getName() + " remembered as '" + request.name + "'.");
    }

    private static void compare(ICommandSender sender, EntityPlayer player, Request request,
                                ItemSnapshots.Form[] before, ItemSnapshots.Form[] now) throws CommandException {
        String[] outcomes = new String[HANDS.length];
        for (int hand = 0; hand < HANDS.length; hand++) {
            LogRecord record = record(EventType.ITEM_COMPARE, sender, player, request.name)
                    .add("hand", HANDS[hand]).add("item", now[hand].getItem())
                    // Said first of all for a swapped item, whose first differing path can be its count.
                    .add("itemBefore", before[hand].getItem().equals(now[hand].getItem()) ? null : before[hand].getItem());
            outcomes[hand] = write(record, before[hand], now[hand], request.expect);
        }
        String summary = HANDS[0] + "=" + outcomes[0] + " " + HANDS[1] + "=" + outcomes[1];
        if (request.expect != null && !meets(request.expect, outcomes)) {
            throw new CommandException(Assertions.KEY_FAILED,
                    "item compare " + request.name + ": " + summary + " expected=" + request.expect);
        }
        Replies.send(sender, "[DevToolkit] item compare " + request.name + ": " + summary);
    }

    static String write(LogRecord record, ItemSnapshots.Form before, ItemSnapshots.Form now, String expect) {
        String outcome;
        if (before.getError() != null || now.getError() != null) {
            outcome = UNREADABLE;
            record.add("outcome", outcome)
                    .add("unreadable", before.getError() != null ? "snapshot" : "now")
                    .add("detail", before.getError() != null ? before.getError() : now.getError());
        } else {
            NbtDiff diff = NbtDiff.of(before.getSaved(), now.getSaved(), VALUE_LENGTH);
            outcome = diff.getCount() == 0 ? SAME : CHANGED;
            record.add("outcome", outcome).add("differences", diff.getCount());
            if (diff.getCount() > 0) {
                record.add("path", diff.getPath()).add("before", diff.getBefore()).add("after", diff.getAfter());
            }
        }
        ToolkitLog.write(record.add("expected", expect));
        return outcome;
    }

    /** An item that could not be read is no proof of either. */
    static boolean meets(String expect, String[] outcomes) {
        boolean changed = false;
        for (String outcome : outcomes) {
            if (UNREADABLE.equals(outcome) || SAME.equals(expect) && !SAME.equals(outcome)) {
                return false;
            }
            changed |= CHANGED.equals(outcome);
        }
        return SAME.equals(expect) || changed;
    }

    private static LogRecord record(EventType type, ICommandSender sender, EntityPlayer player, String name) {
        return SessionStamp.apply(RecordContext.stamp(LogRecord.of(type), sender))
                .add("name", name).add("player", player.getName());
    }
}
