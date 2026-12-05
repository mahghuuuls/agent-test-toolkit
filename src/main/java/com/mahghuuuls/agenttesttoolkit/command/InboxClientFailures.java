package com.mahghuuuls.agenttesttoolkit.command;

import com.mahghuuuls.agenttesttoolkit.bundle.QuietScope;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionReport;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The late failure of a client step a single inbox request sent.
 *
 * <p>Such a request is answered at once and quietly, while its client reports later; a refusal
 * or failure reported then would otherwise reach no chat at all. So the step is marked as it is
 * sent, and when its final report says refused or failed, the request's one failure line is
 * said. A {@code done} report says nothing, and a step a bundle sent is never marked: the bundle's
 * own rules show its failures. A mark goes at the step's final report and at the player's leave,
 * and at most {@link #MAX_MARKS} are kept per player, for answers that never come.
 */
public final class InboxClientFailures implements ClientCapabilities.ReportListener {

    static final int MAX_MARKS = 16;

    /** One marked step: who asked for it, and how its failure line names it. */
    private static final class Mark {
        /** The player whose request sent the step; null when the server inbox sent it, as the server. */
        final UUID requester;
        /** The step as the request wrote it: {@code client use}, or {@code client for Bob use}. */
        final String name;

        Mark(UUID requester, String name) {
            this.requester = requester;
            this.name = name;
        }
    }

    /** Who a late failure line is said to. */
    enum Recipient {
        /** The player whose client reported: they asked for a step on their own client. */
        REPORTER,
        /** Another player, who sent the step to the reporting player's client with {@code client for}. */
        REQUESTER,
        /**
         * The server, into its log: the server inbox sent the step, and no player asked. Never
         * the reporting player, whose chat the line has nothing to do with.
         */
        SERVER
    }

    /** A failure line, and who it is said to. */
    static final class Line {
        /** The player whose request sent the step; null when the server inbox sent it. */
        final UUID requester;
        final String text;

        Line(UUID requester, String text) {
            this.requester = requester;
            this.text = text;
        }
    }

    /** Each client's marked steps, by the key their answers carry ({@link ClientCapabilities#answerKey}). */
    private static final Map<UUID, LinkedHashMap<String, Mark>> MARKED =
            new ConcurrentHashMap<UUID, LinkedHashMap<String, Mark>>();

    /**
     * Marks a step just sent, when a single inbox request is being worked on rather than a bundle.
     *
     * @param player     the player whose client takes the step and answers it
     * @param token      the token the step's reports carry: empty for the lifecycle steps
     * @param requester  the player whose request sent it, who is told of a late failure; null when
     *                   no player sent it (the server inbox, running as the server), so the line
     *                   goes to the server's log
     * @param forwardedTo the target's name when the step went to another player's client with
     *                    {@code client for}; null for the requester's own client
     */
    public static void markIfRequest(UUID player, String step, long requestTick, String token, UUID requester,
                                     String forwardedTo) {
        if (player == null || !QuietScope.isRequest()) {
            return;
        }
        LinkedHashMap<String, Mark> marks = MARKED.get(player);
        if (marks == null) {
            marks = new LinkedHashMap<String, Mark>();
            MARKED.put(player, marks);
        }
        String name = "client " + (forwardedTo == null ? "" : "for " + forwardedTo + " ") + step;
        synchronized (marks) {
            marks.put(ClientCapabilities.answerKey(step, requestTick, token), new Mark(requester, name));
            while (marks.size() > MAX_MARKS) {
                marks.remove(marks.keySet().iterator().next());
            }
        }
    }

    /**
     * For an accepted report: the failure line to say and who to say it to, or null. Any final
     * report forgets its step's mark; {@code started} and {@code left} are not final and keep it.
     */
    static Line lineFor(UUID player, ClientActionReport report) {
        String result = report.getResult();
        if ("started".equals(result) || "left".equals(result)) {
            return null;
        }
        LinkedHashMap<String, Mark> marks = MARKED.get(player);
        if (marks == null) {
            return null;
        }
        Mark mark;
        synchronized (marks) {
            mark = marks.remove(ClientCapabilities.answerKey(report.getStep(), report.getRequestTick(),
                    report.getToken()));
        }
        if (mark == null || !("refused".equals(result) || "failed".equals(result))) {
            return null;
        }
        return new Line(mark.requester, InboxDispatch.failureLine(mark.name,
                report.getReason().isEmpty() ? result : report.getReason()));
    }

    /**
     * Says the failure of a step the server never sent, as a held turn whose teleport stayed
     * pending, to whoever asked for it: a single inbox request's failure line, or for a typed
     * command a line naming the command. A server inbox request, which no player sent, has its
     * line in the server's log. Nothing for a typed command no player sent, or when the player
     * who asked has left.
     *
     * @param request whether a single inbox request sent the step, rather than a typed command
     * @param name    the step as it was written, such as {@code client look}
     */
    public static void sayNotSent(MinecraftServer server, UUID requester, boolean request, String name,
                                  String reason) {
        if (server == null) {
            return;
        }
        if (requester == null) {
            if (request) {
                FailureLine.announce(server, InboxDispatch.failureLine(name, reason));
            }
            return;
        }
        if (server.getPlayerList() == null) {
            return;
        }
        EntityPlayerMP to = server.getPlayerList().getPlayerByUUID(requester);
        if (to != null) {
            FailureLine.announce(to, request ? InboxDispatch.failureLine(name, reason)
                    : Replies.failureLine("Command '" + name + "'", reason));
        }
    }

    /** Who this line goes to, for a report from this player's client. */
    static Recipient recipient(Line line, UUID reporter) {
        if (line.requester == null) {
            return Recipient.SERVER;
        }
        return line.requester.equals(reporter) ? Recipient.REPORTER : Recipient.REQUESTER;
    }

    /** Forgets a player's marks. */
    static void forget(UUID player) {
        if (player != null) {
            MARKED.remove(player);
        }
    }

    /** For tests. */
    static void resetForTesting() {
        MARKED.clear();
    }

    @Override
    public void onReport(EntityPlayerMP player, ClientActionReport report) {
        Line line = lineFor(player.getUniqueID(), report);
        if (line == null) {
            return;
        }
        // Said to whoever asked: for a step sent to another player's client, that is not the
        // player who answered. A requester who has left is told nothing.
        Recipient recipient = recipient(line, player.getUniqueID());
        MinecraftServer server = player.getServer();
        if (recipient == Recipient.SERVER) {
            if (server != null) {
                FailureLine.announce(server, line.text);
            }
            return;
        }
        EntityPlayerMP to = player;
        if (recipient == Recipient.REQUESTER) {
            to = server == null || server.getPlayerList() == null ? null
                    : server.getPlayerList().getPlayerByUUID(line.requester);
        }
        if (to != null) {
            FailureLine.announce(to, line.text);
        }
    }

    /** A step asked before the leave is not answered by the client that comes back. */
    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.player != null && event.player.world != null && !event.player.world.isRemote) {
            forget(event.player.getUniqueID());
        }
    }
}
