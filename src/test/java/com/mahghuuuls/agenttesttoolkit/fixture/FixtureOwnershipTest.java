package com.mahghuuuls.agenttesttoolkit.fixture;

import com.mahghuuuls.agenttesttoolkit.fixture.FixtureOwnership.Cached;
import com.mahghuuuls.agenttesttoolkit.fixture.FixtureOwnership.Decision;
import com.mahghuuuls.agenttesttoolkit.fixture.FixtureOwnership.Kind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What {@code fixture claim} may do, decided by the tag, with the cache naming which entity a
 * handle is: a carrier is adopted only when it is the cached entity or nothing is cached, and a
 * cached handle's tag on another entity is a copy, refused with both UUIDs.
 */
class FixtureOwnershipTest {

    private static final String PIG = "11111111-1111-1111-1111-111111111111";
    private static final String COW = "22222222-2222-2222-2222-222222222222";
    private static final String COPY = "33333333-3333-3333-3333-333333333333";

    private static List<String> tags(String... tags) {
        return Arrays.asList(tags);
    }

    /** A decision with at most the requested handle cached. */
    private static Decision decide(String session, String handle, String uuid, List<String> tags,
                                   Cached cached, String cachedUuid, String other) {
        Map<String, String> cache = new HashMap<String, String>();
        if (cachedUuid != null) {
            cache.put(handle, cachedUuid);
        }
        return FixtureOwnership.decide(session, handle, uuid, tags, cached, cache, other);
    }

    @Test
    @DisplayName("an untagged entity with a free handle is claimed under the handle's tag")
    void claim() {
        Decision d = decide("s", "a", PIG, Collections.<String>emptyList(), Cached.NONE, null, null);
        assertEquals(Kind.CLAIM, d.kind);
        assertEquals("devtool.fx.s.a", d.field(Decision.TAG));
    }

    @Test
    @DisplayName("the intake reproduction: a tag left by an earlier session of the same name is adopted")
    void adoptAfterSessionStop() {
        // Session s claimed the pig as a, then stopped, emptying the cache. A new session s
        // claims it again under a: the tag decides, so it is taken back.
        Decision d = decide("s", "a", PIG, tags("devtool.fx.s.a"), Cached.NONE, null, null);
        assertEquals(Kind.ADOPT, d.kind);
    }

    @Test
    @DisplayName("changed: the tag on an entity other than a stale cached one is a copy, no longer adopted")
    void staleCacheNoLongerAdopts() {
        Decision d = decide("s", "a", PIG, tags("devtool.fx.s.a"), Cached.STALE, COW, null);
        assertEquals(Kind.COPIED_TAG, d.kind);
        assertEquals(COW, d.field(Decision.CACHED_UUID));
        assertEquals(PIG, d.field(Decision.CARRIER_UUID));
    }

    @Test
    @DisplayName("a stale cache entry does not block a fresh claim of an untagged entity")
    void staleCacheAllowsFreshClaim() {
        assertEquals(Kind.CLAIM,
                decide("s", "a", PIG, Collections.<String>emptyList(), Cached.STALE, COW, null).kind);
    }

    @Test
    @DisplayName("an entity carrying another handle of this session is refused, naming that handle")
    void otherHandle() {
        Decision d = decide("s", "b", PIG, tags("devtool.fx.s.a"), Cached.NONE, null, null);
        assertEquals(Kind.OTHER_HANDLE, d.kind);
        assertEquals("a", d.field(Decision.OTHER_HANDLE));
    }

    @Test
    @DisplayName("a handle held by another loaded entity is refused, naming that entity")
    void handleOnOtherEntity() {
        Decision d = decide("s", "a", PIG, Collections.<String>emptyList(), Cached.NONE, null, COW);
        assertEquals(Kind.HANDLE_TAKEN, d.kind);
        assertEquals(COW, d.field(Decision.UUID));
    }

    @Test
    @DisplayName("a confirmed or unloaded fixture keeps its handle")
    void handleTakenByCache() {
        assertEquals(Kind.HANDLE_TAKEN,
                decide("s", "a", PIG, Collections.<String>emptyList(), Cached.CONFIRMED, COW, null).kind);
        assertEquals(Kind.HANDLE_TAKEN,
                decide("s", "a", PIG, Collections.<String>emptyList(), Cached.UNLOADED, COW, null).kind);
    }

    @Test
    @DisplayName("claiming the same entity under its own handle twice is refused as a duplicate")
    void duplicate() {
        assertEquals(Kind.ALREADY_CLAIMED,
                decide("s", "a", PIG, tags("devtool.fx.s.a"), Cached.CONFIRMED, PIG, null).kind);
    }

    @Test
    @DisplayName("tags of another session, even one sharing a prefix, are ignored")
    void foreignSessions() {
        assertEquals(Kind.CLAIM,
                decide("a", "h", PIG, tags("devtool.fx.a_b.h", "devtool.fx.ab.h", "devtool.fx.a.b.h"),
                        Cached.NONE, null, null).kind);
    }

    @Test
    @DisplayName("a handle with a dot is refused")
    void dottedHandle() {
        assertEquals(Kind.INVALID_HANDLE,
                decide("s", "my.pig", PIG, Collections.<String>emptyList(), Cached.NONE, null, null).kind);
    }

    @Test
    @DisplayName("an entity carrying two handles of this session is refused, naming one of them")
    void twoOwnHandles() {
        Decision d = decide("s", "c", PIG, tags("devtool.fx.s.a", "devtool.fx.s.b"), Cached.NONE, null, null);
        assertEquals(Kind.OTHER_HANDLE, d.kind);
    }

    @Test
    @DisplayName("an unloaded cache entry for this very entity does not block claiming it")
    void unloadedEntryForThisEntity() {
        assertEquals(Kind.ADOPT,
                decide("s", "a", PIG, tags("devtool.fx.s.a"), Cached.UNLOADED, PIG, null).kind);
    }

    // --- The cache entry, read before any refill (review S1) -------------------------------

    @Test
    @DisplayName("a loaded, tagged, living cached entity confirms the handle")
    void cachedConfirmed() {
        assertEquals(Cached.CONFIRMED, FixtureOwnership.cachedFrom(true, true, false, true, true));
    }

    @Test
    @DisplayName("a cached entity that lost its tag, or is dying, frees the handle")
    void cachedStaleWhenUntaggedOrDead() {
        assertEquals(Cached.STALE, FixtureOwnership.cachedFrom(true, false, false, true, true));
        assertEquals(Cached.STALE, FixtureOwnership.cachedFrom(true, true, true, true, true));
    }

    @Test
    @DisplayName("a cached entity gone from a loaded place is stale; one in an unloaded place keeps the handle")
    void cachedByPlace() {
        assertEquals(Cached.STALE, FixtureOwnership.cachedFrom(false, false, false, true, true));
        assertEquals(Cached.UNLOADED, FixtureOwnership.cachedFrom(false, false, false, true, false));
        assertEquals(Cached.UNLOADED, FixtureOwnership.cachedFrom(false, false, false, false, false));
    }

    // --- A copied tag: the cases of a tag copied by NBT onto a new entity --------------------
    // The cow was claimed as a; a mod made a new entity (the copy) from its NBT, tags included.

    @Test
    @DisplayName("changed: the copy with the original gone from a loaded place is refused, not adopted")
    void copyWithOriginalGone() {
        // The cache says a = cow, the cow is gone from a loaded place, and the copy carries the
        // tag. The cache entry is read before any refill, so the decision sees STALE.
        Cached cached = FixtureOwnership.cachedFrom(false, false, false, true, true);
        Decision d = decide("s", "a", COPY, tags("devtool.fx.s.a"), cached, COW, null);
        assertEquals(Kind.COPIED_TAG, d.kind);
        assertEquals("devtool.fx.s.a", d.field(Decision.TAG));
        assertEquals(COW, d.field(Decision.CACHED_UUID));
        assertEquals(COPY, d.field(Decision.CARRIER_UUID));
    }

    @Test
    @DisplayName("changed: the copy with the original loaded, or in an unloaded place, is a copy, not a taken handle")
    void copyWithOriginalLoadedOrUnloaded() {
        assertEquals(Kind.COPIED_TAG,
                decide("s", "a", COPY, tags("devtool.fx.s.a"), Cached.CONFIRMED, COW, COW).kind);
        assertEquals(Kind.COPIED_TAG,
                decide("s", "a", COPY, tags("devtool.fx.s.a"), Cached.UNLOADED, COW, null).kind);
    }

    @Test
    @DisplayName("changed: claiming the copy under another handle names the copy, not only the other handle")
    void copyClaimedUnderAnotherHandle() {
        Map<String, String> cache = new HashMap<String, String>();
        cache.put("a", COW);
        Decision d = FixtureOwnership.decide("s", "b", COPY, tags("devtool.fx.s.a"), Cached.NONE, cache, null);
        assertEquals(Kind.COPIED_TAG, d.kind);
        assertEquals("devtool.fx.s.a", d.field(Decision.TAG), "the tag names the handle the copy carries");
        assertEquals(COW, d.field(Decision.CACHED_UUID));
        assertEquals(COPY, d.field(Decision.CARRIER_UUID));
    }

    @Test
    @DisplayName("claiming a third entity under a handle whose tag is on a copy names the copy as the carrier")
    void thirdEntityWhileCopyCarries() {
        Decision d = decide("s", "a", PIG, Collections.<String>emptyList(), Cached.STALE, COW, COPY);
        assertEquals(Kind.COPIED_TAG, d.kind);
        assertEquals(COW, d.field(Decision.CACHED_UUID));
        assertEquals(COPY, d.field(Decision.CARRIER_UUID));
    }

    @Test
    @DisplayName("the cached entity itself is still adopted: a dimension trip or a chunk reload keeps its UUID")
    void sameUuidIsNoCopy() {
        assertEquals(Kind.ADOPT,
                decide("s", "a", COW, tags("devtool.fx.s.a"), Cached.UNLOADED, COW, null).kind);
        assertEquals(Kind.ALREADY_CLAIMED,
                decide("s", "a", COW, tags("devtool.fx.s.a"), Cached.CONFIRMED, COW, null).kind);
    }

    @Test
    @DisplayName("with nothing cached, a carrier is adopted and another handle's tag is only another handle")
    void nothingCachedIsNoCopy() {
        assertEquals(Kind.ADOPT, decide("s", "a", COPY, tags("devtool.fx.s.a"), Cached.NONE, null, null).kind);
        assertEquals(Kind.OTHER_HANDLE,
                decide("s", "b", COPY, tags("devtool.fx.s.a"), Cached.NONE, null, null).kind);
    }

    @Test
    @DisplayName("a copy claimed under a handle another entity holds is refused as a taken handle, not as a copy")
    void takenHandleBeforeCopy() {
        Map<String, String> cache = new HashMap<String, String>();
        cache.put("a", COW);
        cache.put("b", PIG);
        // No step about the copy of a could give COPY the handle b, which the pig holds.
        Decision confirmed = FixtureOwnership.decide("s", "b", COPY, tags("devtool.fx.s.a"), Cached.CONFIRMED,
                cache, null);
        assertEquals(Kind.HANDLE_TAKEN, confirmed.kind);
        assertEquals(PIG, confirmed.field(Decision.UUID));
        assertEquals(Kind.HANDLE_TAKEN, FixtureOwnership.decide("s", "b", COPY, tags("devtool.fx.s.a"),
                Cached.UNLOADED, cache, null).kind);
        // With nothing cached for b, another living carrier of b's tag holds it.
        cache.remove("b");
        Decision carried = FixtureOwnership.decide("s", "b", COPY, tags("devtool.fx.s.a"), Cached.NONE, cache, PIG);
        assertEquals(Kind.HANDLE_TAKEN, carried.kind);
        assertEquals(PIG, carried.field(Decision.UUID));
        // Under the copied handle itself it stays a copy.
        assertEquals(Kind.COPIED_TAG, FixtureOwnership.decide("s", "a", COPY, tags("devtool.fx.s.a"),
                Cached.CONFIRMED, cache, COW).kind);
    }

    private static final String TAG = "devtool.fx.s.a";
    private static final String COPY2 = "55555555-5555-5555-5555-555555555555";

    private static String untag(String uuid) {
        return "scoreboard players tag " + uuid + " remove " + TAG;
    }

    @Test
    @DisplayName("steps under another handle: untag every carrier but the cached entity, then claim")
    void stepsUnderAnotherHandle() {
        assertEquals(Arrays.asList(untag(COPY), "the claim again"),
                FixtureOwnership.copiedTagSteps("b", "a", COW, TAG, tags(COW, COPY)));
        assertEquals(Arrays.asList(untag(COPY), untag(COPY2), "the claim again"),
                FixtureOwnership.copiedTagSteps("b", "a", COW, TAG, tags(COPY, COPY2)));
    }

    @Test
    @DisplayName("steps under the copied handle: keep the cached entity if it carries the tag, else the first carrier, untag the rest, release, claim")
    void stepsUnderCopiedHandle() {
        assertEquals(Arrays.asList(untag(COPY), "devtool fixture release a", "the claim again"),
                FixtureOwnership.copiedTagSteps("a", "a", COW, TAG, tags(COPY, COW)));
        assertEquals(Arrays.asList(untag(COPY2), "devtool fixture release a", "the claim again"),
                FixtureOwnership.copiedTagSteps("a", "a", COW, TAG, tags(COPY, COPY2)));
        assertEquals(Arrays.asList("devtool fixture release a", "the claim again"),
                FixtureOwnership.copiedTagSteps("a", "a", COW, TAG, tags(COPY)));
    }

    @Test
    @DisplayName("steps with no living carrier: release under the copied handle, nothing to untag under another")
    void stepsWithNoCarrier() {
        assertEquals(Arrays.asList("devtool fixture release a", "the claim again"),
                FixtureOwnership.copiedTagSteps("a", "a", COW, TAG, Collections.<String>emptyList()));
        assertEquals(Arrays.asList("the claim again"),
                FixtureOwnership.copiedTagSteps("b", "a", COW, TAG, Collections.<String>emptyList()));
    }

    @Test
    @DisplayName("under the copied handle the steps leave exactly the carriers the lookup no longer calls a duplicate, for 1 to 5 carriers")
    void stepsLeaveNoDuplicate() {
        for (int n = 1; n <= 5; n++) {
            for (boolean cachedCarries : new boolean[] {true, false}) {
                List<String> carriers = new ArrayList<String>();
                for (int i = 0; i < n; i++) {
                    carriers.add(String.format("00000000-0000-0000-0000-%012d", i));
                }
                String cachedUuid = cachedCarries ? carriers.get(n - 1) : COW;
                List<String> left = new ArrayList<String>(carriers);
                for (String step : FixtureOwnership.copiedTagSteps("a", "a", cachedUuid, TAG, carriers)) {
                    if (step.startsWith("scoreboard players tag ")) {
                        left.remove(step.split(" ")[3]);
                    }
                }
                String state = n + " carriers, cached carries " + cachedCarries;
                // A release refuses a duplicate, so the steps must stop there, and untag no more.
                assertFalse(FixtureLookup.isDuplicate(left.size()), state);
                assertTrue(FixtureLookup.isDuplicate(left.size() + 1), state);
                if (cachedCarries) {
                    assertEquals(Collections.singletonList(cachedUuid), left, "the cached entity is kept: " + state);
                }
            }
        }
    }
}
