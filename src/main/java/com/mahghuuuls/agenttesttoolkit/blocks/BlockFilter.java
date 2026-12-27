package com.mahghuuuls.agenttesttoolkit.blocks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Lets through states of one block, by its name, or by its name and some of its properties, such as
 * {@code minecraft:lava} or {@code minecraft:lava[level=0]}. Pure: it reads the state's name.
 */
public final class BlockFilter {

    private final String block;
    private final List<String> properties;

    private BlockFilter(String block, List<String> properties) {
        this.block = block;
        this.properties = properties;
    }

    /** Null when the words are not a block name with optional properties. A name without a mod is the game's. */
    public static BlockFilter parse(String word) {
        String name = word.toLowerCase(Locale.ROOT);
        List<String> wanted = Collections.emptyList();
        int open = name.indexOf('[');
        if (open >= 0) {
            if (!name.endsWith("]")) {
                return null;
            }
            wanted = split(name.substring(open + 1, name.length() - 1));
            for (String property : wanted) {
                if (!property.matches("[a-z0-9_]+=[a-z0-9_.-]+")) {
                    return null;
                }
            }
            name = name.substring(0, open);
        }
        if (name.indexOf(':') < 0) {
            name = "minecraft:" + name;
        }
        return name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") ? new BlockFilter(name, wanted) : null;
    }

    private static List<String> split(String text) {
        List<String> parts = new ArrayList<String>();
        for (String part : text.split(",", -1)) {
            parts.add(part);
        }
        return parts;
    }

    /** The block's registry name, for the check that there is one. */
    public String getBlock() {
        return block;
    }

    /** Whether this is a state of the block, whatever its properties. */
    boolean isOf(String stateName) {
        String state = stateName.toLowerCase(Locale.ROOT);
        return state.equals(block) || state.startsWith(block + "[");
    }

    public boolean matches(String stateName) {
        if (!isOf(stateName)) {
            return false;
        }
        String state = stateName.toLowerCase(Locale.ROOT);
        int open = state.indexOf('[');
        return properties.isEmpty()
                || open >= 0 && split(state.substring(open + 1, state.length() - 1)).containsAll(properties);
    }

    @Override
    public String toString() {
        return properties.isEmpty() ? block : block + "[" + String.join(",", properties) + "]";
    }
}
