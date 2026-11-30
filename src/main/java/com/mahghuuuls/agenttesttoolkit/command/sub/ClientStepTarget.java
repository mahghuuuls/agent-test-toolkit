package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ForwardedBy;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.PlayerNotFoundException;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.Arrays;
import java.util.Locale;

/**
 * Whose client a client step goes to, and who sent it there.
 *
 * <p>The one owner of that choice. Every part of a step that depends on a player (the server's
 * refusals, the token, the kept answer and the wait on it, the selectors of {@code face} and
 * {@code expect=}, the records) reads the player from here, so a step sent with
 * {@code client for <player>} never acts, waits or resolves as its sender by mistake.
 *
 * <p>Without {@code for}, the step is the sender's own, and the sender must be the player object
 * itself: the player typing it, the caller of a bundle, the inbox operator. A sender that only
 * wraps a player, as {@code /execute} does, is refused, so {@code /execute} never sends a step to
 * the client of the entity it runs as. With {@code for <player>}, any sender that may run
 * {@code devtool} may send the step, the console included, and the records name who did.
 */
final class ClientStepTarget {

    /** The word that names another player's client: {@code client for <player> <step>}. */
    static final String FOR = "for";
    /** Who forwarded a step sent from the console or anything else that is not a player or entity. */
    static final String SERVER = "server";

    /** The player whose client takes the step. */
    final EntityPlayerMP player;
    /** Who sent the step to that client: the sender's name, or {@code server}; empty for the sender's own step. */
    final String forwardedBy;
    /** The step's own words, after {@code for <player>} when it was given. */
    final String[] stepWords;

    private ClientStepTarget(EntityPlayerMP player, String forwardedBy, String[] stepWords) {
        this.player = player;
        this.forwardedBy = forwardedBy;
        this.stepWords = stepWords;
    }

    /**
     * The step's target from the words after {@code client}.
     *
     * @throws WrongUsageException for {@code for} without a player or without a step
     * @throws CommandException    with {@link ClientSubCommand#KEY_NO_PLAYER} for a player who is not online; for
     *                             the sender's own step, when the sender is not a player itself
     */
    static ClientStepTarget resolve(MinecraftServer server, ICommandSender sender, String[] args,
                                    ClientStepAccess access) throws CommandException {
        String name = forwardedName(args);
        if (name == null) {
            return new ClientStepTarget(ownPlayer(sender), "", args);
        }
        String[] words = stepWords(args);
        if (words == null) {
            throw new WrongUsageException("/devtool client for <player> <step>");
        }
        EntityPlayerMP target;
        try {
            target = access.findPlayer(server, sender, name);
        } catch (PlayerNotFoundException notOnline) {
            ToolkitLog.error("Client step target is not online", name);
            throw new CommandException(ClientSubCommand.KEY_NO_PLAYER, name);
        }
        return new ClientStepTarget(target, forwarderName(sender), words);
    }

    /** The player named after {@code for}, or null when the words do not start with {@code for}. */
    static String forwardedName(String[] args) {
        if (args == null || args.length < 1 || !FOR.equals(args[0].toLowerCase(Locale.ROOT))) {
            return null;
        }
        return args.length >= 2 ? args[1] : "";
    }

    /** The step's words after {@code for <player>}; null when no step follows. */
    static String[] stepWords(String[] args) {
        return args.length >= 3 ? Arrays.copyOfRange(args, 2, args.length) : null;
    }

    /**
     * How the records name who forwarded a step: {@code server} for the console, else the sender's
     * own name (a player, a command block, the entity {@code /execute} runs as), fitted to what a
     * client accepts, since a client drops a step whose name it would refuse and a waiting step
     * would then only time out.
     */
    static String forwarderName(ICommandSender sender) {
        if (sender == null || sender instanceof MinecraftServer) {
            return SERVER;
        }
        String name = ForwardedBy.fit(sender.getName());
        return name.isEmpty() ? SERVER : name;
    }

    /**
     * The sender itself, not the entity behind it: /execute wraps a sender with another entity,
     * and following that would act on someone else's client. Bundles and the inbox run as the
     * player object itself.
     */
    private static EntityPlayerMP ownPlayer(ICommandSender sender) throws CommandException {
        if (!(sender instanceof EntityPlayerMP)) {
            ToolkitLog.error("Client step needs a player sender", sender == null ? null : sender.getName());
            throw new CommandException("[DevToolkit] client acts on your own client: run it as a player, not through"
                    + " /execute, or name a player with client for <player> <step>.");
        }
        return (EntityPlayerMP) sender;
    }

    /** Whether the step goes to another client than the sender's own. */
    boolean isForwarded() {
        return !forwardedBy.isEmpty();
    }

    /** Adds {@code forwardedBy} to a record of a forwarded step; nothing for the sender's own. */
    void addTo(LogRecord record) {
        if (isForwarded()) {
            record.add("forwardedBy", forwardedBy);
        }
    }

    /** Whose client a reply names: {@code your} for the sender's own, else the player's name. */
    String whose() {
        return isForwarded() ? player.getName() + "'s" : "your";
    }
}
