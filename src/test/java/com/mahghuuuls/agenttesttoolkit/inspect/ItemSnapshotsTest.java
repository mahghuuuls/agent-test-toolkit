package com.mahghuuuls.agenttesttoolkit.inspect;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The whole saved form of an item, one that a mod cannot save, and how long a snapshot lives. */
class ItemSnapshotsTest {

    private final UUID player = UUID.randomUUID();

    @BeforeAll
    static void game() {
        GameObjects.bootstrap();
    }

    @AfterEach
    void clear() {
        ItemSnapshots.clear();
    }

    private static NbtDiff diff(ItemSnapshots.Form before, ItemSnapshots.Form after) {
        return NbtDiff.of(before.getSaved(), after.getSaved(), 100);
    }

    @Test
    @DisplayName("one use of a tool shows as its damage with both values")
    void usedTool() {
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        ItemSnapshots.Form before = ItemSnapshots.read(pick);
        assertEquals("minecraft:iron_pickaxe", before.getItem());
        assertEquals(0, diff(before, ItemSnapshots.read(pick)).getCount());
        pick.setItemDamage(1);
        NbtDiff used = diff(before, ItemSnapshots.read(pick));
        assertEquals(1, used.getCount());
        assertEquals("Damage", used.getPath());
        assertEquals("0s", used.getBefore());
        assertEquals("1s", used.getAfter());
    }

    @Test
    @DisplayName("an empty hand is one value, also after a stack was used up in it")
    void emptyHand() {
        ItemStack usedUp = new ItemStack(Items.APPLE);
        usedUp.shrink(1);
        assertEquals(0, diff(ItemSnapshots.read(ItemStack.EMPTY), ItemSnapshots.read(usedUp)).getCount());
        assertEquals("minecraft:air", ItemSnapshots.read(usedUp).getItem());
        assertTrue(diff(ItemSnapshots.read(ItemStack.EMPTY), ItemSnapshots.read(new ItemStack(Items.APPLE))).getCount() > 0);
    }

    @Test
    @DisplayName("an item that cannot be saved is an error and no value, and a form is a copy")
    void unreadable() {
        ItemSnapshots.Form broken = ItemSnapshots.read("mod:bad", () -> {
            throw new IllegalStateException("no owner");
        });
        assertNull(broken.getSaved());
        assertTrue(broken.getError().contains("no owner"));
        assertNotNull(ItemSnapshots.read("mod:bad", () -> {
            throw new NoSuchMethodError("gone");
        }).getError());
        NBTTagCompound live = new NBTTagCompound();
        ItemSnapshots.Form form = ItemSnapshots.read("mod:live", () -> live);
        live.setInteger("later", 1);
        assertFalse(form.getSaved().hasKey("later"));
    }

    @Test
    @DisplayName("16 names for each player, a name can be used again, and a logout forgets them")
    void lifetime() {
        ItemSnapshots.Form form = ItemSnapshots.read(ItemStack.EMPTY);
        for (int i = 0; i < 16; i++) {
            assertTrue(ItemSnapshots.remember(player, "n" + i, form, form));
        }
        assertFalse(ItemSnapshots.remember(player, "n16", form, form));
        assertTrue(ItemSnapshots.remember(player, "n3", form, form));
        assertTrue(ItemSnapshots.remember(UUID.randomUUID(), "n16", form, form));
        ItemSnapshots.loggedOut(player);
        assertNull(ItemSnapshots.get(player, "n3"));
    }
}
