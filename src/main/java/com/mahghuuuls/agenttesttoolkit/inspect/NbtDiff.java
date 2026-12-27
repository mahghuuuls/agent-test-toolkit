package com.mahghuuuls.agenttesttoolkit.inspect;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTPrimitive;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import java.util.TreeSet;

/**
 * Where two saved trees differ: how often, and the first place with both values.
 *
 * <p>Names are walked in sorted order, since a compound has no order of its own; a list's order
 * counts. A value that only one side has is one difference, however much is inside it.
 */
public final class NbtDiff {

    /** Written for a value that one side does not have. */
    public static final String MISSING = "missing";

    private final int limit;
    private int count;
    private String path;
    private String before;
    private String after;

    private NbtDiff(int limit) {
        this.limit = limit;
    }

    /** @param limit the most characters of a value's text */
    public static NbtDiff of(NBTTagCompound before, NBTTagCompound after, int limit) {
        NbtDiff diff = new NbtDiff(limit);
        diff.compounds("", before, after);
        return diff;
    }

    public int getCount() {
        return count;
    }

    /** The first difference in the form {@code nbt ... path=} reads; null without one. */
    public String getPath() {
        return path;
    }

    public String getBefore() {
        return before;
    }

    public String getAfter() {
        return after;
    }

    private void compounds(String at, NBTTagCompound one, NBTTagCompound other) {
        TreeSet<String> keys = new TreeSet<String>(one.getKeySet());
        keys.addAll(other.getKeySet());
        for (String key : keys) {
            compare((at.isEmpty() ? "" : at + ".") + NbtPath.key(key),
                    one.hasKey(key) ? one.getTag(key) : null, other.hasKey(key) ? other.getTag(key) : null);
        }
    }

    private void compare(String at, NBTBase one, NBTBase other) {
        if (one instanceof NBTTagCompound && other instanceof NBTTagCompound) {
            compounds(at, (NBTTagCompound) one, (NBTTagCompound) other);
        } else if (one instanceof NBTTagList && other instanceof NBTTagList) {
            NBTTagList first = (NBTTagList) one;
            NBTTagList second = (NBTTagList) other;
            for (int i = 0; i < Math.max(first.tagCount(), second.tagCount()); i++) {
                compare(at + "[" + i + "]", i < first.tagCount() ? first.get(i) : null,
                        i < second.tagCount() ? second.get(i) : null);
            }
        } else if (!same(one, other)) {
            if (count++ == 0) {
                path = at;
                before = text(one);
                after = text(other);
            }
        }
    }

    private static boolean same(NBTBase one, NBTBase other) {
        if (one == null || other == null) {
            return false;
        }
        if (one instanceof NBTPrimitive && one.getId() == other.getId()) {
            // By its text: the game's own comparison calls a stored NaN unlike itself.
            return NbtLookup.numberText((NBTPrimitive) one).equals(NbtLookup.numberText((NBTPrimitive) other));
        }
        return one.equals(other);
    }

    /** With the type's mark, so a number that only changed its type does not show the same text twice. */
    private String text(NBTBase tag) {
        if (tag == null) {
            return MISSING;
        }
        Truncation bounded = Truncation.of(tag.toString(), limit);
        return bounded.isTruncated()
                ? bounded.getText() + "... (" + bounded.getOriginalLength() + " characters)" : bounded.getText();
    }
}
