package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.observe.SpawnFields;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.SPacketHeldItemChange;
import net.minecraft.server.MinecraftServer;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * {@code devtool heldslot <player> <0-8>}: makes one hotbar slot a player's held one, from the server.
 *
 * <p>The game's own packet tells the client, so this works behind any open screen and on a client
 * without the toolkit, where {@code client select} cannot act. It sets a state for a test; it does
 * not test how a player selects a slot, which {@code client select} does through the client's own code.
 */
public final class HeldSlotSubCommand implements SubCommand {

    @Override
    public String getName() {
        return "heldslot";
    }

    @Override
    public String getDescription() {
        return "Make a hotbar slot a player's held one, whatever screen is open";
    }

    @Override
    public String getUsage() {
        return "heldslot <player> <0-8>";
    }

    @Override
    public boolean requiresPlayer() {
        // The player is named, so the console and its bundles may run it.
        return false;
    }

    private int readSlot(String[] args) throws CommandException {
        if (args.length != 2) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        return parseSlot(args[1]);
    }

    /** The slot named, 0 to 8 as {@code client select} counts them; any other number fails. */
    static int parseSlot(String text) throws CommandException {
        return CommandBase.parseInt(text, 0, InventoryPlayer.getHotbarSize() - 1);
    }

    @Override
    public LineNeeds needs(String[] args) {
        return WordCheck.of(args, () -> readSlot(args));
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        int slot = readSlot(args);
        EntityPlayerMP player = CommandBase.getPlayer(server, sender, args[0]);
        int from = player.inventory.currentItem;
        player.inventory.currentItem = slot;
        player.connection.sendPacket(new SPacketHeldItemChange(slot));

        ItemStack held = player.inventory.getStackInSlot(slot);
        String item = held.isEmpty() || held.getItem().getRegistryName() == null ? SpawnFields.EMPTY
                : held.getItem().getRegistryName().toString();
        ToolkitLog.write(record(RecordContext.snapshot(player.world), player.getName(), from, slot, item));
        Replies.send(sender, "[DevToolkit] " + player.getName() + " holds slot " + slot + " (" + item + ").");
    }

    /** The {@code HELD_SLOT} record: who, the slot held before and now, and what is in it. */
    static LogRecord record(RecordContext.Snapshot context, String player, int from, int to, String item) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.HELD_SLOT), context);
        SessionStamp.apply(record);
        return record.add("player", player).add("from", from).add("to", to).add("item", item);
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args) {
        if (args.length == 1) {
            return CommandBase.getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
        }
        if (args.length == 2) {
            return CommandBase.getListOfStringsMatchingLastWord(args,
                    Arrays.asList("0", "1", "2", "3", "4", "5", "6", "7", "8"));
        }
        return Collections.emptyList();
    }
}
