package com.mahghuuuls.agenttesttoolkit.blocks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The states of a box as numbers of two bytes, with their registry names in a list.
 *
 * <p>The game's own numbers for blocks differ between worlds and sets of mods; a name does not, so a
 * file made of these is right after a restart. Each state object is named once and found by identity
 * after that, since a name is a long text and a box has millions of blocks.
 */
final class StateNames {

    /** What two bytes can number. */
    static final int MAX = 65_536;

    private final List<String> names;
    private final Map<String, Integer> numbers = new HashMap<String, Integer>();
    private final Map<Object, Integer> known = new IdentityHashMap<Object, Integer>();

    StateNames() {
        this(Collections.<String>emptyList());
    }

    /** With the names of a file, so its numbers and those read now can be compared. */
    StateNames(List<String> names) {
        this.names = new ArrayList<String>(names);
        for (int i = 0; i < names.size(); i++) {
            numbers.put(names.get(i), i);
        }
    }

    int numberOf(Object state, BlockSource source) {
        Integer number = known.get(state);
        if (number == null) {
            String name = source.nameOf(state);
            number = numbers.get(name);
            if (number == null) {
                if (names.size() >= MAX) {
                    throw new IllegalStateException("more than " + MAX + " kinds of block states in the box");
                }
                number = names.size();
                names.add(name);
                numbers.put(name, number);
            }
            known.put(state, number);
        }
        return number;
    }

    String name(int number) {
        return names.get(number);
    }

    List<String> all() {
        return names;
    }
}
