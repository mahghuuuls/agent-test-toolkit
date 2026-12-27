package com.mahghuuuls.agenttesttoolkit.inspect;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/** The saved forms of the items in both hands, remembered by name for each player until the player leaves. */
public final class ItemSnapshots {

    public static final int MAX_PER_PLAYER = 16;

    /** One hand's item: its whole saved form, or why a mod could not give it. */
    public static final class Form {
        private final String item;
        private final NBTTagCompound saved;
        private final String error;

        private Form(String item, NBTTagCompound saved, String error) {
            this.item = item;
            this.saved = saved;
            this.error = error;
        }

        public String getItem() {
            return item;
        }

        /** Null when {@link #getError()} says why. */
        public NBTTagCompound getSaved() {
            return saved;
        }

        public String getError() {
            return error;
        }
    }

    private static final Map<UUID, Map<String, Form[]>> SNAPSHOTS = new HashMap<UUID, Map<String, Form[]>>();

    private ItemSnapshots() {
    }

    /** An empty hand is the same value whatever was in it before: a used up stack keeps its item's name. */
    public static Form read(ItemStack stack) {
        ItemStack held = stack.isEmpty() ? ItemStack.EMPTY : stack;
        return read(String.valueOf(Item.REGISTRY.getNameForObject(held.getItem())),
                () -> held.writeToNBT(new NBTTagCompound()));
    }

    public static Form read(String item, Supplier<NBTTagCompound> save) {
        try {
            // A copy, since a mod may give out its live data, which would then change with the item.
            return new Form(item, save.get().copy(), null);
        } catch (Throwable e) {
            // Any mod's code runs here. Only what no handler can mend, such as no memory, goes on.
            if (e instanceof ThreadDeath || e instanceof VirtualMachineError && !(e instanceof StackOverflowError)) {
                throw e;
            }
            return new Form(item, null, e.toString());
        }
    }

    /** @return false when the player has the most allowed under other names */
    public static synchronized boolean remember(UUID player, String name, Form mainHand, Form offHand) {
        Map<String, Form[]> own = SNAPSHOTS.computeIfAbsent(player, key -> new HashMap<String, Form[]>());
        if (own.size() >= MAX_PER_PLAYER && !own.containsKey(name)) {
            return false;
        }
        own.put(name, new Form[] {mainHand, offHand});
        return true;
    }

    /** The main hand's form and the off hand's; null when nothing has this name. */
    public static synchronized Form[] get(UUID player, String name) {
        Map<String, Form[]> own = SNAPSHOTS.get(player);
        return own == null ? null : own.get(name);
    }

    static synchronized void loggedOut(UUID player) {
        SNAPSHOTS.remove(player);
    }

    public static synchronized void clear() {
        SNAPSHOTS.clear();
    }

    /** Registered on the event bus at mod start. */
    public static final class LogoutListener {
        @SubscribeEvent
        public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.player != null) {
                loggedOut(event.player.getUniqueID());
            }
        }
    }
}
