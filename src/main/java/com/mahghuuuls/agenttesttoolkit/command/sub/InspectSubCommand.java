package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.Senders;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.inspect.Attributes;
import com.mahghuuuls.agenttesttoolkit.inspect.EntityTarget;
import com.mahghuuuls.agenttesttoolkit.inspect.Inspectors;
import com.mahghuuuls.agenttesttoolkit.inspect.Inventories;
import com.mahghuuuls.agenttesttoolkit.inspect.LoadedPositions;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Reports current generic state for a player, entity, or block.
 *
 * <p>Detail goes to the log and chat receives a short confirmation. The log is
 * the evidence channel an agent reads; flooding chat with dozens of fields would help nobody
 * and would push the useful part off screen.
 */
public final class InspectSubCommand implements SubCommand {

    /**
     * The inspection targets this build actually accepts.
     *
     * <p>Public because the capabilities command reports it. Read from here rather than
     * restated there, so the two cannot drift: a target added below appears in capabilities
     * without anyone remembering to update it.
     */
    public static final List<String> TARGETS =
            Collections.unmodifiableList(
                    Arrays.asList("player", "entity", "block", "chunk", "container", "inventory", "attributes"));

    @Override
    public String getName() {
        return "inspect";
    }

    @Override
    public String getDescription() {
        return "Report current state of a player, entity or block";
    }

    @Override
    public String getUsage() {
        return "inspect <player [selector]|entity <selector>|block <x> <y> <z>|chunk [<x> <z>]"
                + "|container <x> <y> <z>|inventory [selector]|attributes [selector|uuid] [attributeName]>";
    }

    @Override
    public boolean requiresPlayer() {
        // The subcommands vary: 'player' with no selector and 'block' with relative
        // coordinates need a player, but an explicit selector or absolute coordinates do not.
        // Enforced per target below rather than blanket-refusing the console.
        return false;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length == 0) {
            throw new WrongUsageException("/devtool " + getUsage());
        }

        String target = args[0].toLowerCase(Locale.ROOT);
        String[] rest = args.length <= 1 ? new String[0] : Arrays.copyOfRange(args, 1, args.length);

        if ("player".equals(target)) {
            inspectPlayer(server, sender, rest);
        } else if ("entity".equals(target)) {
            inspectEntity(server, sender, rest);
        } else if ("block".equals(target)) {
            inspectBlock(sender, rest);
        } else if ("chunk".equals(target)) {
            inspectChunk(sender, rest);
        } else if ("container".equals(target)) {
            inspectContainer(sender, rest);
        } else if ("inventory".equals(target)) {
            inspectInventory(server, sender, rest);
        } else if ("attributes".equals(target)) {
            inspectAttributes(server, sender, rest);
        } else {
            // Thrown rather than reported and returned. A command that returns normally counts
            // as a success, so from inside a bundle a typo here would be invisible.
            ToolkitLog.error("Unknown inspect target", target);
            throw new CommandException("Unknown inspect target: " + target
                    + ". Expected " + TARGETS + ".");
        }
    }

    private void inspectPlayer(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        EntityPlayer player;
        if (args.length == 0) {
            if (!Senders.isPlayer(sender)) {
                // Fail explicitly rather than obscurely. A console caller has no
                // implicit self to inspect.
                ToolkitLog.error("inspect player requires a selector when run without a player sender");
                throw new CommandException(
                        "inspect player requires a selector when run from the console.");
            }
            player = Senders.asPlayer(sender);
        } else {
            Entity entity = resolveOrReport(server, sender, args[0]);
            if (entity == null) {
                return;
            }
            if (!(entity instanceof EntityPlayer)) {
                ToolkitLog.error("Selector did not match a player", args[0]);
                throw new CommandException(
                        "Selector matched a non-player entity. Use /devtool inspect entity.");
            }
            player = (EntityPlayer) entity;
        }
        emit(Inspectors.player(player), sender, "Player inspection written to log.");
    }

    /**
     * Resolves the same way as {@code inspect player}: self when no selector, or the
     * named player.
     */
    private void inspectInventory(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        EntityPlayer player;
        if (args.length == 0) {
            if (!Senders.isPlayer(sender)) {
                ToolkitLog.error("inspect inventory requires a selector when run without a player sender");
                throw new CommandException(
                        "inspect inventory requires a selector when run from the console.");
            }
            player = Senders.asPlayer(sender);
        } else {
            Entity entity = resolveOrReport(server, sender, args[0]);
            if (entity == null) {
                return;
            }
            if (!(entity instanceof EntityPlayer)) {
                ToolkitLog.error("Selector did not match a player", args[0]);
                throw new CommandException(
                        "Selector matched a non-player entity; only players have inventories here.");
            }
            player = (EntityPlayer) entity;
        }

        // One record per occupied slot, so the confirmation is sent once rather than per line.
        List<LogRecord> records = Inventories.inventory(player, BaublesAccess.bridge());
        for (LogRecord record : records) {
            write(record, sender);
        }
        Replies.send(sender, "[DevToolkit] Inventory written to log ("
                + records.size() + " record" + (records.size() == 1 ? "" : "s") + ").");
    }

    /**
     * Every attribute and modifier of one living entity, the sender or the one named, or with a
     * second word only the attribute of that name and its modifiers. A lone word is the target, as
     * everywhere else here, so a name needs a target before it ({@code @s} for oneself).
     */
    private void inspectAttributes(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        if (args.length > 2) {
            // Refused rather than ignored: a third word is a mistake, and reading past it would
            // write records for something other than what was asked.
            throw new WrongUsageException("/devtool inspect attributes [selector|uuid] [attributeName]");
        }
        Entity entity;
        if (args.length == 0) {
            entity = sender.getCommandSenderEntity();
            if (entity == null) {
                ToolkitLog.error("inspect attributes requires a selector when run without an entity sender");
                throw new CommandException("inspect attributes requires a selector when run from the console.");
            }
        } else {
            entity = resolveOrReport(server, sender, args[0]);
            if (entity == null) {
                return;
            }
        }
        if (!(entity instanceof EntityLivingBase)) {
            ToolkitLog.error("Target has no attributes", String.valueOf(EntityList.getKey(entity)));
            throw new CommandException("[DevToolkit] That entity is not a living entity, so it has no attributes.");
        }
        ResourceLocation id = EntityList.getKey(entity);
        String target = entity instanceof EntityPlayer ? "minecraft:player" : id == null ? "unknown" : id.toString();
        List<Attributes.Attribute> attributes;
        if (args.length == 2) {
            // The game's own lookup by name, which ignores case; a namespaced name is a plain key.
            Attributes.Attribute named = Attributes.read((EntityLivingBase) entity, args[1]);
            if (named == null) {
                String who = entity instanceof EntityPlayer ? entity.getName() : target + " " + entity.getUniqueID();
                ToolkitLog.write(ToolkitLog.errorRecord("Unknown attribute", args[1])
                        .add("target", target)
                        .add("targetUuid", entity.getUniqueID().toString()));
                throw new CommandException("[DevToolkit] " + who + " has no attribute named " + args[1] + ".");
            }
            attributes = Collections.singletonList(named);
        } else {
            attributes = Attributes.read((EntityLivingBase) entity);
        }
        List<LogRecord> records = Attributes.records(target, entity.getUniqueID().toString(), attributes);
        for (LogRecord record : records) {
            write(record, sender);
        }
        Replies.send(sender, "[DevToolkit] Attributes written to log ("
                + records.size() + " record" + (records.size() == 1 ? "" : "s") + ").");
    }

    private void inspectEntity(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        if (args.length == 0) {
            throw new WrongUsageException("/devtool inspect entity <selector>");
        }
        Entity entity = resolveOrReport(server, sender, args[0]);
        if (entity == null) {
            return;
        }
        emit(Inspectors.entity(entity), sender, "Entity inspection written to log.");
    }

    private void inspectBlock(ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 3) {
            throw new WrongUsageException("/devtool inspect block <x> <y> <z>");
        }

        // A relative coordinate is resolved against the sender's position. A console sender
        // has no meaningful position: its default is the world origin, so `~ ~ ~` would not
        // fail, it would quietly report the block at 0,0,0 as though that were what was
        // asked for. That is the exact failure this issue's observability contract warns
        // about, a plausible record with a systematically wrong field, so relative
        // coordinates require a sender that genuinely has a position.
        if (isRelative(args) && sender.getCommandSenderEntity() == null) {
            ToolkitLog.error("Relative coordinates require an entity sender",
                    "x=" + args[0] + " y=" + args[1] + " z=" + args[2]);
            throw new CommandException(
                    "Relative coordinates need a player sender. Use absolute coordinates.");
        }

        BlockPos pos = CommandBase.parseBlockPos(sender, args, 0, false);
        emit(Inspectors.block(sender.getEntityWorld(), pos), sender, "Block inspection written to log.");
    }

    /**
     * Reports the flags of the chunk holding a block column: the caller's own, or the one at
     * {@code <x> <z>}, which may be {@code ~}-relative. Never loads it.
     */
    private void inspectChunk(ICommandSender sender, String[] args) throws CommandException {
        if (args.length != 0 && args.length != 2) {
            throw new WrongUsageException("/devtool inspect chunk [<x> <z>]");
        }
        boolean relative = args.length == 0 || args[0].startsWith("~") || args[1].startsWith("~");
        if (relative && sender.getCommandSenderEntity() == null) {
            // A console's position is the world origin, which would quietly report the wrong chunk.
            ToolkitLog.error("Relative coordinates require an entity sender", "inspect chunk");
            throw new CommandException("Relative coordinates need a player sender. Use absolute coordinates.");
        }
        if (!(sender.getEntityWorld() instanceof net.minecraft.world.WorldServer)) {
            throw new CommandException("inspect chunk runs on the server.");
        }
        double baseX = sender.getPositionVector().x;
        double baseZ = sender.getPositionVector().z;
        int x = args.length == 0 ? (int) Math.floor(baseX)
                : (int) Math.floor(CommandBase.parseCoordinate(baseX, args[0], false).getResult());
        int z = args.length == 0 ? (int) Math.floor(baseZ)
                : (int) Math.floor(CommandBase.parseCoordinate(baseZ, args[1], false).getResult());
        emit(Inspectors.chunk((net.minecraft.world.WorldServer) sender.getEntityWorld(), x, z), sender,
                "Chunk inspection written to log.");
    }

    /**
     * Reports a container's occupied slots.
     *
     * <p>Separate from {@code inspect block} rather than folded into it. That command answers
     * what a block is, and a reader who wants identity should not have to filter out fifty
     * slot records to get it. Keeping them apart is also what makes the documented distinction
     * between the two honest.
     */
    private void inspectContainer(ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 3) {
            throw new WrongUsageException("/devtool inspect container <x> <y> <z>");
        }

        // Same reasoning as inspectBlock: a console sender's default position is the world
        // origin, so relative coordinates would silently report the wrong block.
        if (isRelative(args) && sender.getCommandSenderEntity() == null) {
            ToolkitLog.error("Relative coordinates require an entity sender",
                    "x=" + args[0] + " y=" + args[1] + " z=" + args[2]);
            throw new CommandException(
                    "Relative coordinates need a player sender. Use absolute coordinates.");
        }

        BlockPos pos = CommandBase.parseBlockPos(sender, args, 0, false);
        net.minecraft.world.World world = sender.getEntityWorld();
        LoadedPositions.require(world, pos);
        net.minecraft.tileentity.TileEntity tile = world.getTileEntity(pos);

        if (tile == null) {
            ToolkitLog.error("No tile entity to inspect",
                    pos.getX() + "," + pos.getY() + "," + pos.getZ());
            throw new CommandException("No tile entity at " + pos.getX() + " " + pos.getY()
                    + " " + pos.getZ() + ". Use inspect block for a plain block.");
        }

        String blockId = describeBlock(world, pos);
        String pendingLoot = Inventories.pendingLootTable(tile);
        if (pendingLoot != null) {
            // Checked before any slot is read: the first slot access rolls the loot, which
            // would turn an observation into a change to the world.
            write(Inventories.unrolledLoot(blockId, pos, pendingLoot), sender);
            Replies.send(sender,
                    "[DevToolkit] Loot not rolled yet. Container left untouched; written to log.");
            return;
        }
        List<Inventories.Slot> slots = collectSlots(tile);

        if (slots == null) {
            // Distinguished from an empty container. "This block holds nothing" and "this
            // block is not a container" are different answers and must not share a record.
            ToolkitLog.error("Block is not a container", blockId + " at " + pos.getX() + ","
                    + pos.getY() + "," + pos.getZ());
            throw new CommandException(blockId + " exposes no inventory. Its tile entity is "
                    + tile.getClass().getName() + ". Try devtool nbt block for its raw NBT.");
        }

        // One record per occupied slot, matching how player inventory reports, so the
        // confirmation is sent once rather than per line.
        List<LogRecord> records = Inventories.container(blockId, pos, slots);
        for (LogRecord record : records) {
            write(record, sender);
        }
        Replies.send(sender, "[DevToolkit] Container written to log ("
                + records.size() + " record" + (records.size() == 1 ? "" : "s") + ").");
    }

    /**
     * @return occupied slots, or null when the block exposes no inventory at all
     */
    private static List<Inventories.Slot> collectSlots(net.minecraft.tileentity.TileEntity tile) {
        if (tile instanceof net.minecraft.inventory.IInventory) {
            return Inventories.collectFrom((net.minecraft.inventory.IInventory) tile);
        }
        // Many modded containers expose only Forge's item handler. Checked second because a
        // vanilla inventory is the common case and needs no capability lookup.
        if (tile.hasCapability(
                net.minecraftforge.items.CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null)) {
            return Inventories.collectFrom(tile.getCapability(
                    net.minecraftforge.items.CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null));
        }
        return null;
    }

    private static String describeBlock(net.minecraft.world.World world, BlockPos pos) {
        net.minecraft.util.ResourceLocation id = net.minecraft.block.Block.REGISTRY
                .getNameForObject(world.getBlockState(pos).getBlock());
        return id == null ? "unknown" : id.toString();
    }

    /**
     * True when any of the three coordinate arguments is relative.
     *
     * <p>Public so it can be tested directly. It is pure string handling with no Minecraft
     * dependency, which makes it one of the few genuinely unit-testable pieces of this
     * command, and it guards a defect that produced silently wrong records.
     */
    public static boolean isRelative(String[] args) {
        for (int i = 0; i < 3 && i < args.length; i++) {
            if (args[i] != null && args[i].startsWith("~")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves exactly one entity, reporting a cardinality failure rather than throwing it as
     * a usage error, so the explicit match count reaches both the log and chat.
     */
    private Entity resolveOrReport(MinecraftServer server, ICommandSender sender, String selector)
            throws CommandException {
        try {
            return EntityTarget.requireExactlyOne(server, sender, selector);
        } catch (EntityTarget.CardinalityException e) {
            // A selector that matched nothing has already been recorded by the resolver, with
            // the diagnostics that explain it. Every other case is recorded here.
            if (EntityTarget.alreadyRecorded(e, selector)) {
                throw e;
            }
            // Logged with the match count, then rethrown rather than
            // swallowed into a null return. This is the likeliest failure of all in a setup
            // bundle, since a selector matching nothing is the commonest mistake, and
            // returning normally made the bundle report success for an inspection that never
            // happened.
            ToolkitLog.error(e.getMessage(), "selector=" + selector);
            throw e;
        }
    }

    private void emit(LogRecord record, ICommandSender sender, String chatConfirmation) {
        // Context fields trail the identity fields on inspection records, where they lead on
        // MARK and session records. Field order has to be consistent per event type, which
        // holds either way, and building the identity first keeps the inspector free of
        // command-layer types. Noted so the difference reads as deliberate rather than sloppy.
        write(record, sender);
        Replies.send(sender, "[DevToolkit] " + chatConfirmation);
    }

    /** Stamps and writes one record without sending chat, for multi-record inspections. */
    private void write(LogRecord record, ICommandSender sender) {
        RecordContext.stamp(record, sender);
        SessionStamp.apply(record);
        ToolkitLog.write(record);
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args) {
        if (args.length <= 1) {
            return CommandBase.getListOfStringsMatchingLastWord(args, TARGETS);
        }
        return Collections.emptyList();
    }
}
