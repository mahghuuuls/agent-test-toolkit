package com.mahghuuuls.agenttesttoolkit.inbox;

import com.mahghuuuls.agenttesttoolkit.state.InboxOpening;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;

import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

/**
 * One of the two inboxes: its folder, its current opening, the handler that runs its accepted
 * requests, and the request ids it has already reported as duplicates during that opening.
 *
 * <p>Both inboxes share the folder rules, the allow-list and the poll ({@link InboxPoller}); what
 * differs is held here, so every record and every pass names the inbox it is about rather than
 * defaulting to one of them.
 */
public final class Inbox {

    /** The command inbox, opened by a player, whose requests run as that player. */
    public static final Inbox COMMAND = new Inbox("player", new Supplier<File>() {
        @Override
        public File get() {
            return InboxPoller.directory();
        }
    }, new Supplier<InboxOpening>() {
        @Override
        public InboxOpening get() {
            return ToolkitState.getInboxOpening();
        }
    });

    /**
     * The server inbox, opened at start by a dedicated server or a single-player world, whose requests run as the server
     * with no player online.
     */
    public static final Inbox SERVER = new Inbox("server", new Supplier<File>() {
        @Override
        public File get() {
            return ServerInbox.directory();
        }
    }, new Supplier<InboxOpening>() {
        @Override
        public InboxOpening get() {
            return ToolkitState.getServerInboxOpening();
        }
    });

    private final String kind;
    private final Supplier<File> folder;
    private final Supplier<InboxOpening> opening;
    private volatile InboxRequestHandler handler;
    /** Ids already reported as duplicates during the current opening, so each is said once. */
    private final Set<String> reportedDuplicates = new HashSet<String>();
    /** File names already reported as unfit for a request during the current opening. */
    private final InboxFiles.SaidNames refusedNames = new InboxFiles.SaidNames();
    /** The requests of this folder that another program holds. */
    private final HeldRequests held = new HeldRequests();

    private Inbox(String kind, Supplier<File> folder, Supplier<InboxOpening> opening) {
        this.kind = kind;
        this.folder = folder;
        this.opening = opening;
    }

    /** The {@code inbox} field of this inbox's {@code INBOX} records: {@code player} or {@code server}. */
    public String kind() {
        return kind;
    }

    /** The folder it reads; null before configuration loads. */
    public File directory() {
        return folder.get();
    }

    /** Its opening, or null while closed. */
    public InboxOpening current() {
        return opening.get();
    }

    /** Called once at mod initialisation by the code that runs requests. */
    public void setHandler(InboxRequestHandler value) {
        handler = value;
    }

    /** The handler that runs its accepted requests; null before mod initialisation. */
    public InboxRequestHandler handler() {
        return handler;
    }

    /** The refused file names said during the opening. */
    InboxFiles.SaidNames refusedNames() {
        return refusedNames;
    }

    HeldRequests held() {
        return held;
    }

    /** Forgets the reported duplicates, refused names and held requests, at an opening. */
    void forgetReported() {
        refusedNames.clear();
        held.clear();
        synchronized (reportedDuplicates) {
            reportedDuplicates.clear();
        }
    }

    /** True the first time this id is reported as a duplicate during the opening. */
    boolean firstDuplicateReport(String id) {
        synchronized (reportedDuplicates) {
            return reportedDuplicates.add(id);
        }
    }
}
