package com.mahghuuuls.agenttesttoolkit.observe;

/**
 * Whether a hit's owner is unknown: the shooter or thrower the game could not name.
 *
 * <p>Only an indirect source (a projectile or a thrown potion) has an owner to miss. The game
 * names an ownerless arrow, such as one from a dispenser, as both its own immediate and true
 * source, and an ownerless potion with no true source at all; both mean "shooter unknown". A
 * melee hit names the attacker as both sources by design, so the rule never applies to it, and
 * a plain source (a fall, lava, an explosion with no placer) has no entity to own.
 *
 * <p>Pure, so the rule is tested without a game.
 */
public final class OwnerRule {

    private OwnerRule() {
    }

    /**
     * @param indirect      the damage source is an indirect one (a projectile or thrown potion)
     * @param immediateUuid the immediate source's UUID, or null when there is none
     * @param trueUuid      the true source's UUID, or null when there is none
     * @return true when the record should say {@code owner=unknown}
     */
    public static boolean ownerUnknown(boolean indirect, String immediateUuid, String trueUuid) {
        return indirect && (trueUuid == null || trueUuid.equals(immediateUuid));
    }
}
