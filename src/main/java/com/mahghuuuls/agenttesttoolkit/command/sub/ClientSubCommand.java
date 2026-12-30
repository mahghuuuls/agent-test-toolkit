package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.QuietScope;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.command.InboxClientFailures;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.inbox.ClientWaitOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxGate;
import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.PlayerActionOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.QuotedName;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import com.mahghuuuls.agenttesttoolkit.net.InputRequest;
import com.mahghuuuls.agenttesttoolkit.net.PlayerActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.ScreenRequest;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.net.TeleportPending;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import com.mahghuuuls.agenttesttoolkit.state.PendingRejoin;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import com.mahghuuuls.agenttesttoolkit.wait.ClientActionWait;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import com.mahghuuuls.agenttesttoolkit.wait.ClientWaitDecision;
import com.mahghuuuls.agenttesttoolkit.wait.DeferredSends;
import com.mahghuuuls.agenttesttoolkit.wait.ServerSeenWait;
import com.mahghuuuls.agenttesttoolkit.wait.TeleportHoldWait;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

import java.security.SecureRandom;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Asks a client for one step: the sender's own client, or with {@code client for <player>} the
 * named online player's.
 *
 * <p>Without {@code for}, always the sender: the player typing it, the caller of a bundle, the
 * inbox operator through the inbox; the console, a command block or {@code /execute} is refused.
 * With {@code for}, the step goes to that player's client under that client's own options, and
 * every check, token, wait and record is that player's ({@link ClientStepTarget}).
 *
 * <p>The server refuses what it can know at once, with a key a bundle can tolerate: a client
 * without the toolkit, or one that has not allowed actions in its own configuration. What only
 * the client can know, such as whether a death screen is open, comes back as a report.
 */
public final class ClientSubCommand implements SubCommand {

    /** Failure key for a sender whose client does not have the toolkit, 1.4.0 or later. */
    public static final String KEY_NO_CLIENT = "devtool.client.noClient";
    /** Failure key for a client that has not allowed actions, or has not said hello yet. */
    public static final String KEY_NOT_ALLOWED = "devtool.client.notAllowed";
    /** Failure key for a respawn asked of a player who is alive. */
    public static final String KEY_NOT_DEAD = "devtool.client.notDead";
    /** Failure key for any step asked while the target's client is about to leave on a reconnect. */
    public static final String KEY_BUSY = "devtool.client.busy";
    /** Failure key for a player action that acts on the world, asked of a dead player. */
    public static final String KEY_DEAD = "devtool.client.dead";
    /** Failure key for a {@code face} whose entity or block is not loaded in the target's dimension. */
    public static final String KEY_NO_TARGET = "devtool.client.noTarget";
    /** The reason in the server's record of that refusal. */
    static final String REASON_NO_TARGET = "noTarget";
    /** Failure key for an {@code expect} that matches several loaded entities in the target's dimension. */
    public static final String KEY_AMBIGUOUS_TARGET = "devtool.client.ambiguousTarget";
    /** The reason in the server's record of that refusal. */
    static final String REASON_AMBIGUOUS_TARGET = "ambiguousTarget";
    /**
     * Failure key for {@code face ... expect=} asked of a client older than 1.10.0: such a client
     * does not report what the view faces after the turn, so the check could only ever fail.
     */
    public static final String KEY_EXPECT_NEEDS_NEW_CLIENT = "devtool.client.expectNeedsNewClient";
    /**
     * Failure key for {@code wait=}, {@code expect=} or {@code client await} outside a bundle: only a
     * bundle can pause for the answer, and a typed command must not block the server.
     */
    public static final String KEY_WAIT_OUTSIDE_BUNDLE = "devtool.client.waitOutsideBundle";
    /** Failure key for {@code client for <player>} naming a player who is not online. */
    public static final String KEY_NO_PLAYER = "devtool.client.noPlayer";

    private static final SecureRandom RANDOM = new SecureRandom();
    /** The reconnect's last word: leave as Save and Quit does, logging the player out. */
    private static final String LOGOUT = "logout";

    /** What a step reads from the game and does to it, for the one player each call names. */
    private final ClientStepAccess access;

    public ClientSubCommand() {
        this(ClientStepAccess.GAME);
    }

    /** For tests: the game replaced, so which player each part of a step used can be seen. */
    ClientSubCommand(ClientStepAccess access) {
        this.access = access;
    }

    @Override
    public String getName() {
        return "client";
    }

    @Override
    public String getDescription() {
        return "Ask your own client, or a named player's, to reconnect, respawn, close the open screen, "
                + "quit the game, or take a small player action";
    }

    @Override
    public String getUsage() {
        return "client [for <player>] <reconnect [awaySeconds] [logout] | respawn | close | quit | select <0-8>"
                + " | use|attack [route=binding|event|queue] [keepHold=true]"
                + " | hold <use|attack> <ticks> | drop [all] | inventory"
                + " | tooltip <0-40> [advanced] [shift] [ctrl] [alt] [showTicks=<ticks>]"
                + " | key <binding> <press|hold <ticks>|release> [raw=true] [keepHold=true] | keys [prefix]"
                + " | look <yaw> <pitch> [over=<ticks>] | face <selector|uuid|block <x> <y> <z> [face]>"
                + " | view <first|back|front> | focus <lost|gained [force=true]> | camera | hud on|off | pose [player]"
                + " | body <yaw> [of=<player>] | distance <2-32>|reset | screen"
                + " | click <slot <n>|item=<id>[:<damage>] [in=container|player] [nth=<n>] [left|right|shift|key=<1-9>]|button [shift] [ctrl] [alt] <id|label=<text>>"
                + "|at <x> <y> [left|right] [shift] [ctrl] [alt]>"
                + " [route=queue|direct]"
                + " | scroll <amount> | tooltip container <slot>|item=<id>[:<damage>] [in=container|player] [nth=<n>] [advanced] [shift] [ctrl] [alt]"
                + " | hover <x> <y> [shift] [ctrl] [alt] [ticks=<1-200>] [item=<id>|item=none [probe=true]] [park=true] | pointer park|release"
                + " | type <text>|key=<backspace|delete|enter|escape|tab|left|right|up|down|home|end> [times=<1-100>]"
                + " [route=queue|direct] | config <modid>>"
                + " [expect=<screen class>] [delay=<ticks>] [screenshot=<label>]"
                + " [screenshotDelay=<ticks>] [screenshotHide=chat|hud|toasts[,...]]"
                + " [wait=started|done] [waitTicks=<1-1200>] [expect=<selector|uuid>]"
                + " | await <use|attack|binding> [waitTicks] | await screen [class] [timeoutTicks];"
                + " respawn and close take [wait=started|done] [waitTicks]";
    }

    @Override
    public boolean requiresPlayer() {
        // The console may send a step to a named player's client; a step of the sender's own
        // client still needs the sender to be that player, which ClientStepTarget checks.
        return false;
    }

    @Override
    public LineNeeds needs(String[] args) {
        String named = ClientStepTarget.forwardedName(args);
        String[] words = named == null ? args : ClientStepTarget.stepWords(args);
        if (words == null || words.length == 0) {
            return WordCheck.wrong(this);
        }
        ClientRequestGate.Step[] step = new ClientRequestGate.Step[1];
        LineNeeds needs = WordCheck.of(args, () -> step[0] = readStep(QuotedName.join(words)));
        return named == null || step[0] == null ? needs
                : needs.client(named, version -> ClientRequestGate.needsNewer(step[0], version));
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 1) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        ClientStepTarget target = ClientStepTarget.resolve(server, sender, args, access);
        args = QuotedName.join(target.stepWords);
        AwaitForm await = awaitForm(args);
        if (await == AwaitForm.SCREEN) {
            executeScreenAwait(server, sender, target, args);
            return;
        }
        if (await == AwaitForm.HOLD) {
            executeAwait(sender, target, args);
            return;
        }
        ClientStepRoute.Reading reading = ClientStepRoute.read(args);
        ClientStepRoute route = reading.route;
        if (route == null) {
            if (reading.detail != null) {
                // Named, so the writer learns what the words lack rather than reading the whole usage.
                ToolkitLog.write(ClientStepRoute.refusalRecord(reading));
                throw new WrongUsageException(ClientStepRoute.refusalText(reading));
            }
            throw new WrongUsageException("/devtool " + getUsage());
        }
        if (route.message == ClientStepRoute.Message.SCREEN) {
            executeNewStep(server, sender, target, route, route.screen.toWords(),
                    new ScreenRequestFactory(route.screen));
            return;
        }
        if (route.message == ClientStepRoute.Message.INPUT) {
            executeNewStep(server, sender, target, route, route.input.toWords(),
                    new InputRequestFactory(route.input));
            return;
        }
        if (route.message == ClientStepRoute.Message.PLAYER_ACTION) {
            executePlayerAction(server, sender, target, route);
            return;
        }
        executeLifecycle(server, sender, target, route);
    }

    /**
     * One step on its way to a client: whose, what, the request tick and token its answers are
     * known by, the entity it expects, and what only its kind needs. Built when the step is asked,
     * so a step held for a teleport is sent later exactly as it was asked.
     */
    private static final class Outgoing {
        final ClientStepTarget target;
        final ClientStepRoute route;
        final String step;
        final long requestTick;
        final String token;
        /** The expected entity's UUID and type; null without {@code expect=}. */
        final String[] expected;
        /** A new step's words as the client reads them, and its message; null for the other kinds. */
        List<String> words;
        NewStepMessage message;
        /** A reconnect's time away, its logout word, whether it logs out, and the inbox request asking it. */
        int away;
        boolean logout;
        boolean logsOut;
        String requestId;
        /** The bundle run that asked the step, which keeps its picture; null outside a run. */
        BundleExecution run;

        Outgoing(ClientStepTarget target, ClientStepRoute route, long requestTick, String token, String[] expected) {
            this.target = target;
            this.route = route;
            this.step = route.step;
            this.requestTick = requestTick;
            this.token = token;
            this.expected = expected;
        }

        /** The key every answer to this step is known by. */
        String answerKey() {
            return ClientCapabilities.answerKey(step, requestTick, token);
        }

        /** The step as the gate judges it, when asked and again when a held step is sent. */
        ClientRequestGate.Step gateStep() {
            return route.gateStep(logout);
        }
    }

    /** The step these words ask, as the gate judges it, or null for the wait on a hold, which is sent to no client. */
    private ClientRequestGate.Step readStep(String[] words) throws CommandException {
        switch (awaitForm(words)) {
            case SCREEN:
                return readScreenAwait(words).gateStep(false);
            case HOLD:
                readHoldAwait(words);
                return null;
            default:
                break;
        }
        ClientStepRoute.Reading reading = ClientStepRoute.read(words);
        ClientStepRoute route = reading.route;
        if (route == null) {
            throw new WrongUsageException(reading.detail != null ? ClientStepRoute.refusalText(reading)
                    : "/devtool " + getUsage());
        }
        if (route.message == ClientStepRoute.Message.LIFECYCLE) {
            readAway(route.step, route.words);
            return route.gateStep(LOGOUT.equals(route.words[route.words.length - 1]));
        }
        return route.gateStep(false);
    }

    private static ClientStepRoute readScreenAwait(String[] args) throws CommandException {
        String[] words = args.clone();
        words[0] = ClientWaitOptions.AWAIT;
        ClientWaitOptions.ScreenAwait await = ClientWaitOptions.parseScreenAwait(words);
        if (await == null) {
            throw new WrongUsageException("/devtool client [for <player>] await screen [class] [timeoutTicks<=12000]");
        }
        return ClientStepRoute.screenWait(await);
    }

    private static ClientWaitOptions.Await readHoldAwait(String[] args) throws CommandException {
        String[] words = args.clone();
        words[0] = words[0].toLowerCase(java.util.Locale.ROOT);
        ClientWaitOptions.Await await = ClientWaitOptions.parseAwait(words);
        if (await == null) {
            throw new WrongUsageException("/devtool client [for <player>] await <use|attack|binding> [waitTicks]");
        }
        return await;
    }

    /** The seconds a reconnect stays away, its words checked with the others'; 0 for any other step. */
    private static int readAway(String step, String[] args) throws CommandException {
        if (!ClientActionRequest.RECONNECT.equals(step)) {
            if (args.length != 1) {
                throw new WrongUsageException("/devtool client " + step);
            }
            return 0;
        }
        int away = 0;
        int next = 1;
        if (args.length > next && !LOGOUT.equals(args[next])) {
            away = CommandBase.parseInt(args[next], 0, ClientActionRequest.MAX_AWAY_SECONDS);
            next++;
        }
        if (args.length > next && LOGOUT.equals(args[next])) {
            next++;
        }
        if (args.length != next) {
            throw new WrongUsageException("/devtool client reconnect [awaySeconds] [logout]");
        }
        return away;
    }

    /** A reconnect, respawn, close or quit, under the target rule and the server's checks. */
    private void executeLifecycle(MinecraftServer server, ICommandSender sender, ClientStepTarget target,
                                  ClientStepRoute route) throws CommandException {
        String step = route.step;
        // The step's own words: a respawn's or close's wait options are the server's, not the step's.
        String[] args = route.words;
        int away = readAway(step, args);
        boolean logout = args.length > 1 && LOGOUT.equals(args[args.length - 1]);

        EntityPlayerMP player = target.player;
        BundleExecution run = waitingRun(player, route);
        refuseIfNeeded(player, route.gateStep(logout));
        Outgoing out = new Outgoing(target, route, player.world.getTotalWorldTime(),
                ClientActionRequest.RECONNECT.equals(step) ? newToken() : "", null);
        out.away = away;
        out.logout = logout;
        // A remote client's leave always logs it out; only the single-player host can leave
        // without, which is the default there.
        out.logsOut = logout || !access.isLocal(player);
        out.requestId = com.mahghuuuls.agenttesttoolkit.command.RunChannel.requestId();
        dispatch(server, sender, out, run);
    }

    /** Sends a lifecycle step now, after its record. */
    private void sendLifecycle(ICommandSender stamp, EntityPlayerMP player, Outgoing out, String heldForTeleport) {
        String step = out.step;
        boolean reconnect = ClientActionRequest.RECONNECT.equals(step);
        // Written before sending: in single player a reconnect stops the very server writing it.
        LogRecord record = requested(stamp, player, out.target, step);
        if (reconnect) {
            record.add("awaySeconds", out.away);
            record.add("logout", out.logsOut);
        }
        record.add("heldForTeleport", heldForTeleport);
        addWait(record, out.route);
        record.add("requestTick", out.requestTick);
        ToolkitLog.write(record);

        if (reconnect) {
            ClientCapabilities.expectReconnect(player, out.requestTick, out.token, out.requestId, out.logsOut,
                    out.target.forwardedBy);
        } else {
            ClientCapabilities.expect(player, step, out.requestTick, out.target.forwardedBy);
        }
        if (reconnect && InboxGate.isOperator(player.getUniqueID())) {
            // The inbox operator is about to leave on the toolkit's request: their next logout
            // suspends the inbox instead of closing it, until this token comes back, and only once
            // the client has said it is leaving.
            ToolkitState.setPendingRejoin(new PendingRejoin(player.getUniqueID(), out.token, out.requestTick,
                    System.currentTimeMillis()));
        }
        access.send(player, new ClientActionRequest(step, out.away, out.token, out.requestTick, out.logout)
                .withForwardedBy(out.target.forwardedBy));
    }

    /**
     * A small player action on the target's client, under the same target rule and the same
     * server checks as the lifecycle steps.
     */
    private void executePlayerAction(MinecraftServer server, ICommandSender sender, ClientStepTarget target,
                                     ClientStepRoute route) throws CommandException {
        EntityPlayerMP player = target.player;
        BundleExecution run = waitingRun(player, route);
        refuseIfNeeded(player, route.gateStep(false));
        // The token tells this request's answer from another of the same step asked in the same tick.
        String[] expected = expectedTarget(server, player, route, requested(sender, target, route.step));
        dispatch(server, sender, new Outgoing(target, route, player.world.getTotalWorldTime(), newToken(), expected),
                run);
    }

    /** Sends a player action now, after its record. */
    private void sendPlayerAction(ICommandSender stamp, EntityPlayerMP player, Outgoing out, String heldForTeleport) {
        PlayerActionOptions action = out.route.action;
        String step = out.step;
        LogRecord record = requested(stamp, player, out.target, step);
        addExpected(record, out.expected);
        if (action.getSlot() != PlayerActionOptions.NO_SLOT) {
            record.add("slot", action.getSlot());
        }
        if (PlayerActionOptions.HOLD.equals(step)) {
            record.add("input", action.getArgument());
            record.add("ticks", action.getTicks());
        }
        if (PlayerActionOptions.DROP.equals(step)) {
            record.add("all", PlayerActionOptions.ALL.equals(action.getArgument()));
        }
        if (PlayerActionOptions.TOOLTIP.equals(step)) {
            record.add("advanced", PlayerActionOptions.advancedOf(action.getArgument()));
            String keys = PlayerActionOptions.modifierKeysOf(action.getArgument());
            if (!keys.isEmpty()) {
                record.add("keys", keys);
            }
            record.add("showTicks", action.getTicks());
        }
        if (action.getDelay() > 0) {
            record.add("delay", action.getDelay());
        }
        if (!action.getScreenshot().isEmpty()) {
            record.add("screenshot", action.getScreenshot());
            record.add("screenshotDelay", action.getScreenshotDelay());
            if (!action.getScreenshotHide().isEmpty()) {
                record.add("screenshotHide", action.getScreenshotHide());
            }
        }
        record.add("heldForTeleport", heldForTeleport);
        addWait(record, out.route);
        record.add("requestTick", out.requestTick);
        ToolkitLog.write(record);

        ClientCapabilities.expectAction(player, step, out.requestTick, out.token, out.target.forwardedBy);
        access.send(player, new PlayerActionRequest(action, out.token, out.requestTick)
                .withForwardedBy(out.target.forwardedBy));
    }

    /** Builds the message of a step that only a 1.9.0 client reads, once its token is chosen. */
    private interface NewStepMessage {
        /**
         * What the server finds before sending, written into the request's record; refuses with
         * a key, after its own record, what the client could not act on.
         */
        void prepare(MinecraftServer server, EntityPlayerMP player, LogRecord record) throws CommandException;

        /** @param forwardedBy who forwarded the step; empty for the client's own player's step */
        net.minecraftforge.fml.common.network.simpleimpl.IMessage build(String token, long requestTick,
                                                                        String forwardedBy);
    }

    private final class InputRequestFactory implements NewStepMessage {
        private final InputOptions options;
        /** The point a {@code face} turns to; null for every other step. */
        private double[] aim;

        InputRequestFactory(InputOptions options) {
            this.options = options;
        }

        @Override
        public void prepare(MinecraftServer server, EntityPlayerMP player, LogRecord record) throws CommandException {
            if (InputOptions.FACE.equals(options.getStep())) {
                aim = faceTarget(server, player, options, record);
            } else if (InputOptions.DISTANCE.equals(options.getStep())) {
                TestDistances.asked(player.getUniqueID(), options);
            }
        }

        @Override
        public InputRequest build(String token, long requestTick, String forwardedBy) {
            InputRequest request = new InputRequest(options, token, requestTick).withForwardedBy(forwardedBy);
            if (aim != null) {
                request.withAim(aim[0], aim[1], aim[2]);
            }
            return request;
        }
    }

    private static final class ScreenRequestFactory implements NewStepMessage {
        private final ScreenOptions options;

        ScreenRequestFactory(ScreenOptions options) {
            this.options = options;
        }

        @Override
        public void prepare(MinecraftServer server, EntityPlayerMP player, LogRecord record) {
            // A screen step names nothing the server must find.
        }

        @Override
        public ScreenRequest build(String token, long requestTick, String forwardedBy) {
            return new ScreenRequest(options, token, requestTick).withForwardedBy(forwardedBy);
        }
    }

    /**
     * The point a {@code face} step turns to, found when it is asked: one loaded entity that is
     * not dead (any entity: a mob, an item, a minecart) in the target's dimension, resolved as for
     * the target, at its eyes' height, or a loaded block's centre or face centre. The
     * client turns to that point wherever the target moves afterward. Anything else is refused
     * here, so the client never turns toward a guess.
     */
    private double[] faceTarget(MinecraftServer server, EntityPlayerMP player, InputOptions options,
                                LogRecord record) throws CommandException {
        if (options.isFaceBlock()) {
            BlockPos pos = new BlockPos(options.getBlockX(), options.getBlockY(), options.getBlockZ());
            if (!access.isBlockLoaded(player, pos)) {
                refuseNoTarget(player, record, 0);
            }
            record.add("target", "block");
            record.addBlockPos("target", pos.getX(), pos.getY(), pos.getZ());
            return options.blockAimPoint();
        }
        List<Entity> found = access.loadedTargets(server, player, options.getName());
        if (found.size() != 1) {
            refuseNoTarget(player, record, found.size());
        }
        Entity entity = found.get(0);
        ResourceLocation type = EntityList.getKey(entity);
        record.add("target", "entity");
        record.add("entityUuid", entity.getUniqueID().toString());
        record.add("entityType", type == null ? entity.getClass().getSimpleName() : type.toString());
        return new double[] {entity.posX, entity.posY + entity.getEyeHeight(), entity.posZ};
    }

    /** One record of the refusal, then the key a bundle can tolerate. */
    private static void refuseNoTarget(EntityPlayerMP player, LogRecord record, int matched) throws CommandException {
        refuseTarget(player, record, matched, REASON_NO_TARGET, KEY_NO_TARGET);
    }

    private static void refuseTarget(EntityPlayerMP player, LogRecord record, int matched, String reason, String key)
            throws CommandException {
        record.add("action", "refused");
        record.add("result", "refused");
        record.add("reason", reason);
        record.add("matched", matched);
        // The tick the step was asked in, as on every other record of a request.
        record.add("requestTick", player.world.getTotalWorldTime());
        ToolkitLog.write(record);
        throw new CommandException(key, player.getName());
    }

    /**
     * A step of the input or screen message, under the same target rule and server checks as the
     * player actions, sent only to a client that said hello with 1.9.0 or later. The server's
     * record names the step and its words, as the client will read them.
     */
    private void executeNewStep(MinecraftServer server, ICommandSender sender, ClientStepTarget target,
                                ClientStepRoute route, List<String> words, NewStepMessage message)
            throws CommandException {
        EntityPlayerMP player = target.player;
        String step = route.step;
        BundleExecution run = waitingRun(player, route);
        refuseIfNeeded(player, route.gateStep(false));
        refuseIfHeld(player, step);
        String helloVersion = access.facts(player, step).helloVersion;
        String expectRefusal = expectRefusal(route, helloVersion);
        if (expectRefusal != null) {
            String detail = player.getName() + " (client toolkit " + (helloVersion == null ? "none" : helloVersion)
                    + ", face with expect needs 1.10.0)";
            ToolkitLog.error("Face with expect needs a newer toolkit on the client", detail);
            throw new CommandException(expectRefusal, detail);
        }
        String[] expected = expectedTarget(server, player, route, requestRecord(sender, player, target, step, words));
        Outgoing out = new Outgoing(target, route, player.world.getTotalWorldTime(), newToken(), expected);
        out.words = words;
        out.message = message;
        dispatch(server, sender, out, run);
    }

    /** {@code heldForTeleport} when the server could not tell whether a teleport was pending. */
    static final String HELD_UNKNOWN = "unknown";

    /** Whether a step is a turn, which waits for a pending teleport before it is sent. */
    static boolean isTurn(String step) {
        return InputOptions.LOOK.equals(step) || InputOptions.FACE.equals(step);
    }

    /**
     * Sends a step now, or holds it. A turn ({@code look}, {@code face}) is held while a teleport of
     * its player waits for the client's confirmation, and any step of a player is held while
     * another step of that player is held, so a player's steps reach the client in the order asked
     * ({@link DeferredSends}). A turn's record says how long it was held in {@code heldForTeleport}.
     */
    private void dispatch(MinecraftServer server, ICommandSender sender, Outgoing out, BundleExecution run)
            throws CommandException {
        EntityPlayerMP player = out.target.player;
        out.run = run;
        boolean turn = out.route.message == ClientStepRoute.Message.INPUT && isTurn(out.step);
        TeleportPending.State teleport = turn ? access.teleport(player) : null;
        markIfRequest(sender, out.target, out.step, out.requestTick, out.token);
        if (teleport == TeleportPending.State.PENDING || DeferredSends.isHolding(player.getUniqueID())) {
            hold(server, sender, out, run, turn);
            return;
        }
        String held = !turn ? null : teleport == TeleportPending.State.UNKNOWN ? HELD_UNKNOWN : "0";
        send(server, sender, player, out, held);
        keepAndWait(server, run, out);
        Replies.send(sender, asked(out.step, out.route, out.target));
    }

    /**
     * Sends a step to this player now, after its record; refused with its key, after its record,
     * when the client cannot act on it.
     *
     * @param stamp           whose world and side the record is stamped with
     * @param heldForTeleport the ticks a held step waited, {@code 0} or {@code unknown} for a turn
     *                        sent at once, null for any other step sent at once
     */
    private void send(MinecraftServer server, ICommandSender stamp, EntityPlayerMP player, Outgoing out,
                      String heldForTeleport) throws CommandException {
        String label = out.route.screenshot();
        if (!label.isEmpty()) {
            // Before anything is sent: a second picture of this player, label and tick would share
            // the first one's file and report.
            ScreenshotSubCommand.refuseIfAsked(player, label, out.requestTick);
        }
        switch (out.route.message) {
            case LIFECYCLE:
                sendLifecycle(stamp, player, out, heldForTeleport);
                return;
            case PLAYER_ACTION:
                sendPlayerAction(stamp, player, out, heldForTeleport);
                break;
            default:
                sendNewStep(server, stamp, player, out, heldForTeleport);
        }
        keepPicture(player, out);
    }

    /**
     * Inside the run that asked it, keeps the picture of a step just sent with {@code screenshot=},
     * under the step's request tick, which the client's picture carries, so {@code await screenshot}
     * later in the run can wait for it as for one {@code devtool screenshot} asked. Kept whatever
     * the client's version: a client too old to report it is then refused at the wait, at once,
     * with the versions. Nothing is kept for a step that was refused, nor outside a run, nor for a
     * run that ended while the step was held. Kept with the step's answer key, so an answer saying
     * the step took no picture fails the wait at once.
     */
    private static void keepPicture(EntityPlayerMP player, Outgoing out) {
        String label = out.route.screenshot();
        if (out.run == null || out.run.isFinished() || label.isEmpty()) {
            return;
        }
        ClientReports.requestedStepPicture(out.run, player.getUniqueID(), player.getName(), out.target.isForwarded(),
                out.answerKey(), label, out.requestTick);
    }

    /**
     * Sends a step of the input or screen message now, after its record: the record names the
     * expected entity, the target {@code face} finds now, and how long the step was held. Refused
     * with its key, after its record, when the target cannot be found or the client cannot read it.
     */
    private void sendNewStep(MinecraftServer server, ICommandSender stamp, EntityPlayerMP player, Outgoing out,
                             String heldForTeleport) throws CommandException {
        LogRecord record = requestRecord(stamp, player, out.target, out.step, out.words);
        addExpected(record, out.expected);
        out.message.prepare(server, player, record);
        record.add("heldForTeleport", heldForTeleport);
        addWait(record, out.route);
        record.add("requestTick", out.requestTick);

        if (!access.send(player, out.message.build(out.token, out.requestTick, out.target.forwardedBy))) {
            // The gate let through a client the channel will not send to; refused the same way,
            // before any request record, so the log never shows a request that was not sent.
            ClientRequestGate.Facts facts = access.facts(player, out.step);
            refuse(player, out.gateStep(), ClientRequestGate.Refusal.CLIENT_TOO_OLD, facts.helloVersion,
                    facts.allowed);
        }
        ToolkitLog.write(record);
        ClientCapabilities.expectAction(player, out.step, out.requestTick, out.token, out.target.forwardedBy);
    }

    /** The start of a new step's record: the request, and the step's words as the client reads them. */
    private static LogRecord requestRecord(ICommandSender stamp, EntityPlayerMP player, ClientStepTarget target,
                                           String step, List<String> words) {
        LogRecord record = requested(stamp, player, target, step);
        StringBuilder options = new StringBuilder();
        for (int i = 1; i < words.size(); i++) {
            options.append(options.length() == 0 ? "" : " ").append(words.get(i));
        }
        record.add("options", options.toString());
        return record;
    }

    /**
     * Holds a step in {@link DeferredSends}. What is refused at once was checked already; the step is
     * sent to the player as they are when it goes, after the server's checks again, and {@code face}
     * finds its entity then. Inside a run the run waits for the send, and then for the answer when
     * the step waits, so the next step never reaches the client first. Outside a run, a step that
     * is never sent is said as a late failure line to whoever asked.
     */
    private void hold(final MinecraftServer server, ICommandSender sender, final Outgoing out, BundleExecution run,
                      boolean turn) {
        final EntityPlayerMP player = out.target.player;
        final UUID id = player.getUniqueID();
        final boolean inRun = run != null;
        net.minecraft.entity.player.EntityPlayer asking = com.mahghuuuls.agenttesttoolkit.command.Senders.asPlayer(sender);
        final UUID requester = asking == null ? null : asking.getUniqueID();
        final boolean request = QuietScope.isRequest();
        final String name = "client " + (out.target.isForwarded() ? "for " + player.getName() + " " : "") + out.step;
        DeferredSends.Held held = DeferredSends.hold(id, turn, new DeferredSends.Send() {
            @Override
            public void send(int heldTicks) throws CommandException {
                EntityPlayerMP now = access.online(server, id);
                if (now == null) {
                    throw new CommandException(KEY_NO_PLAYER, player.getName());
                }
                refuseIfNeeded(now, out.gateStep());
                refuseIfHeld(now, out.step);
                ClientSubCommand.this.send(server, now, now, out, String.valueOf(heldTicks));
            }

            @Override
            public void notSent(DeferredSends.Held why) {
                if (DeferredSends.KEY_TELEPORT_PENDING.equals(why.getKey())) {
                    recordTeleportRefusal(server, id, player, out, why.getHeldTicks());
                }
                if (!inRun) {
                    access.sayLate(server, requester, request, name, why.getKey());
                }
            }

            @Override
            public void dropped() {
                if (!inRun) {
                    access.sayLate(server, requester, request, name, ClientActionWait.REASON_TARGET_LOST);
                }
            }
        });
        if (run != null) {
            try {
                run.await(new TeleportHoldWait(held, keep(server, run, out), player.getName(),
                        out.target.isForwarded(), out.step, out.requestTick), TeleportHoldWait.timeoutFor(
                        out.route.waits() ? out.route.wait.getWaitTicks() : 0));
            } catch (RuntimeException refused) {
                // The run cannot wait for it, so the step must not go out later on its own.
                DeferredSends.cancel(held);
                throw refused;
            }
        }
        Replies.send(sender, "[DevToolkit] Holding the " + out.step + " for " + out.target.whose()
                + " client until no teleport of the player is pending, at most " + DeferredSends.MAX_HOLD_TICKS
                + " ticks.");
    }

    /**
     * The server's record of a step never sent because a teleport of its player stayed pending: the
     * request's fields, {@code action=refused}, the reason and the ticks it was held.
     */
    private void recordTeleportRefusal(MinecraftServer server, UUID id, EntityPlayerMP asked, Outgoing out,
                                       int heldTicks) {
        EntityPlayerMP now = access.online(server, id);
        EntityPlayerMP player = now == null ? asked : now;
        LogRecord record = requested(player, player, out.target, out.step);
        record.add("action", "refused");
        record.add("result", "refused");
        record.add("reason", DeferredSends.REASON_TELEPORT_PENDING);
        record.add("heldForTeleport", heldTicks);
        record.add("requestTick", out.requestTick);
        ToolkitLog.write(record);
    }

    /**
     * The bundle run dispatching this step, which a waiting step needs; null outside a run. A step
     * that waits, or expects a target, is refused outside a run before anything is sent.
     */
    private static BundleExecution waitingRun(EntityPlayerMP player, ClientStepRoute route) throws CommandException {
        BundleExecution run = Bundles.scheduler().getCurrentExecution();
        if (route.waits() && run == null) {
            refuseOutsideBundle(player, route.step);
        }
        return run;
    }

    /**
     * The refusal's key for a step whose {@code expect} this client cannot answer: a {@code face}
     * with {@code expect}, asked of a client whose hello said a version older than 1.10.0, which does
     * not report what the view faces. Null when the step may be sent. A click or hold reports its
     * target from 1.7.0, so it is never refused here.
     */
    static String expectRefusal(ClientStepRoute route, String helloVersion) {
        if (!InputOptions.FACE.equals(route.step) || route.wait.getExpect().isEmpty()) {
            return null;
        }
        return helloVersion != null && ToolkitChannel.atLeast(helloVersion, ToolkitChannel.VERSION_1_10_0)
                ? null : KEY_EXPECT_NEEDS_NEW_CLIENT;
    }

    private static void refuseOutsideBundle(EntityPlayerMP player, String step) throws CommandException {
        ToolkitLog.error("A client wait needs a bundle (" + step + ")", player.getName());
        throw new CommandException(KEY_WAIT_OUTSIDE_BUNDLE, player.getName());
    }

    /**
     * Resolves {@code expect=} to exactly one loaded entity in the target's dimension, as
     * {@code face} resolves its target: its UUID and its type, which {@link #addExpected} names in
     * the request's record; null without {@code expect}. None and several are refused at once,
     * after the record says so.
     */
    private String[] expectedTarget(MinecraftServer server, EntityPlayerMP player, ClientStepRoute route,
                                    LogRecord record) throws CommandException {
        if (route.wait.getExpect().isEmpty()) {
            return null;
        }
        List<Entity> found = access.loadedTargets(server, player, route.wait.getExpect());
        if (found.size() != 1) {
            refuseTarget(player, record, found.size(),
                    found.isEmpty() ? REASON_NO_TARGET : REASON_AMBIGUOUS_TARGET,
                    found.isEmpty() ? KEY_NO_TARGET : KEY_AMBIGUOUS_TARGET);
        }
        Entity entity = found.get(0);
        ResourceLocation type = EntityList.getKey(entity);
        return new String[] {entity.getUniqueID().toString(),
                type == null ? entity.getClass().getSimpleName() : type.toString()};
    }

    /** Names the expected entity in a request's record; nothing without one. */
    private static void addExpected(LogRecord record, String[] expected) {
        if (expected != null) {
            record.add("expectUuid", expected[0]);
            record.add("expectType", expected[1]);
        }
    }

    /** The wait a request asked for, in its record, so the request says what the bundle will do. */
    private static void addWait(LogRecord record, ClientStepRoute route) {
        if (route.wait.waits()) {
            record.add("wait", route.wait.getWait());
            record.add("waitTicks", route.wait.getWaitTicks());
        }
    }

    /**
     * Inside a run, keeps the step so its answer can be waited on: when it waits now, and for a
     * hold always, so a later {@code client await} can find it. Then parks the run on the answer
     * when the step waits. Outside a run nothing is kept, and the step is exactly the step it was
     * before waits existed.
     */
    private void keepAndWait(MinecraftServer server, BundleExecution run, Outgoing out) {
        WaitCondition wait = keep(server, run, out);
        if (wait != null) {
            run.await(wait, out.route.wait.getWaitTicks());
        }
    }

    /**
     * Inside a run, keeps the step as {@link #keepAndWait} does, and gives the wait on its answer
     * when it waits; null when it does not wait or there is no run. A {@code wait=server} wait takes
     * its time limit from the run that parks on it.
     */
    private WaitCondition keep(final MinecraftServer server, BundleExecution run, Outgoing out) {
        ClientStepRoute route = out.route;
        if (run == null || !route.keptInRun()) {
            return null;
        }
        EntityPlayerMP player = out.target.player;
        ClientReports.sent(run, player.getUniqueID(), player.getName(), out.target.isForwarded(), out.answerKey(),
                out.step, out.requestTick, route.heldInput(), out.expected == null ? null : out.expected[0]);
        if (!route.waits()) {
            return null;
        }
        if (!route.wait.waitsForServer()) {
            return ClientActionWait.forToken(player.getUniqueID(), out.answerKey(), route.wait.getWait(), null);
        }
        java.util.function.Function<UUID, EntityPlayerMP> players = new java.util.function.Function<UUID, EntityPlayerMP>() {
            @Override
            public EntityPlayerMP apply(UUID id) {
                return access.online(server, id);
            }
        };
        if (route.message == ClientStepRoute.Message.PLAYER_ACTION) {
            return ServerSeenWait.forSlot(player.getUniqueID(), out.answerKey(), route.action.getSlot(), players);
        }
        return ServerSeenWait.forRotation(player.getUniqueID(), out.answerKey(), players);
    }

    /**
     * Marks a step a single inbox request sent, so a late refusal is said to whoever asked, with
     * the step named as they wrote it ({@code client for Bob use} for a forwarded step).
     */
    private static void markIfRequest(ICommandSender sender, ClientStepTarget target, String step, long requestTick,
                                      String token) {
        net.minecraft.entity.player.EntityPlayer requester = com.mahghuuuls.agenttesttoolkit.command.Senders.asPlayer(sender);
        InboxClientFailures.markIfRequest(target.player.getUniqueID(), step, requestTick, token,
                requester == null ? null : requester.getUniqueID(),
                target.isForwarded() ? target.player.getName() : null);
    }

    /** The reply to a request, which says how long a waiting step's bundle pauses for the answer. */
    private static String asked(String step, ClientStepRoute route, ClientStepTarget target) {
        String until = route.wait.waitsForServer() ? "done and seen by the server" : route.wait.getWait();
        return "[DevToolkit] Asked " + target.whose() + " client to " + step + "."
                + (route.wait.waits() ? " Waiting up to " + route.wait.getWaitTicks() + " ticks for it to be "
                + until + "." : "");
    }

    /**
     * {@code client [for <player>] await <input> [waitTicks]}: parks the run until the latest hold of
     * that input it started on the target's client ends, judged as a step's own {@code wait=done}.
     * Sends nothing to the client.
     */
    private static void executeAwait(ICommandSender sender, ClientStepTarget target, String[] args)
            throws CommandException {
        EntityPlayerMP player = target.player;
        ClientWaitOptions.Await await = readHoldAwait(args);
        BundleExecution run = Bundles.scheduler().getCurrentExecution();
        if (run == null) {
            refuseOutsideBundle(player, ClientWaitOptions.AWAIT);
        }
        String token = ClientReports.latestHold(run, player.getUniqueID(), await.getInput());
        ClientActionWait wait = token == null ? null : ClientActionWait.forToken(player.getUniqueID(), token,
                ClientWaitDecision.MODE_DONE, await.getInput());
        if (wait == null) {
            ToolkitLog.error("No hold to await", await.getInput() + " (" + player.getName() + ")");
            throw new CommandException("[DevToolkit] No hold of " + await.getInput() + " on " + player.getName()
                    + "'s client was started in this bundle, so there is none to await (only the last "
                    + ClientReports.MAX_STEPS + " steps a bundle sent are remembered).");
        }
        run.await(wait, await.getWaitTicks());
        Replies.send(sender, "[DevToolkit] Waiting up to " + await.getWaitTicks() + " ticks for the hold of "
                + await.getInput() + " to end.");
    }

    /**
     * {@code client [for <player>] await screen [class] [timeoutTicks]}: sends the target's client
     * the screen wait, through the same token and wait as any waiting step, and parks the run until
     * the client answers that a matching screen is open (the class or a subclass; any screen with
     * no class), or that its ticks ran out. Only in a bundle, and only to a 1.13.0 client: the
     * step's own checks refuse the rest at once.
     */
    private void executeScreenAwait(MinecraftServer server, ICommandSender sender, ClientStepTarget target,
                                    String[] words) throws CommandException {
        ClientStepRoute route = readScreenAwait(words);
        executeNewStep(server, sender, target, route, route.screen.toWords(), new ScreenRequestFactory(route.screen));
    }

    /** Which {@code await} the step words are, if any. */
    enum AwaitForm {
        /** Not an {@code await}. */
        NONE,
        /** {@code await screen ...}, the screen wait. */
        SCREEN,
        /** {@code await <use|attack|binding> ...}, the wait on a hold. */
        HOLD
    }

    /**
     * Which {@code await} these step words are: the screen wait is read first, so {@code screen}
     * is never taken for a key binding's name, even when its other words are wrong.
     */
    static AwaitForm awaitForm(String[] args) {
        if (args == null || args.length == 0
                || !ClientWaitOptions.AWAIT.equals(args[0].toLowerCase(java.util.Locale.ROOT))) {
            return AwaitForm.NONE;
        }
        String[] words = args.clone();
        words[0] = ClientWaitOptions.AWAIT;
        return ClientWaitOptions.isScreenAwait(words) ? AwaitForm.SCREEN : AwaitForm.HOLD;
    }

    /** Refuses at once, with a key, what the server already knows would fail. */
    private void refuseIfNeeded(EntityPlayerMP player, ClientRequestGate.Step step) throws CommandException {
        ClientRequestGate.Facts facts = access.facts(player, step.name);
        ClientRequestGate.Refusal refusal = ClientRequestGate.refusal(step, facts);
        if (refusal != null) {
            refuse(player, step, refusal, facts.helloVersion, facts.allowed);
        }
    }

    /**
     * Refuses a turn of a player the server holds in place ({@code devtool hold}): the hold puts the
     * view back at the next tick, and each time it does the server ignores the client until it
     * confirms, so the turn could only be undone or held until it fails. Refused at once instead,
     * own step or forwarded, before it can reach the teleport hold.
     */
    private static void refuseIfHeld(EntityPlayerMP player, String step) throws CommandException {
        if (isTurn(step) && com.mahghuuuls.agenttesttoolkit.hold.Holds.isHeld(player.getUniqueID())) {
            ToolkitLog.error("A held player cannot turn (" + step + ")", player.getName());
            throw new CommandException(
                    HoldSubCommand.heldKey(player), player.getName());
        }
    }

    /** Logs the refusal and fails the command with its key and the arguments its message shows. */
    private static void refuse(EntityPlayerMP player, ClientRequestGate.Step step, ClientRequestGate.Refusal refusal,
                               String helloVersion, Boolean allowed) throws CommandException {
        Object[] arguments = ClientRequestGate.arguments(refusal, player.getName(), helloVersion, step);
        ToolkitLog.error(refusal.message + " (" + step.name + ")",
                arguments[0] + (refusal == ClientRequestGate.Refusal.NOT_ALLOWED && allowed == null
                        ? " (no hello yet)" : ""));
        throw new CommandException(refusal.key, arguments);
    }

    /**
     * The server's record of a request, before anything is sent: the target player, and for a
     * forwarded step who forwarded it.
     */
    private static LogRecord requested(ICommandSender sender, ClientStepTarget target, String step) {
        return requested(sender, target.player, target, step);
    }

    /** The same, for the player as they are now: a held step is sent to the player online then. */
    private static LogRecord requested(ICommandSender sender, EntityPlayerMP player, ClientStepTarget target,
                                       String step) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.CLIENT_ACTION), sender);
        SessionStamp.apply(record);
        record.add("action", "requested");
        record.add("player", player.getName());
        ClientCapabilities.addIdentity(record, player);
        target.addTo(record);
        record.add("step", step);
        return record;
    }

    /** A fresh 32-hex token, which tells one request's answer from every other. */
    static String newToken() {
        StringBuilder out = new StringBuilder(32);
        for (int i = 0; i < 32; i++) {
            out.append(Character.forDigit(RANDOM.nextInt(16), 16));
        }
        return out.toString();
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args) {
        if (args.length == 2 && ClientStepTarget.FOR.equals(args[0].toLowerCase(java.util.Locale.ROOT))) {
            return CommandBase.getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
        }
        if (args.length >= 3 && ClientStepTarget.FOR.equals(args[0].toLowerCase(java.util.Locale.ROOT))) {
            return getTabCompletions(server, sender, java.util.Arrays.copyOfRange(args, 2, args.length));
        }
        if (args.length <= 1) {
            java.util.List<String> steps = new java.util.ArrayList<String>(ClientActionRequest.STEPS);
            steps.add(ClientStepTarget.FOR);
            steps.addAll(PlayerActionOptions.STEPS);
            steps.add(ClientWaitOptions.AWAIT);
            for (String step : InputOptions.STEPS) {
                if (!steps.contains(step)) {
                    steps.add(step);
                }
            }
            for (String step : ScreenOptions.STEPS) {
                if (!steps.contains(step)) {
                    steps.add(step);
                }
            }
            return CommandBase.getListOfStringsMatchingLastWord(args, steps);
        }
        return Collections.emptyList();
    }
}
