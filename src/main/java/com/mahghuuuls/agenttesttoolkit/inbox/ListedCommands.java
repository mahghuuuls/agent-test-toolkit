package com.mahghuuuls.agenttesttoolkit.inbox;

import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.command.ICommand;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.FMLCommonHandler;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Asks the server which commands it has now, for the rule of {@link AllowedCommands}, and says
 * which entries of the list never run anything. Asked anew each time, since a mod may register a
 * command, or take one over, until the server runs.
 */
public final class ListedCommands {

    private ListedCommands() {
    }

    private static AllowedCommands list() {
        return AllowedCommands.of(ToolkitConfigLoader.get().getInboxAllowedCommands());
    }

    /**
     * The request itself, or, when its first word is none of the inbox's own and is on the list,
     * what became of it: accepted as that command, or refused with the reason.
     */
    static InboxRequest apply(MinecraftServer server, InboxRequest request) {
        if (!InboxRequest.REASON_VERB_NOT_ALLOWED.equals(request.getRefusal())
                || InboxRequest.isOwnWord(request.getVerb()) || server == null) {
            return request;
        }
        AllowedCommands list = list();
        return list.isEmpty() ? request : request.listed(list.judge(request.getVerb(), registered(server)));
    }

    /** The commands of the list a request can run now; empty while there is no server. */
    static List<String> usable() {
        AllowedCommands list = list();
        if (list.isEmpty()) {
            return Collections.emptyList();
        }
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        return server == null ? Collections.<String>emptyList() : list.usable(registered(server));
    }

    /**
     * The list was read: one record names its entries that never run anything, and the status
     * files of the open inboxes list the others. Called when every mod has registered its commands.
     */
    public static void listRead(MinecraftServer server) {
        AllowedCommands list = list();
        List<String> useless = list.isEmpty() ? Collections.<String>emptyList() : list.useless(registered(server));
        if (!useless.isEmpty()) {
            ToolkitLog.error("Entries of inbox.allowedCommands that never run", String.join(", ", useless));
        }
        for (Inbox inbox : new Inbox[] {Inbox.COMMAND, Inbox.SERVER}) {
            InboxStatus.write(inbox.directory(), inbox.current(), server.getFolderName());
        }
    }

    private static Map<String, String> registered(MinecraftServer server) {
        Map<String, String> registered = new HashMap<String, String>();
        for (Map.Entry<String, ICommand> command : server.getCommandManager().getCommands().entrySet()) {
            registered.put(command.getKey(), command.getValue().getClass().getName());
        }
        return registered;
    }
}
