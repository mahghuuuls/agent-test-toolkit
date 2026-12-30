package com.mahghuuuls.agenttesttoolkit.inbox;

import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.InboxOpening;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.File;
import java.util.List;

/**
 * Reads the inboxes twice a second while they are open, on the server thread.
 *
 * <p>Does nothing at all with a closed inbox: its folder is not listed, no file is touched.
 * While one is open, every waiting request is claimed in file-name order, parsed, and either
 * refused with a record or handed to that inbox's handler, which the command layer registered.
 *
 * <p>Both inboxes ({@link Inbox#COMMAND}, {@link Inbox#SERVER}) go through one pass. What
 * differs is given by a {@link PassRules}: the command inbox's gate, suspension and reload
 * checks, and the server inbox's refusal of the lines that need a player.
 */
public final class InboxPoller {

    /** Poll interval in server ticks. */
    public static final int INTERVAL_TICKS = 10;

    private int ticks;

    /** What one inbox adds to the shared pass over its folder. */
    interface PassRules {

        /** Before the pass: false reads nothing this time. */
        boolean startPass(RecordContext.Snapshot context);

        /** Before each waiting request: false leaves it and the rest for a later pass. */
        boolean takeNext();

        /**
         * For an accepted request: the detail of a {@code badArguments} refusal when this inbox
         * may not run it; null when it runs.
         */
        String refusalDetail(InboxRequest request);

        /** After a request was handed on: true leaves the rest for the next pass. */
        boolean endsBatch(InboxRequest request);
    }

    /** The command inbox's rules: both halves of its gate, a suspension, and a reload. */
    private static final class CommandRules implements PassRules {
        private final boolean configEnabled;

        CommandRules(boolean configEnabled) {
            this.configEnabled = configEnabled;
        }

        @Override
        public boolean startPass(RecordContext.Snapshot context) {
            if (!InboxGate.isOpen()) {
                return false;
            }
            if (!configEnabled) {
                // Both halves of the gate must hold, suspended or not.
                InboxGate.close("disabled", context);
                return false;
            }
            return InboxGate.isListening();
        }

        @Override
        public boolean takeNext() {
            // The gate is checked per request: a request that closes or suspends the inbox,
            // such as one whose operator has gone, must stop the rest of the batch.
            return InboxGate.isListening()
                    && !InboxRejoin.holdsPoll(InboxGate.current(), ToolkitState.getPendingRejoin(),
                    System.currentTimeMillis());
        }

        @Override
        public String refusalDetail(InboxRequest request) {
            return null;
        }

        @Override
        public boolean endsBatch(InboxRequest request) {
            // A reload may have turned the configuration key off. The rest of the batch waits
            // for the next poll, which checks the key before running anything.
            return "reload".equals(request.getVerb());
        }
    }

    /**
     * The server inbox's rules: once open it needs no operator and is never suspended, and it refuses the lines
     * that need a player, since from the server they would fail with each step's own message or
     * act on nobody; one key and one detail say why instead.
     */
    private static final PassRules SERVER_RULES = new PassRules() {
        @Override
        public boolean startPass(RecordContext.Snapshot context) {
            ServerInbox.closeIfOpenedToLan(context);
            return Inbox.SERVER.current() != null;
        }

        @Override
        public boolean takeNext() {
            return true;
        }

        @Override
        public String refusalDetail(InboxRequest request) {
            return ServerInboxRules.needsPlayer(request) ? ServerInboxRules.DETAIL_NEEDS_PLAYER : null;
        }

        @Override
        public boolean endsBatch(InboxRequest request) {
            return false;
        }
    };

    /** The command inbox's folder, beside the bundles; null before configuration loads. */
    public static File directory() {
        File config = ToolkitConfigLoader.getConfigDirectory();
        return config == null ? null : new File(config, "inbox");
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (++ticks < INTERVAL_TICKS) {
            return;
        }
        ticks = 0;
        if (Inbox.SERVER.current() != null) {
            // Read beside the command inbox, whether that one is open or not.
            MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server != null) {
                pollServerOnce(new InboxFiles(Inbox.SERVER.directory()), Inbox.SERVER.handler(), server, context());
            }
        }
        if (!InboxGate.isOpen()) {
            return;
        }
        // A suspended opening waits for its operator; past its deadline it closes here.
        InboxGate.checkSuspension(System.currentTimeMillis(), context());
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null) {
            return;
        }
        // Called while suspended too: it closes on a key turned off before it reads anything.
        pollOnce(new InboxFiles(directory()), Inbox.COMMAND.handler(), server, context(),
                ToolkitConfigLoader.get().isInboxEnabled());
    }

    /**
     * Claims and refuses every request already waiting when an inbox opens.
     *
     * <p>A request written before the opening, in this launch or an earlier one, was not asked
     * for by anyone present now. It is answered as refused rather than run, so the agent writes
     * its requests after the inbox says it is open.
     *
     * @return the number refused
     */
    public static int refuseLeftovers(Inbox inbox, InboxFiles files, RecordContext.Snapshot context) {
        inbox.forgetReported();
        int refused = 0;
        for (String id : files.pendingIds()) {
            InboxFiles.Claim claim = files.claim(id);
            if (claim == null) {
                if (!files.isAlreadyClaimed(id)) {
                    inbox.held().addLeftover(id);
                }
                continue;
            }
            InboxRequest request = InboxRequest.parse(claim.getId(), claim.getContent());
            record(context, "claimed", request, null, inbox);
            record(context, "refused", request, "placedBeforeOpen", inbox);
            InboxResult.refused(request, "placedBeforeOpen").writeTo(files.getDirectory());
            refused++;
        }
        return refused;
    }

    /**
     * One pass over the command inbox's folder, with its gate: {@code configEnabled} is the
     * configuration half, read by the caller. Separated from the tick so it can be tested on a
     * temporary folder without a server.
     *
     * @return the number of requests claimed
     */
    public static int pollOnce(InboxFiles files, InboxRequestHandler handler, MinecraftServer server,
                               RecordContext.Snapshot context, boolean configEnabled) {
        return pass(Inbox.COMMAND, new CommandRules(configEnabled), files, handler, server, context);
    }

    /**
     * One pass over the server inbox's folder: the lines that need a player are refused
     * {@code badArguments} with {@code detail=needsPlayer} before anything runs, and the rest are
     * handed to the handler that runs them as the server.
     *
     * @return the number of requests claimed
     */
    public static int pollServerOnce(InboxFiles files, InboxRequestHandler handler, MinecraftServer server,
                                     RecordContext.Snapshot context) {
        return pass(Inbox.SERVER, SERVER_RULES, files, handler, server, context);
    }

    private static int pass(Inbox inbox, PassRules rules, InboxFiles files, InboxRequestHandler handler,
                            MinecraftServer server, RecordContext.Snapshot context) {
        if (!rules.startPass(context)) {
            return 0;
        }
        int claimed = 0;
        List<String> pending = files.pendingIds();
        inbox.held().keepOnly(pending);
        reportRefusedNames(inbox, context, files);
        for (String id : pending) {
            if (!rules.takeNext()) {
                break;
            }
            InboxFiles.Claim claim = files.claim(id);
            if (claim == null) {
                if (files.isAlreadyClaimed(id)) {
                    reportDuplicate(inbox, context, id, files);
                } else if (inbox.held().refused(id, System.currentTimeMillis())) {
                    reportHeld(inbox, context, id);
                }
                continue;
            }
            claimed++;
            InboxRequest request = ListedCommands.apply(server,
                    InboxRequest.parse(claim.getId(), claim.getContent()));
            record(context, "claimed", request, null, inbox);
            if (inbox.held().taken(id)) {
                record(context, "refused", request, "placedBeforeOpen", inbox);
                InboxResult.refused(request, "placedBeforeOpen").writeTo(files.getDirectory());
                continue;
            }
            if (!request.isAccepted()) {
                record(context, "refused", request, request.getRefusal(), inbox);
                InboxResult.refused(request, request.getRefusal()).with("detail", request.getDetail())
                        .writeTo(files.getDirectory());
                continue;
            }
            String refusalDetail = rules.refusalDetail(request);
            if (refusalDetail != null) {
                record(context, "refused", request, InboxRequest.REASON_BAD_ARGUMENTS, inbox, refusalDetail);
                InboxResult.refused(request, InboxRequest.REASON_BAD_ARGUMENTS).with("detail", refusalDetail)
                        .writeTo(files.getDirectory());
                continue;
            }
            if (handler == null) {
                // Cannot happen once the mod has initialised; said rather than swallowed.
                record(context, "refused", request, "noHandler", inbox);
                InboxResult.refused(request, "noHandler").writeTo(files.getDirectory());
                continue;
            }
            try {
                handler.handle(server, request, context);
            } catch (RuntimeException e) {
                // Contained, so another mod's exception cannot take the server tick down, and
                // the claimed request still gets its final record.
                record(context, "failed", request, e.getClass().getSimpleName(), inbox);
                InboxResult.failed(request, e.getClass().getSimpleName()).writeTo(files.getDirectory());
            }
            if (rules.endsBatch(request)) {
                break;
            }
        }
        return claimed;
    }

    /**
     * Says once per opening that a file waits here which is no request, since its name is not
     * allowed: without a word, its writer would wait for an answer that never comes. The file is
     * not read, moved or deleted.
     */
    private static void reportRefusedNames(Inbox inbox, RecordContext.Snapshot context, InboxFiles files) {
        for (String name : files.refusedNames()) {
            if (!inbox.refusedNames().first(name)) {
                continue;
            }
            LogRecord record = RecordContext.stamp(LogRecord.of(EventType.INBOX), context);
            SessionStamp.apply(record);
            record.add("action", "ignored");
            record.add("file", name);
            record.add("reason", InboxFiles.SaidNames.REASON);
            record.add("limitReached", inbox.refusedNames().limitReached() ? "true" : null);
            record.add("inbox", inbox.kind());
            ToolkitLog.write(record);
        }
    }

    /** Says once that another program has held this request for long: it still waits and has no answer. */
    private static void reportHeld(Inbox inbox, RecordContext.Snapshot context, String id) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.INBOX), context);
        SessionStamp.apply(record);
        record.add("action", "waiting");
        record.add("id", id);
        record.add("reason", HeldRequests.REASON);
        record.add("inbox", inbox.kind());
        ToolkitLog.write(record);
    }

    /**
     * Says once per opening that a request id is already taken and will not run.
     *
     * <p>A reused id is answered by this record only, never by a result file: writing one would
     * overwrite the earlier request's answer. The request text is read without claiming it.
     */
    private static void reportDuplicate(Inbox inbox, RecordContext.Snapshot context, String id, InboxFiles files) {
        if (!inbox.firstDuplicateReport(id)) {
            return;
        }
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.INBOX), context);
        SessionStamp.apply(record);
        record.add("action", "refused");
        record.add("id", id);
        // Read after the once-only check, so a duplicate left in the folder is read once.
        String content = files.peek(id);
        record.add("request", content == null ? null : InboxRequest.parse(id, content).getLine());
        addOperator(record, inbox.current());
        record.add("reason", "duplicateId");
        record.add("inbox", inbox.kind());
        ToolkitLog.write(record);
    }

    /**
     * Writes an {@code INBOX} record about one request of this inbox, naming its opening as it
     * is when written, and the inbox itself in {@code inbox}.
     */
    public static void record(RecordContext.Snapshot context, String action, InboxRequest request,
                              String reason, Inbox inbox) {
        record(context, action, request, reason, inbox, request.getDetail());
    }

    /** As above, with a refusal's detail given rather than the request's own. */
    static void record(RecordContext.Snapshot context, String action, InboxRequest request,
                       String reason, Inbox inbox, String detail) {
        record(context, action, request, reason, inbox, detail, null);
    }

    /** One about a command that failed, with its text as the chat has it. */
    public static void recordFailed(RecordContext.Snapshot context, InboxRequest request, String reason,
                                    String failureText, Inbox inbox) {
        record(context, "failed", request, reason, inbox, request.getDetail(), failureText);
    }

    private static void record(RecordContext.Snapshot context, String action, InboxRequest request,
                               String reason, Inbox inbox, String detail, String failureText) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.INBOX), context);
        SessionStamp.apply(record);
        record.add("action", action);
        record.add("id", request.getId());
        record.add("request", request.getLine());
        addOperator(record, inbox.current());
        record.add("reason", reason);
        if (reason != null) {
            record.add("detail", detail);
        }
        record.add("failureText", failureText);
        // Only where it is so, so the records of the inbox's own words read as before.
        record.add("allowedCommand", request.isListed() ? "true" : null);
        record.add("inbox", inbox.kind());
        ToolkitLog.write(record);
    }

    /** The opener's name and UUID; the server inbox's opening has the name {@code server} and no UUID. */
    private static void addOperator(LogRecord record, InboxOpening opening) {
        record.add("operator", opening == null ? null : opening.getOperatorName());
        record.add("operatorUuid", opening == null || opening.getOperatorUuid() == null
                ? null : opening.getOperatorUuid().toString());
    }

    private static RecordContext.Snapshot context() {
        World overworld = DimensionManager.getWorld(0);
        return overworld == null ? RecordContext.Snapshot.NONE : RecordContext.snapshot(overworld);
    }
}
