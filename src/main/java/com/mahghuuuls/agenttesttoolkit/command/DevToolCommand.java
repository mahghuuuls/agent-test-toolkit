package com.mahghuuuls.agenttesttoolkit.command;

import com.mahghuuuls.agenttesttoolkit.command.sub.ArenaSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.AssertSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.AwaitSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.BaublesSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.BlocksSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.BundleSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.CapabilitiesSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.CheckpointSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.ClientSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.DimensionSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.EntitiesSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.EnvironmentSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.FindSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.FixtureSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.ModsSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.NbtSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.HelpSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.HoldSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.HeldSlotSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.HurtSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.InspectSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.ItemSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.LandSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.PhaseSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.LogSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.MarkSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.InboxSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.ReloadSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.RideSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.SaveSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.ScreenshotSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.ScreenshotsSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.TourSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.WalkSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.RunSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.ScenarioSubCommand;
import com.mahghuuuls.agenttesttoolkit.command.sub.SessionSubCommand;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The toolkit's single root command.
 *
 * <p>One root command plus one unique alias. The alias is insurance: in a pack of several
 * hundred mods a generic name like {@code devtool} could plausibly be claimed by another mod,
 * and a tester who cannot reach the root command has no way to diagnose why.
 *
 * <p>The alias does survive that collision, which was checked rather than assumed.
 * {@code CommandHandler#registerCommand} puts a command's primary name into the map
 * unconditionally, so a mod registering its own {@code devtool} after this one replaces the
 * root. Aliases are guarded: an alias is only stored when the existing entry is absent or is
 * not itself some command's primary name. So {@code /att} keeps reaching this command, and
 * conversely this mod's alias can never displace another mod's real command.
 *
 * <p>Every subcommand requires operator permission and there is exactly one tier.
 * Permission level 2 is used, matching vanilla gameplay commands such as {@code /gamemode}
 * and {@code /summon}, which is the level a tester already holds.
 */
public final class DevToolCommand extends CommandBase {

    public static final String NAME = "devtool";
    public static final String ALIAS = "att";

    /** The level every subcommand requires, matching vanilla operator gameplay commands.
     * Stated on every bundle start record. */
    public static final int PERMISSION_LEVEL = 2;

    private final Map<String, SubCommand> subCommands = new LinkedHashMap<String, SubCommand>();

    /** Asks the commands registered here what a line needs, for the check of a bundle. */
    final CommandLineReader lineReader = new CommandLineReader(subCommands);

    /** The registered subcommand names, in registration order. For tests and suggestions. */
    java.util.Set<String> subCommandNames() {
        return java.util.Collections.unmodifiableSet(subCommands.keySet());
    }

    public DevToolCommand() {
        register(new MarkSubCommand());
        register(new SessionSubCommand());
        register(new InspectSubCommand());
        register(new FindSubCommand());
        register(new LogSubCommand());
        register(new BundleSubCommand(lineReader));
        register(new RunSubCommand());
        register(new AwaitSubCommand());
        register(new CheckpointSubCommand());
        register(new AssertSubCommand());
        register(new FixtureSubCommand());
        register(new ScenarioSubCommand());
        register(new ReloadSubCommand());
        register(new SaveSubCommand());
        register(new ScreenshotSubCommand());
        register(new ScreenshotsSubCommand());
        register(new TourSubCommand());
        register(new WalkSubCommand());
        register(new ClientSubCommand());
        register(new BaublesSubCommand());
        register(new InboxSubCommand());
        register(new NbtSubCommand());
        register(new ArenaSubCommand());
        register(new EntitiesSubCommand());
        register(new EnvironmentSubCommand());
        register(new ModsSubCommand());
        register(new HoldSubCommand());
        register(new DimensionSubCommand());
        register(new RideSubCommand());
        register(new HurtSubCommand());
        register(new HeldSlotSubCommand());
        register(new LandSubCommand());
        register(new BlocksSubCommand());
        register(new PhaseSubCommand());
        register(new ItemSubCommand());
        // Reads the registry it is being added to, so it reports what the build actually has.
        register(new CapabilitiesSubCommand(subCommands.values()));
        // Help receives the live map view rather than a copy, so it lists every registered
        // subcommand including itself, and stays correct as later issues add more.
        register(new HelpSubCommand(subCommands.values()));
    }

    /** The answer to a word that is no subcommand, with the closest one there is. */
    static String unknownText(String name, java.util.Set<String> known) {
        String suggestion = CommandSuggestions.closest(name, known);
        return "[DevToolkit] Unknown subcommand: " + name + ". "
                + (suggestion == null ? "" : "Did you mean " + suggestion + "? ") + "Try /devtool help";
    }

    private void register(SubCommand sub) {
        subCommands.put(sub.getName(), sub);
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public List<String> getAliases() {
        return Collections.singletonList(ALIAS);
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/devtool <subcommand>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return PERMISSION_LEVEL;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        // The bare command behaves as help rather than as an error. An agent or a
        // human who types the root name should be shown the way forward, not a usage failure.
        String name = (args.length == 0) ? "help" : args[0].toLowerCase(java.util.Locale.ROOT);

        SubCommand sub = subCommands.get(name);
        if (sub == null) {
            // Thrown, not returned. Returning here would let the command manager count the
            // command as a success, so a bundle containing a typo would report executed with
            // no failures and run on past it, defeating stopOnFailure entirely.
            ToolkitLog.error("Unknown subcommand", name);
            throw new CommandException(unknownText(name, subCommands.keySet()));
        }

        // Thrown for the same reason: a subcommand that cannot run must not report success.
        if (sub.requiresPlayer() && !Senders.isPlayer(sender)) {
            ToolkitLog.error("Subcommand requires a player sender", sub.getName());
            throw new CommandException(
                    "[DevToolkit] /devtool " + sub.getName() + " requires a player sender.");
        }

        String[] subArgs = (args.length <= 1)
                ? new String[0]
                : Arrays.copyOfRange(args, 1, args.length);

        sub.execute(server, sender, subArgs);
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender,
                                          String[] args, @Nullable BlockPos targetPos) {
        if (args.length <= 1) {
            return getListOfStringsMatchingLastWord(args, subCommands.keySet());
        }
        SubCommand sub = subCommands.get(args[0].toLowerCase(java.util.Locale.ROOT));
        if (sub == null) {
            return Collections.emptyList();
        }
        return sub.getTabCompletions(server, sender, Arrays.copyOfRange(args, 1, args.length));
    }
}
