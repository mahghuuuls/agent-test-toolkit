package com.mahghuuuls.agenttesttoolkit.fixture;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Decides what {@code fixture claim} may do with one entity, from the tag alone.
 *
 * <p>Before 1.4.0 claim trusted the tag on the entity while clear trusted the in-memory
 * registry, which a session stop empties. An entity tagged by an earlier session of the same
 * name could then be neither claimed nor cleared. Here the tag decides, and the registry is
 * only consulted as the cache of what this session already holds.
 *
 * <p>The tag decides who may hold a handle, the cache decides which entity it is: a handle is
 * never moved to an entity with another UUID on its own. A mod that copies an entity's NBT onto a
 * replacement copies the tag too, and following that copy would let a later {@code clear} remove
 * the replacement instead of the fixture. So a claim adopts a carrier only when it is the cached
 * entity or nothing is cached, and another carrier of a cached handle's tag is named as a copy.
 *
 * <p>Pure: the caller looks at the world and hands over plain facts, so every case is a unit
 * test (rule 16).
 */
public final class FixtureOwnership {

    /** What the cache knows about the requested handle, as the caller found it in the world. */
    public enum Cached {
        /** No cache entry for the handle. */
        NONE,
        /** The cached entity is loaded and carries the handle's tag. */
        CONFIRMED,
        /** The cached entity is not loaded, so its tag cannot be checked. */
        UNLOADED,
        /** The cached entity is loaded without the tag, or is gone from a loaded place. */
        STALE;

        /** The name a record gives this state. */
        public String recordName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Kind {
        /** Add the tag and cache the handle. */
        CLAIM,
        /** The entity already carries this handle's tag; cache it without changing the entity. */
        ADOPT,
        INVALID_HANDLE,
        /** The entity already carries another handle of this session, named in {@code otherHandle}. */
        OTHER_HANDLE,
        /** The handle already belongs to another entity, whose UUID is {@code uuid}. */
        HANDLE_TAKEN,
        /** The handle is already claimed for this very entity. */
        ALREADY_CLAIMED,
        /**
         * An entity other than the cached one carries a cached handle's tag: a copy. The fields
         * name the {@code tag}, the {@code cachedUuid} and the {@code carrierUuid}.
         */
        COPIED_TAG
    }

    /** The decision and the fields that name what it is about, in the order a record writes them. */
    public static final class Decision {
        /** The requested handle, on {@link Kind#INVALID_HANDLE}. */
        public static final String HANDLE = "handle";
        /** The handle the entity already carries, on {@link Kind#OTHER_HANDLE}. */
        public static final String OTHER_HANDLE = "otherHandle";
        /** The UUID the handle already names, on {@link Kind#HANDLE_TAKEN} and {@link Kind#ALREADY_CLAIMED}. */
        public static final String UUID = "uuid";
        /** The toolkit tag in question, on {@link Kind#CLAIM}, {@link Kind#ADOPT} and {@link Kind#COPIED_TAG}. */
        public static final String TAG = "tag";
        /** The UUID the cache holds for the copied tag's handle, on {@link Kind#COPIED_TAG}. */
        public static final String CACHED_UUID = "cachedUuid";
        /** The entity that carries the copied tag, on {@link Kind#COPIED_TAG}. */
        public static final String CARRIER_UUID = "carrierUuid";

        public final Kind kind;
        public final Map<String, String> fields;

        private Decision(Kind kind, String... keysAndValues) {
            this.kind = kind;
            Map<String, String> map = new LinkedHashMap<String, String>();
            for (int i = 0; i + 1 < keysAndValues.length; i += 2) {
                map.put(keysAndValues[i], keysAndValues[i + 1]);
            }
            this.fields = Collections.unmodifiableMap(map);
        }

        /** One field, or null. */
        public String field(String key) {
            return fields.get(key);
        }
    }

    private FixtureOwnership() {
    }

    /**
     * What the cache entry for a handle is worth, from facts about that entry alone, read
     * before anything refills the cache.
     *
     * @param found the cached UUID names a loaded entity
     * @param tagged that entity carries the handle's tag
     * @param dead that entity is dead and about to leave the world
     * @param placeKnown a last place is recorded for the cached UUID
     * @param placeLoaded that last place is in a loaded chunk
     */
    public static Cached cachedFrom(boolean found, boolean tagged, boolean dead,
                                    boolean placeKnown, boolean placeLoaded) {
        if (found) {
            // A dead fixture is on its way out; its handle is free for the next claim.
            return tagged && !dead ? Cached.CONFIRMED : Cached.STALE;
        }
        // Not loaded: kept, because its tag cannot be checked. No recorded place counts as
        // unloaded too; every path that fills the cache also records a place.
        return placeKnown && placeLoaded ? Cached.STALE : Cached.UNLOADED;
    }

    /**
     * @param sessionName the active session
     * @param handle the requested handle
     * @param entityUuid the entity to claim
     * @param entityTags that entity's tags
     * @param cached what the cache holds for the requested handle
     * @param cache every cached handle of the session and its UUID
     * @param otherTagged the UUID of another living loaded entity carrying the requested handle's
     *                    tag, or null
     */
    public static Decision decide(String sessionName, String handle, String entityUuid,
                                  Collection<String> entityTags, Cached cached, Map<String, String> cache,
                                  String otherTagged) {
        if (!FixtureTags.isHandleSafe(handle)) {
            return new Decision(Kind.INVALID_HANDLE, Decision.HANDLE, handle);
        }
        String wanted = FixtureTags.tag(sessionName, handle);
        boolean carriesWanted = false;
        String otherHandle = null;
        for (String tag : entityTags) {
            String existing = FixtureTags.handleOf(tag, sessionName);
            if (existing == null) {
                continue;
            }
            String existingUuid = cache.get(existing);
            if (existingUuid != null && !existingUuid.equals(entityUuid)) {
                // A tag of a handle the session holds for another entity: a copy, whichever
                // handle is asked for. Adopting it, or naming it only as another handle, would
                // hide that two entities now say they are one fixture. But when the handle asked
                // for belongs to another entity, no step about the copy could make this claim
                // succeed, so that is said first.
                String taker = existing.equals(handle) ? null
                        : takenBy(entityUuid, cached, cache.get(handle), otherTagged);
                if (taker != null) {
                    return new Decision(Kind.HANDLE_TAKEN, Decision.UUID, taker);
                }
                return copiedTag(tag, existingUuid, entityUuid);
            }
            if (existing.equals(handle)) {
                carriesWanted = true;
            } else if (otherHandle == null) {
                otherHandle = existing;
            }
        }
        if (otherHandle != null) {
            // One entity, one handle. Two handles on one entity would let a clear of one
            // leave the other reporting an absence it caused itself.
            return new Decision(Kind.OTHER_HANDLE, Decision.OTHER_HANDLE, otherHandle);
        }
        String cachedUuid = cache.get(handle);
        if (otherTagged != null && cachedUuid != null && !otherTagged.equals(cachedUuid)
                && !otherTagged.equals(entityUuid)) {
            // The requested handle's tag is on an entity the cache does not name: the same copy,
            // seen while claiming a third entity.
            return copiedTag(wanted, cachedUuid, otherTagged);
        }
        boolean cachedIsThis = entityUuid.equals(cachedUuid);
        if ((cached == Cached.CONFIRMED || cached == Cached.UNLOADED) && !cachedIsThis) {
            // An unloaded fixture keeps its handle: its tag cannot be checked, so it is not
            // given away.
            return new Decision(Kind.HANDLE_TAKEN, Decision.UUID, cachedUuid);
        }
        if (cached == Cached.CONFIRMED) {
            return new Decision(Kind.ALREADY_CLAIMED, Decision.UUID, entityUuid);
        }
        if (otherTagged != null && !otherTagged.equals(entityUuid)) {
            return new Decision(Kind.HANDLE_TAKEN, Decision.UUID, otherTagged);
        }
        return new Decision(carriesWanted ? Kind.ADOPT : Kind.CLAIM, Decision.TAG, wanted);
    }

    /**
     * The entity that holds the requested handle, so that this entity cannot take it, or null: a
     * cached entity that is confirmed or unloaded, or with nothing cached another living carrier
     * of its tag, as the later rules of {@link #decide} judge them.
     */
    private static String takenBy(String entityUuid, Cached cached, String cachedUuid, String otherTagged) {
        if (cachedUuid != null && !cachedUuid.equals(entityUuid)
                && (cached == Cached.CONFIRMED || cached == Cached.UNLOADED)) {
            return cachedUuid;
        }
        if (cachedUuid == null && otherTagged != null && !otherTagged.equals(entityUuid)) {
            return otherTagged;
        }
        return null;
    }

    private static Decision copiedTag(String tag, String cachedUuid, String carrierUuid) {
        return new Decision(Kind.COPIED_TAG, Decision.TAG, tag, Decision.CACHED_UUID, cachedUuid,
                Decision.CARRIER_UUID, carrierUuid);
    }

    /**
     * The steps that let a claim refused for a copied tag succeed, in the state found, each a
     * command to run in order; the last is the refused claim, made again.
     *
     * <p>A release of the copied handle frees it only when one living carrier of its tag is left
     * ({@link FixtureLookup#isDuplicate}). A claim under another handle needs the copied handle
     * freed of no one: taking the tag off every carrier but the cached entity is enough, and the
     * cached fixture keeps its handle. A claim under the copied handle needs that handle free,
     * which a release does once one carrier is left: the cached entity when it carries the tag
     * (released), otherwise one copy (forgotten as a mismatch). Taking the tag off the others first
     * is what makes that release work.
     *
     * @param requestedHandle the handle the claim asked for
     * @param copiedHandle    the handle whose tag was copied
     * @param cachedUuid      the entity the copied handle names
     * @param tag             the copied handle's tag
     * @param livingCarriers  the living loaded carriers of that tag, as the lookup counts them
     */
    public static List<String> copiedTagSteps(String requestedHandle, String copiedHandle, String cachedUuid,
                                              String tag, List<String> livingCarriers) {
        List<String> steps = new ArrayList<String>();
        boolean underCopied = copiedHandle.equals(requestedHandle);
        String kept = null;
        if (underCopied && !livingCarriers.isEmpty()) {
            kept = livingCarriers.contains(cachedUuid) ? cachedUuid : livingCarriers.get(0);
        }
        // Under the copied handle, carriers come off until a release of it is no longer refused as
        // a duplicate; under another handle, every carrier but the cached entity comes off.
        int left = livingCarriers.size();
        for (String carrier : livingCarriers) {
            if (carrier.equals(underCopied ? kept : cachedUuid)) {
                continue;
            }
            if (underCopied && !FixtureLookup.isDuplicate(left)) {
                break;
            }
            steps.add("scoreboard players tag " + carrier + " remove " + tag);
            left--;
        }
        if (underCopied) {
            steps.add("devtool fixture release " + copiedHandle);
        }
        steps.add("the claim again");
        return steps;
    }
}
