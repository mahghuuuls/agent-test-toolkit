package com.mahghuuuls.agenttesttoolkit.observe.damage;

import java.util.HashMap;
import java.util.Map;

/**
 * Projectiles seen striking an entity and not yet matched to a hit, by the victim's UUID, kept
 * as text so this holds no game object and its rule is tested without the game.
 *
 * <p>An impact is used by the first attack on its victim after it and then forgotten, so a second
 * hit in the same tick (a melee swing after a skull, say) is not credited to a projectile that
 * already had its hit. An impact whose attack never comes is dropped at the tick end.
 */
final class ImpactMemory {

    /** A projectile that struck an entity: its type and UUID, and the world tick it struck in. */
    static final class Impact {
        final String type;
        final String uuid;
        final long worldTick;

        Impact(String type, String uuid, long worldTick) {
            this.type = type;
            this.uuid = uuid;
            this.worldTick = worldTick;
        }
    }

    private final Map<String, Impact> impacts = new HashMap<String, Impact>();

    /** Remembers the latest projectile to strike {@code victimUuid}. */
    void struck(String victimUuid, String type, String uuid, long worldTick) {
        impacts.put(victimUuid, new Impact(type, uuid, worldTick));
    }

    /**
     * The impact on {@code victimUuid} in {@code worldTick}, or null. Any impact on that victim is
     * forgotten by this call, used or not, since this attack is the first after it.
     */
    Impact take(String victimUuid, long worldTick) {
        if (impacts.isEmpty()) {
            return null;
        }
        Impact impact = impacts.remove(victimUuid);
        return impact != null && impact.worldTick == worldTick ? impact : null;
    }

    /** Forgets every impact; at each tick end and when the pending records are discarded. */
    void clear() {
        if (!impacts.isEmpty()) {
            impacts.clear();
        }
    }
}
