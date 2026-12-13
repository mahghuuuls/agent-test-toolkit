package com.mahghuuuls.agenttesttoolkit.observe.damage;

import net.minecraft.util.DamageSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The vanilla 1.12.2 damage sources a test may name, each mapped to the game's own static object.
 *
 * <p>Never a new {@code DamageSource} with the same name: the game and mods compare sources by
 * identity ({@code source == DamageSource.OUT_OF_WORLD} decides whether a player's spawn protection,
 * the invulnerable flag and Resistance let the hit through), so a copy would be treated otherwise
 * than the real one. A creative player is decided by the source's flags instead
 * ({@code canHarmInCreative()}), which only the real objects carry as the game set them. The sources
 * that need an entity behind them are left out, since a test has none to give.
 *
 * <p>Holds constants only and asks nothing of a running game, so the map, its identity and the
 * list of valid names are tested without one.
 */
public final class DamageSources {

    /** The source used when none is named. */
    public static final String DEFAULT = "generic";

    /** By lowercased name, in the order the names are listed in a refusal. */
    private static final Map<String, DamageSource> BY_NAME = byName(
            DamageSource.GENERIC, DamageSource.MAGIC, DamageSource.IN_FIRE, DamageSource.ON_FIRE,
            DamageSource.LAVA, DamageSource.FALL, DamageSource.OUT_OF_WORLD, DamageSource.STARVE,
            DamageSource.DROWN, DamageSource.WITHER, DamageSource.CACTUS, DamageSource.IN_WALL,
            DamageSource.HOT_FLOOR, DamageSource.LIGHTNING_BOLT, DamageSource.CRAMMING,
            DamageSource.FLY_INTO_WALL, DamageSource.ANVIL, DamageSource.FALLING_BLOCK,
            DamageSource.DRAGON_BREATH, DamageSource.FIREWORKS);

    private DamageSources() {
    }

    /** Keyed by the game's own name of each source, so a name and its object cannot drift apart. */
    private static Map<String, DamageSource> byName(DamageSource... sources) {
        Map<String, DamageSource> out = new LinkedHashMap<String, DamageSource>();
        for (DamageSource source : sources) {
            out.put(source.getDamageType().toLowerCase(Locale.ROOT), source);
        }
        return Collections.unmodifiableMap(out);
    }

    /**
     * The game's static source of this name, case ignored; null for a name not listed. The source's
     * own {@code getDamageType()} is its name as written in records.
     */
    public static DamageSource byName(String name) {
        return name == null ? null : BY_NAME.get(name.toLowerCase(Locale.ROOT));
    }

    /** Every valid name, as the game writes it, in the order a refusal lists them. */
    public static List<String> names() {
        List<String> out = new ArrayList<String>();
        for (DamageSource source : BY_NAME.values()) {
            out.add(source.getDamageType());
        }
        return out;
    }

    /** The valid names joined by {@code ", "}, for a refusal's message. */
    public static String namesText() {
        StringBuilder out = new StringBuilder();
        for (String name : names()) {
            out.append(out.length() == 0 ? "" : ", ").append(name);
        }
        return out.toString();
    }
}
