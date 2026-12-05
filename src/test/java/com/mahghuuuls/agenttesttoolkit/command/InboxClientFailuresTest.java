package com.mahghuuuls.agenttesttoolkit.command;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import com.mahghuuuls.agenttesttoolkit.bundle.QuietScope;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionReport;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.ITextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Which client reports give a single inbox request's late failure line: the final refused or
 * failed answer of a step marked while that request was worked on, once; nothing for a done
 * answer, a step a bundle sent, or a step asked before the player left.
 */
class InboxClientFailuresTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000042");

    /** A reporting player whose chat is kept, on a server whose log is kept. Built without its constructor. */
    static final class ListeningPlayer extends EntityPlayerMP {
        MinecraftServer testServer;
        List<String> said;

        ListeningPlayer() {
            super(null, null, null, null);
        }

        @Override
        public MinecraftServer getServer() {
            return testServer;
        }

        @Override
        public void sendMessage(ITextComponent component) {
            said.add(component.getUnformattedText());
        }
    }

    private static ServerInboxDispatchTest.ListeningServer listeningServer() {
        ServerInboxDispatchTest.ListeningServer server = GameObjects.allocate(ServerInboxDispatchTest.ListeningServer.class);
        server.said = new ArrayList<String>();
        return server;
    }

    private static ListeningPlayer listeningPlayer(MinecraftServer server) {
        ListeningPlayer player = GameObjects.allocate(ListeningPlayer.class);
        GameObjects.set(Entity.class, "entityUniqueID", player, PLAYER);
        player.testServer = server;
        player.said = new ArrayList<String>();
        return player;
    }

    private static void markRequest(String step, long tick, String token, UUID requester) {
        QuietScope.enter(QuietScope.REQUEST);
        try {
            InboxClientFailures.markIfRequest(PLAYER, step, tick, token, requester, null);
        } finally {
            QuietScope.exit();
        }
    }

    /** A quiet bundle run, as the scope sees one. */
    private static final QuietScope.Run BUNDLE_RUN = new QuietScope.Run() {
        @Override
        public boolean isQuiet() {
            return true;
        }

        @Override
        public void noteSuppressed(int lines) {
        }
    };

    @BeforeEach
    @AfterEach
    void reset() {
        InboxClientFailures.resetForTesting();
        while (QuietScope.depth() > 0) {
            QuietScope.exit();
        }
    }

    private static void markWithin(QuietScope.Run scope, String step, long tick, String token) {
        QuietScope.enter(scope);
        try {
            InboxClientFailures.markIfRequest(PLAYER, step, tick, token, PLAYER, null);
        } finally {
            QuietScope.exit();
        }
    }

    /** The line's text for a report from {@link #PLAYER}, or null when there is no line. */
    private static String text(UUID player, ClientActionReport report) {
        InboxClientFailures.Line line = InboxClientFailures.lineFor(player, report);
        return line == null ? null : line.text;
    }

    private static ClientActionReport report(String step, String result, String reason, String token, long tick) {
        return new ClientActionReport(step, result, reason, "", "", token, tick);
    }

    @Test
    @DisplayName("a close a request sent, failed on the client, gives the request's line once")
    void failedCloseFromRequest() {
        markWithin(QuietScope.REQUEST, "close", 10L, "");
        assertEquals("[DevToolkit] Inbox request 'client close' failed: noScreen",
                text(PLAYER, report("close", "failed", "noScreen", "", 10L)));
        assertNull(text(PLAYER, report("close", "failed", "noScreen", "", 10L)),
                "the final answer forgets the mark, so no second line");
    }

    @Test
    @DisplayName("a refused token step gives the line after a started answer, which is not final")
    void refusedTokenStep() {
        markWithin(QuietScope.REQUEST, "hold", 20L, "t1");
        assertNull(text(PLAYER, report("hold", "started", "", "t1", 20L)));
        assertEquals("[DevToolkit] Inbox request 'client hold' failed: refused",
                text(PLAYER, report("hold", "refused", "", "t1", 20L)),
                "with no reason, the result stands in");
    }

    @Test
    @DisplayName("a done answer gives no line, and forgets the mark")
    void doneIsSilent() {
        markWithin(QuietScope.REQUEST, "close", 30L, "");
        assertNull(text(PLAYER, report("close", "done", "", "", 30L)));
        assertNull(text(PLAYER, report("close", "failed", "noScreen", "", 30L)));
    }

    @Test
    @DisplayName("a step sent inside a bundle run, or outside any scope, is not marked")
    void bundleStepsAreNotMarked() {
        markWithin(BUNDLE_RUN, "use", 40L, "t2");
        assertNull(text(PLAYER, report("use", "failed", "noTarget", "t2", 40L)));
        InboxClientFailures.markIfRequest(PLAYER, "close", 41L, "", PLAYER, null);
        assertNull(text(PLAYER, report("close", "failed", "noScreen", "", 41L)));
    }

    @Test
    @DisplayName("a report for another request tick does not match an otherwise matching mark")
    void tickMustMatch() {
        markWithin(QuietScope.REQUEST, "use", 60L, "t3");
        assertNull(text(PLAYER, report("use", "failed", "noTarget", "t3", 61L)),
                "same step, token and result, one tick later");
        assertNull(text(PLAYER, report("use", "failed", "noTarget", "t4", 60L)),
                "same step, tick and result, another token");
        assertEquals("[DevToolkit] Inbox request 'client use' failed: noTarget",
                text(PLAYER, report("use", "failed", "noTarget", "t3", 60L)),
                "the mark itself was kept and matches its own report");
    }

    @Test
    @DisplayName("a leave forgets the marks of steps asked before it")
    void logoutForgets() {
        markWithin(QuietScope.REQUEST, "close", 50L, "");
        InboxClientFailures.forget(PLAYER);
        assertNull(text(PLAYER, report("close", "failed", "noScreen", "", 50L)));
    }

    @Test
    @DisplayName("a forwarded step's late failure is said to the requester, naming client for <player>")
    void forwardedStepToRequester() {
        UUID requester = UUID.fromString("00000000-0000-0000-0000-000000000043");
        QuietScope.enter(QuietScope.REQUEST);
        try {
            InboxClientFailures.markIfRequest(PLAYER, "use", 70L, "t5", requester, "Bob");
        } finally {
            QuietScope.exit();
        }
        InboxClientFailures.Line line = InboxClientFailures.lineFor(PLAYER, report("use", "refused", "notAllowed", "t5", 70L));
        assertEquals(requester, line.requester, "the inbox operator who asked, not the client that answered");
        assertEquals("[DevToolkit] Inbox request 'client for Bob use' failed: notAllowed", line.text);
    }

    @Test
    @DisplayName("a step the server inbox sent, with no player asking, has its late failure said to the server, never to the reporting player")
    void serverInboxStepToServer() {
        UUID requester = UUID.fromString("00000000-0000-0000-0000-000000000043");
        QuietScope.enter(QuietScope.REQUEST);
        try {
            // The server inbox runs as the server, so the step has no requesting player.
            InboxClientFailures.markIfRequest(PLAYER, "use", 90L, "t6", null, "Bob");
            InboxClientFailures.markIfRequest(PLAYER, "close", 91L, "", PLAYER, null);
            InboxClientFailures.markIfRequest(PLAYER, "select", 92L, "t7", requester, "Bob");
        } finally {
            QuietScope.exit();
        }
        InboxClientFailures.Line server = InboxClientFailures.lineFor(PLAYER, report("use", "failed", "noTarget", "t6", 90L));
        assertEquals("[DevToolkit] Inbox request 'client for Bob use' failed: noTarget", server.text);
        assertEquals(InboxClientFailures.Recipient.SERVER, InboxClientFailures.recipient(server, PLAYER),
                "the line goes to the server's log, not to Bob, whose client reported");
        assertEquals(InboxClientFailures.Recipient.REPORTER, InboxClientFailures.recipient(
                InboxClientFailures.lineFor(PLAYER, report("close", "failed", "noScreen", "", 91L)), PLAYER),
                "the operator's own step goes to the operator");
        assertEquals(InboxClientFailures.Recipient.REQUESTER, InboxClientFailures.recipient(
                InboxClientFailures.lineFor(PLAYER, report("select", "refused", "notAllowed", "t7", 92L)), PLAYER),
                "a command inbox's forwarded step goes to the operator who asked");
    }

    @Test
    @DisplayName("a reconnect marked by its token still matches its tokenless answers by step and tick")
    void lifecycleKeyedByStepAndTick() {
        markWithin(QuietScope.REQUEST, "reconnect", 80L, "abcd");
        assertNull(text(PLAYER, report("reconnect", "left", "", "", 80L)), "not final");
        assertEquals("[DevToolkit] Inbox request 'client reconnect' failed: realms",
                text(PLAYER, report("reconnect", "refused", "realms", "", 80L)));
    }

    @Test
    @DisplayName("a server inbox step's late failure, through the report listener, is said to the server and not to the reporting player")
    void serverInboxFailureReachesServer() {
        ServerInboxDispatchTest.ListeningServer server = listeningServer();
        ListeningPlayer player = listeningPlayer(server);
        markRequest("use", 100L, "t8", null);
        new InboxClientFailures().onReport(player, report("use", "failed", "noTarget", "t8", 100L));
        assertEquals(Collections.singletonList("[DevToolkit] Inbox request 'client use' failed: noTarget"), server.said);
        assertEquals(Collections.emptyList(), player.said, "the reporting player is not told of a step the server sent");
    }

    @Test
    @DisplayName("the player's own step's late failure, through the report listener, is said to the player and not to the server")
    void ownFailureReachesPlayer() {
        ServerInboxDispatchTest.ListeningServer server = listeningServer();
        ListeningPlayer player = listeningPlayer(server);
        markRequest("use", 101L, "t9", PLAYER);
        new InboxClientFailures().onReport(player, report("use", "failed", "noTarget", "t9", 101L));
        assertEquals(Collections.singletonList("[DevToolkit] Inbox request 'client use' failed: noTarget"), player.said);
        assertEquals(Collections.emptyList(), server.said);
    }

    @Test
    @DisplayName("a server inbox step never sent is said to the server; a typed command no player sent says nothing")
    void notSentWithNoRequester() {
        ServerInboxDispatchTest.ListeningServer server = listeningServer();
        InboxClientFailures.sayNotSent(server, null, true, "client look", "teleportPending");
        assertEquals(Collections.singletonList("[DevToolkit] Inbox request 'client look' failed: teleportPending"),
                server.said);
        server.said.clear();
        InboxClientFailures.sayNotSent(server, null, false, "client look", "teleportPending");
        assertEquals(Collections.emptyList(), server.said);
    }
}
