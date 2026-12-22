package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.fixture.FixtureLookup;
import com.mahghuuuls.agenttesttoolkit.fixture.FixtureOwnership;
import com.mahghuuuls.agenttesttoolkit.fixture.FixtureOwnership.Decision;
import com.mahghuuuls.agenttesttoolkit.fixture.FixtureRemovals;
import com.mahghuuuls.agenttesttoolkit.fixture.FixtureTags;
import com.mahghuuuls.agenttesttoolkit.inspect.EntityTarget;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.DiagnosticSession;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Names an entity the bundle just made, finds it again, and removes exactly it.
 *
 * <p>The toolkit never spawns. The bundle's own {@code summon} does, and then {@code claim}
 * finds that one entity and stamps it with a tag that says which session owns it and under
 * which handle. From then on {@code ${fixture.<handle>.uuid}} names it, {@code list} says
 * whether it is loaded, unloaded, or gone, and {@code clear} removes it and nothing else.
 *
 * <p>{@code clear} takes a fixture out of the world without a death: no drops, no death events,
 * and {@code removed} is written only once it is gone (REQ-210).
 *
 * <p>Nothing here infers ownership from a name or a type, and nothing trusts the registry over
 * the entity: every action decides by the tag, through {@link FixtureLookup} and
 * {@link FixtureOwnership}. A tag left by an earlier session of the same name can therefore be
 * claimed again under its handle, or released, and an entity that merely looks like a fixture,
 * or belongs to another session, is left alone and the refusal is written down.
 *
 * <p>A handle is never moved to an entity with another UUID here either. When a copy of a
 * fixture's tag turns up on another entity, {@code claim} refuses with both entities named,
 * {@code list} says {@code mismatch}, {@code clear} refuses, and {@code release} forgets the
 * handle without touching either entity, so the agent can claim the one it means.
 */
public final class FixtureSubCommand implements SubCommand {

    private static final String ALL = "all";
    private static final List<String> ACTIONS = Arrays.asList("claim", "list", "clear", "release");

    @Override
    public String getName() {
        return "fixture";
    }

    @Override
    public String getDescription() {
        return "Claim, list, release, and remove entities the session owns";
    }

    @Override
    public String getUsage() {
        return "fixture <claim <handle> <selector|uuid|entityId> | list | clear <handle|all> [strict] | release <handle|all>>";
    }

    @Override
    public boolean requiresPlayer() {
        return false;
    }

    @Override
    public LineNeeds needs(String[] args) {
        LineNeeds needs = WordCheck.of(args, () -> checkWords(args)).needsSession();
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (args.length < 2 || ALL.equalsIgnoreCase(args[1]) && !"claim".equals(action)) {
            return "release".equals(action) ? needs.mayForgetAll() : needs.mayFindAll();
        }
        if ("claim".equals(action)) {
            return needs.claims(args[1]);
        }
        return "release".equals(action) ? needs.usesFixture(args[1]).mayForget(args[1]) 
                : needs.usesFixture(args[1]).mayFind(args[1]);
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        if (args.length == 0) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        DiagnosticSession session = ToolkitState.getActiveSession();
        if (session == null) {
            throw new CommandException("[DevToolkit] No active session. Fixtures belong to a session: run "
                    + com.mahghuuuls.agenttesttoolkit.command.StatePlaceholderSource.SESSION_START + " first.");
        }
        checkWords(args);
        String action = args[0].toLowerCase(Locale.ROOT);
        if ("claim".equals(action)) {
            claim(server, sender, session, args);
        } else if ("list".equals(action)) {
            list(server, sender, session);
        } else if ("clear".equals(action)) {
            clear(server, sender, session, args);
        } else {
            release(server, sender, session, args);
        }
    }

    private void checkWords(String[] args) throws CommandException {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (!ACTIONS.contains(action)) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        if ("claim".equals(action)) {
            if (args.length < 3) {
                throw new WrongUsageException("/devtool fixture claim <handle> <selector|uuid|entityId>");
            }
            if (!FixtureTags.isHandleSafe(args[1])) {
                throw new CommandException("[DevToolkit] A handle uses only letters, digits, _ and -: " + args[1]);
            }
        }
        if ("clear".equals(action) && (args.length < 2 || (args.length > 2 && !isStrict(args)))) {
            throw new WrongUsageException("/devtool fixture clear <handle|all> [strict]");
        }
        if ("release".equals(action) && args.length < 2) {
            throw new WrongUsageException("/devtool fixture release <handle|all>");
        }
    }

    private static boolean isStrict(String[] args) {
        return args.length == 3 && STRICT.equals(args[2].toLowerCase(Locale.ROOT));
    }

    private void claim(MinecraftServer server, ICommandSender sender, DiagnosticSession session,
                       String[] args) throws CommandException {
        String handle = args[1];
        Entity entity = EntityTarget.requireExactlyOne(server, sender, args[2]);
        if (entity instanceof EntityPlayer) {
            throw new CommandException("[DevToolkit] A player cannot be a fixture.");
        }

        FixtureLookup lookup = new FixtureLookup(server, session.getName());
        String uuid = entity.getUniqueID().toString();
        // Read from the cache entry as it stands, before any lookup refills it.
        FixtureOwnership.Cached cached = lookup.cachedState(handle);
        FixtureOwnership.Decision decision = FixtureOwnership.decide(session.getName(), handle, uuid,
                entity.getTags(), cached, ToolkitState.getFixtures(), lookup.otherCarrier(handle, entity));
        switch (decision.kind) {
            case COPIED_TAG:
                refuseCopiedTag(server, sender, session, lookup, handle, entity, decision);
                return;
            case OTHER_HANDLE:
                ToolkitLog.error("Entity is already a fixture of this session", decision.field(Decision.OTHER_HANDLE));
                throw new CommandException("[DevToolkit] That entity is already claimed as "
                        + decision.field(Decision.OTHER_HANDLE) + ". Claim it under that handle, or release it first.");
            case HANDLE_TAKEN:
                // Refused rather than replaced. Two entities under one handle would make the
                // placeholder ambiguous and a later clear a coin flip.
                ToolkitLog.error("Fixture handle already claimed", handle + " = " + decision.field(Decision.UUID));
                throw new CommandException("[DevToolkit] Handle " + handle + " already belongs to "
                        + decision.field(Decision.UUID) + " in this session.");
            case ALREADY_CLAIMED:
                ToolkitLog.error("Fixture handle already claimed", handle);
                throw new CommandException("[DevToolkit] Handle already claimed in this session: " + handle);
            case CLAIM:
            case ADOPT:
                break;
            default:
                // INVALID_HANDLE: the handle was checked above, so this is never reached.
                throw new CommandException("[DevToolkit] A handle uses only letters, digits, _ and -: " + handle);
        }

        boolean adopted = decision.kind == FixtureOwnership.Kind.ADOPT;
        String tag = decision.field(Decision.TAG);
        if (!adopted && !entity.addTag(tag)) {
            throw new CommandException("[DevToolkit] The entity already carries 1024 tags; cannot claim it.");
        }
        ToolkitState.putFixture(handle, uuid);
        FixtureLookup.remember(entity);

        LogRecord record = begin(sender, "claim", handle);
        record.add("uuid", uuid);
        record.add("entityId", entity.getEntityId());
        ResourceLocation type = EntityList.getKey(entity);
        record.add("entity", type == null ? null : type.toString());
        record.add("tag", tag);
        if (adopted) {
            record.add("adopted", true);
        }
        record.add("dimension", entity.dimension);
        record.addEntityPos("pos", entity.posX, entity.posY, entity.posZ);
        ToolkitLog.write(record);

        Replies.send(sender, "[DevToolkit] " + (adopted ? "Adopted '" : "Claimed '")
                + handle + "' = " + uuid + " (" + (type == null ? "unknown" : type.toString()) + "), tag "
                + tag + ".");
    }

    /**
     * Refuses a claim that met a copy of a fixture's tag: writes the refusal, naming the cached
     * fixture and the carrier of the copy, and an {@code ERROR}, then fails the command. Nothing
     * is tagged, and the handle keeps naming the cached entity.
     */
    private static void refuseCopiedTag(MinecraftServer server, ICommandSender sender, DiagnosticSession session,
                                        FixtureLookup lookup, String handle, Entity claimed,
                                        FixtureOwnership.Decision decision) throws CommandException {
        String tag = decision.field(Decision.TAG);
        String cachedUuid = decision.field(Decision.CACHED_UUID);
        String carrierUuid = decision.field(Decision.CARRIER_UUID);
        String copiedHandle = FixtureTags.handleOf(tag, session.getName());
        FixtureOwnership.Cached cachedState = lookup.cachedState(copiedHandle);
        Entity carrier = carrierUuid.equals(claimed.getUniqueID().toString()) ? claimed
                : server.getEntityFromUuid(java.util.UUID.fromString(carrierUuid));

        LogRecord record = begin(sender, "claim", handle);
        record.add("uuid", claimed.getUniqueID().toString());
        record.add("outcome", "refused");
        record.add("reason", "copiedTag");
        record.add("tag", tag);
        record.add("cachedHandle", copiedHandle);
        record.add("cachedUuid", cachedUuid);
        record.add("cachedState", cachedState.recordName());
        ToolkitState.FixturePlace place = ToolkitState.getFixturePlace(cachedUuid);
        if (place != null) {
            record.add("cachedDimension", place.dimension);
            record.addBlockPos("cachedLast", place.x, place.y, place.z);
        }
        record.add("carrierUuid", carrierUuid);
        if (carrier != null) {
            ResourceLocation type = EntityList.getKey(carrier);
            record.add("carrierEntity", type == null ? null : type.toString());
            record.add("carrierDimension", carrier.dimension);
            record.addEntityPos("carrierPos", carrier.posX, carrier.posY, carrier.posZ);
        }
        ToolkitLog.write(record);
        String found = "cachedHandle=" + copiedHandle + " cachedUuid=" + cachedUuid + " carrierUuid=" + carrierUuid;
        if (carrier == claimed && !claimed.isEntityAlive()) {
            // A dying carrier counts as no carrier, so no step about the carriers would reach its
            // tag, and it could not keep a handle anyway.
            ToolkitLog.error("Fixture tag copied onto another entity", found + "; the claimed entity is dying");
            throw new CommandException("[DevToolkit] " + carrierUuid + " carries a copy of the tag of handle "
                    + copiedHandle + ", which names " + cachedUuid + ", and it is dying: claim a living entity.");
        }
        // The way out goes into the log too, so an agent reading only the log or an inbox answer has it.
        List<String> steps = FixtureOwnership.copiedTagSteps(handle, copiedHandle, cachedUuid, tag,
                lookup.livingCarrierUuids(copiedHandle));
        ToolkitLog.error("Fixture tag copied onto another entity", found + "; to claim, in order: "
                + String.join("; ", steps));
        throw new CommandException(copiedTagMessage(copiedHandle, cachedUuid, carrierUuid, steps));
    }

    /**
     * The refusal's message: what was found, then the steps that let the claim succeed in the
     * state found, as {@link FixtureOwnership#copiedTagSteps} gives them.
     */
    static String copiedTagMessage(String copiedHandle, String cachedUuid, String carrierUuid, List<String> steps) {
        return "[DevToolkit] " + carrierUuid + " carries a copy of the tag of handle " + copiedHandle
                + ", which names " + cachedUuid + ". To claim, in order: " + String.join("; ", steps) + ".";
    }

    private void list(MinecraftServer server, ICommandSender sender, DiagnosticSession session) {
        FixtureLookup lookup = new FixtureLookup(server, session.getName());
        List<String> handles = lookup.handles();
        if (handles.isEmpty()) {
            LogRecord record = begin(sender, "list", null);
            record.add("fixtures", 0);
            ToolkitLog.write(record);
            Replies.send(sender, "[DevToolkit] No fixtures claimed in this session.");
            return;
        }
        List<String> summary = new ArrayList<String>();
        for (String handle : handles) {
            FixtureLookup.Found found = lookup.resolve(handle);
            if (found == null) {
                continue;
            }
            LogRecord record = begin(sender, "list", handle);
            record.add("fixtures", handles.size());
            record.add("uuid", found.uuid);
            record.add("state", found.state.recordName());
            record.add("carriers", found.carriers);
            addCarrier(record, found);
            ToolkitState.FixturePlace place = ToolkitState.getFixturePlace(found.uuid);
            if (place != null) {
                record.add("dimension", place.dimension);
                record.addBlockPos("last", place.x, place.y, place.z);
            }
            ToolkitLog.write(record);
            summary.add(handle + "=" + found.state.recordName());
        }
        Replies.send(sender, "[DevToolkit] " + summary.size()
                + " fixture(s): " + String.join(", ", summary) + ".");
    }

    private void clear(MinecraftServer server, ICommandSender sender, DiagnosticSession session,
                       String[] args) throws CommandException {
        boolean strict = isStrict(args);
        FixtureLookup lookup = new FixtureLookup(server, session.getName());
        List<String> handles = handlesFor(lookup, args[1]);

        int removed = 0;
        int refused = 0;
        int missing = 0;
        for (String handle : handles) {
            FixtureLookup.Found found = lookup.resolve(handle);
            if (found == null) {
                continue;
            }
            String uuid = found.uuid;
            Entity entity = found.entity;
            LogRecord record = begin(sender, "clear", handle);
            record.add("uuid", uuid);
            if (found.state == FixtureLookup.State.DUPLICATE) {
                // Two living entities carry one handle's tag. Both are this session's, but
                // removing one and calling the handle cleared would leave the other behind.
                record.add("outcome", "refused");
                record.add("reason", "duplicate");
                record.add("carriers", found.carriers);
                ToolkitLog.write(record);
                refused++;
                continue;
            }
            if (found.state == FixtureLookup.State.MISMATCH) {
                // Another entity carries the tag. Removing either could remove the wrong one;
                // release forgets the handle and untags both, so the agent can claim the one it
                // means.
                record.add("outcome", "refused");
                record.add("reason", "mismatch");
                addCarrier(record, found);
                ToolkitLog.write(record);
                refused++;
                continue;
            }
            if (found.state == FixtureLookup.State.REMOVING) {
                // Already dying and leaving the world; nothing left to remove, and not counted
                // as a removal, so one UUID never gets two removed records.
                record.add("state", found.state.recordName());
                record.add("outcome", "alreadyRemoving");
                ToolkitLog.write(record);
                ToolkitState.clearFixture(handle);
                continue;
            }
            if (entity == null) {
                // Not among loaded entities. Said as unloaded or absent, never as removed,
                // and the handle is kept so a later list can still find it.
                record.add("state", found.state.recordName());
                record.add("outcome", "notLoaded");
                ToolkitLog.write(record);
                missing++;
                continue;
            }
            String expectedTag = FixtureTags.tag(session.getName(), handle);
            if (!entity.getTags().contains(expectedTag)) {
                // The registry says this is ours; the entity does not. The entity wins.
                record.add("outcome", "refused");
                record.add("reason", "notOwned");
                record.add("tags", String.join(",", entity.getTags()));
                ToolkitLog.write(record);
                refused++;
                continue;
            }
            record.add("entityId", entity.getEntityId());
            ResourceLocation type = EntityList.getKey(entity);
            record.add("entity", type == null ? null : type.toString());
            record.addEntityPos("pos", entity.posX, entity.posY, entity.posZ);
            // Removed without a death; the record, with its outcome, is written once the entity
            // is gone, at the end of the next tick (REQ-210).
            FixtureRemovals.remove(server, entity, handle, record);
            removed++;
        }
        Replies.send(sender, "[DevToolkit] Fixtures: " + removed + " removal(s) scheduled, "
                + refused + " refused, " + missing + " not loaded.");
        // After the records this command writes now, its not-loaded ones among them, so the log
        // says which fixture was out of reach; a removal's own record follows a tick later, once
        // the removal is confirmed, as without strict.
        failIfStrict(strict, missing, handles.size());
    }

    /** {@code fixture clear}'s last word that makes a fixture it cannot reach a failure. */
    static final String STRICT = "strict";
    /** A strict clear found a fixture not loaded; its handle is kept. */
    public static final String KEY_NOT_LOADED = "devtool.fixture.notLoaded";

    /** The failure key of a clear: a strict one that left any fixture not loaded fails; else none. */
    static String strictFailure(boolean strict, int notLoaded) {
        return strict && notLoaded > 0 ? KEY_NOT_LOADED : null;
    }

    /**
     * Fails a strict clear that left any fixture not loaded, as a key, so a bundle with
     * {@code stopOnFailure} stops before it acts on a world that may still hold the fixture.
     */
    static void failIfStrict(boolean strict, int notLoaded, int total) throws CommandException {
        String failure = strictFailure(strict, notLoaded);
        if (failure != null) {
            ToolkitLog.error("Strict fixture clear left fixtures not loaded", notLoaded + " of " + total);
            throw new CommandException(failure, notLoaded);
        }
    }

    private void release(MinecraftServer server, ICommandSender sender, DiagnosticSession session,
                         String[] args) throws CommandException {
        FixtureLookup lookup = new FixtureLookup(server, session.getName());
        List<String> handles = handlesFor(lookup, args[1]);

        int released = 0;
        int forgotten = 0;
        int refused = 0;
        int missing = 0;
        for (String handle : handles) {
            FixtureLookup.Found found = lookup.resolve(handle);
            if (found == null) {
                continue;
            }
            LogRecord record = begin(sender, "release", handle);
            record.add("uuid", found.uuid);
            String tag = FixtureTags.tag(session.getName(), handle);
            if (found.state == FixtureLookup.State.DUPLICATE) {
                record.add("outcome", "refused");
                record.add("reason", "duplicate");
                record.add("carriers", found.carriers);
                ToolkitLog.write(record);
                refused++;
                continue;
            }
            if (found.state == FixtureLookup.State.MISMATCH) {
                // Forgets the handle and takes this handle's tag off every loaded entity that
                // carries it, the copy and the cached fixture alike, removing none of them. With
                // no tag left on a loaded entity, nothing brings the handle back, so the agent
                // claims the entity it means afresh.
                int untagged = untagAll(lookup, handle, tag);
                ToolkitState.removeFixture(handle);
                record.add("outcome", "forgotten");
                addCarrier(record, found);
                record.add("untagged", untagged);
                ToolkitLog.write(record);
                forgotten++;
                continue;
            }
            if (found.entity != null && !found.entity.getTags().contains(tag)) {
                // Loaded, but the entity no longer says it is ours. The entity wins.
                record.add("outcome", "refused");
                record.add("reason", "notOwned");
                record.add("tags", String.join(",", found.entity.getTags()));
                ToolkitLog.write(record);
                refused++;
                continue;
            }
            if (found.entity == null) {
                // The tag is the only thing a release changes, and it can be reached only on a
                // loaded entity.
                record.add("state", found.state.recordName());
                record.add("outcome", "notLoaded");
                ToolkitLog.write(record);
                missing++;
                continue;
            }
            found.entity.removeTag(tag);
            ToolkitState.removeFixture(handle);
            record.add("entityId", found.entity.getEntityId());
            record.add("outcome", "released");
            ToolkitLog.write(record);
            released++;
        }
        Replies.send(sender, "[DevToolkit] Fixtures: " + released + " released, "
                + (forgotten > 0 ? forgotten + " forgotten, " : "") + refused + " refused, " + missing + " not loaded.");
    }

    /** Takes {@code tag} off every loaded entity that carries it; returns how many carried it. */
    private static int untagAll(FixtureLookup lookup, String handle, String tag) {
        List<Entity> carriers = lookup.scan().get(handle);
        int untagged = 0;
        if (carriers != null) {
            for (Entity carrier : carriers) {
                if (carrier.removeTag(tag)) {
                    untagged++;
                }
            }
        }
        return untagged;
    }

    /** For a mismatch: the UUID of the entity that carries the tag but is not the fixture. */
    private static void addCarrier(LogRecord record, FixtureLookup.Found found) {
        if (found.carrier != null) {
            record.add("carrierUuid", found.carrier.getUniqueID().toString());
        }
    }

    /** One handle, or every handle the cache or a loaded entity knows; an unknown handle fails. */
    private static List<String> handlesFor(FixtureLookup lookup, String which) throws CommandException {
        if (ALL.equalsIgnoreCase(which)) {
            return lookup.handles();
        }
        if (lookup.resolve(which) == null) {
            throw new CommandException("[DevToolkit] No fixture claimed under handle " + which + ".");
        }
        return Collections.singletonList(which);
    }

    private static LogRecord begin(ICommandSender sender, String action, String handle) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.FIXTURE), sender);
        SessionStamp.apply(record);
        record.add("action", action);
        record.add("handle", handle);
        return record;
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender,
                                          String[] args) {
        if (args.length <= 1) {
            return CommandBase.getListOfStringsMatchingLastWord(args, ACTIONS);
        }
        if (args.length == 3 && "clear".equalsIgnoreCase(args[0])) {
            return CommandBase.getListOfStringsMatchingLastWord(args, STRICT);
        }
        if (args.length == 2 && ("clear".equalsIgnoreCase(args[0]) || "release".equalsIgnoreCase(args[0]))) {
            List<String> options = new ArrayList<String>(ToolkitState.getFixtures().keySet());
            options.add("all");
            return CommandBase.getListOfStringsMatchingLastWord(args, options);
        }
        return Collections.emptyList();
    }
}
