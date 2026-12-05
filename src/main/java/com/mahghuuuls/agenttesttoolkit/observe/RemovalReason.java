package com.mahghuuuls.agenttesttoolkit.observe;

/**
 * Why an entity left a world, as far as the toolkit can tell at the moment of removal.
 *
 * <p>Forge has no event for an entity leaving a world, so the reason is read from what the
 * entity looks like as it goes. That is what the toolkit saw, not who did it: a despawn and a
 * mod's {@code setDead} on a living mob look the same, and both are {@link #REASON_REMOVED_ALIVE}.
 *
 * <p>Pure, so every reason is tested without a game.
 */
public final class RemovalReason {

    /** A living entity at zero health: its death animation ended. */
    public static final String REASON_DIED = "died";
    /** It travelled to another dimension; the copy that arrives there is a new spawn with the same UUID. */
    public static final String REASON_DIMENSION = "dimension";
    /** A living entity removed while it still had health: a despawn, or a mod removing it. */
    public static final String REASON_REMOVED_ALIVE = "removedAlive";
    /** Any other entity removed: an arrow picked up, an item merged, a projectile that hit. */
    public static final String REASON_REMOVED = "removed";
    /** Its chunk unloaded; the entity is saved with the chunk and comes back when it loads. */
    public static final String REASON_UNLOADED = "unloaded";

    private RemovalReason() {
    }

    /**
     * @param dead      the entity's {@code isDead} flag: a removal without it is a chunk unload,
     *                  since every other way out of a world marks the entity dead first
     * @param travelled the entity was seen leaving for another dimension just before
     * @param living    the entity has health at all
     * @param health    its health, read only when {@code living}
     * @return one of the {@code REASON_} values
     */
    public static String of(boolean dead, boolean travelled, boolean living, float health) {
        if (!dead) {
            return REASON_UNLOADED;
        }
        if (travelled) {
            return REASON_DIMENSION;
        }
        if (living) {
            return health <= 0.0F ? REASON_DIED : REASON_REMOVED_ALIVE;
        }
        return REASON_REMOVED;
    }
}
