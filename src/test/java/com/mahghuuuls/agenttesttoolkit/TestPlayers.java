package com.mahghuuuls.agenttesttoolkit;

import com.mojang.authlib.GameProfile;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Server players for tests that only need a player's identity: a name, a UUID and a world at tick
 * zero. Built without a server, so nothing a real player does beyond those (health, a connection,
 * sending a message) may be asked of them; a test routes such calls through its own seam.
 */
public final class TestPlayers {

    private TestPlayers() {
    }

    /** A player with this name and UUID, in a server world at tick zero. */
    public static EntityPlayerMP player(String name, UUID uuid) {
        EntityPlayerMP player = allocate(EntityPlayerMP.class);
        set(Entity.class, "entityUniqueID", player, uuid);
        set(EntityPlayer.class, "gameProfile", player, new GameProfile(uuid, name));
        set(Entity.class, "world", player, world());
        return player;
    }

    /** A server world at tick zero, with nothing loaded. */
    public static World world() {
        World world = allocate(WorldServer.class);
        set(World.class, "worldInfo", world, allocate(WorldInfo.class));
        return world;
    }

    @SuppressWarnings("unchecked")
    private static <T> T allocate(Class<T> type) {
        try {
            Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
            Field field = unsafeType.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            Object unsafe = field.get(null);
            Method allocate = unsafeType.getMethod("allocateInstance", Class.class);
            return (T) allocate.invoke(unsafe, type);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void set(Class<?> owner, String name, Object target, Object value) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
