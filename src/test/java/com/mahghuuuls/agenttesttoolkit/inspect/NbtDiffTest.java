package com.mahghuuuls.agenttesttoolkit.inspect;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagInt;
import net.minecraft.nbt.NBTTagList;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Where two saved trees differ, and that the path it names is one that reads back the value. */
class NbtDiffTest {

    private final NBTTagCompound before = new NBTTagCompound();
    private final NBTTagCompound after = new NBTTagCompound();

    private NbtDiff diff() {
        return NbtDiff.of(before, after, 200);
    }

    private static NBTTagList list(int... values) {
        NBTTagList list = new NBTTagList();
        for (int value : values) {
            list.appendTag(new NBTTagInt(value));
        }
        return list;
    }

    @Test
    @DisplayName("the order of names does not count, the order in a list does")
    void order() {
        // Two names with one hash, so the map keeps them in the order they came.
        before.setInteger("Aa", 1);
        before.setInteger("BB", 2);
        after.setInteger("BB", 2);
        after.setInteger("Aa", 1);
        before.setTag("l", list(1, 2));
        after.setTag("l", list(1, 2));
        assertEquals(0, diff().getCount());
        assertNull(diff().getPath());
        after.setTag("l", list(2, 1));
        assertEquals(2, diff().getCount());
        assertEquals("l[0]", diff().getPath());
    }

    @Test
    @DisplayName("the first difference has the path that nbt reads, with a quoted key, and both values")
    void path() {
        NBTTagCompound caps = new NBTTagCompound();
        NBTTagCompound power = new NBTTagCompound();
        power.setInteger("an odd.key", 5);
        caps.setTag("mod:power", power);
        before.setTag("ForgeCaps", caps);
        before.setInteger("z", 1);
        after.setTag("ForgeCaps", caps.copy());
        after.getCompoundTag("ForgeCaps").getCompoundTag("mod:power").setInteger("an odd.key", 6);
        NbtDiff diff = diff();
        assertEquals(2, diff.getCount());
        assertEquals("ForgeCaps.mod:power.\"an odd.key\"", diff.getPath());
        assertEquals("5", diff.getBefore());
        assertEquals("6", diff.getAfter());
        assertEquals("6", NbtLookup.resolve(after, NbtPath.parse(diff.getPath()), 50).getValue());
    }

    @Test
    @DisplayName("a key with a quote or a backslash, and an empty key, read back too")
    void oddKeys() {
        for (String key : new String[] {"a\"b", "a\\b", "a b", "a[0]", ""}) {
            NBTTagCompound one = new NBTTagCompound();
            one.setInteger(key, 7);
            String path = NbtDiff.of(one, new NBTTagCompound(), 50).getPath();
            assertEquals("7", NbtLookup.resolve(one, NbtPath.parse(path), 50).getValue(), path);
        }
    }

    @Test
    @DisplayName("a value only one side has is one difference, and says missing")
    void missing() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("x", 1);
        tag.setInteger("y", 1);
        after.setTag("tag", tag);
        NbtDiff diff = diff();
        assertEquals(1, diff.getCount());
        assertEquals("missing", diff.getBefore());
        assertEquals("{x:1,y:1}", diff.getAfter());
    }

    @Test
    @DisplayName("another type is a difference, a stored NaN is not, and a long value is cut with its length")
    void values() {
        before.setFloat("nan", Float.NaN);
        after.setFloat("nan", Float.NaN);
        assertEquals(0, diff().getCount());
        before.setInteger("n", 1);
        after.setShort("n", (short) 1);
        assertEquals("1", diff().getBefore());
        assertEquals("1s", diff().getAfter());
        before.setString("n", new String(new char[300]).replace('\0', 'x'));
        assertTrue(diff().getBefore().endsWith("... (302 characters)"), diff().getBefore());
    }
}
