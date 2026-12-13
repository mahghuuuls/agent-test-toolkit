package com.mahghuuuls.agenttesttoolkit.inspect;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

import java.lang.reflect.Field;

/**
 * A game field with no getter, read by reflection under its obfuscated name, which Forge's helper
 * maps to the development name in a development run.
 *
 * <p>The field is looked up once. The first failure of a launch, whether the field is missing or a
 * found field cannot be read, writes one {@code ERROR} and stops further reads, so an inspection
 * leaves the value out rather than guessing it and the log is not flooded with the same failure.
 */
final class GameField {

    private final Class<?> owner;
    private final String obfuscatedName;
    private final String unreadableMessage;

    private volatile Field field;
    private volatile boolean unreadable;

    /**
     * @param unreadableMessage the {@code ERROR}'s message when the field cannot be read, saying
     *                          what leaves the value out
     */
    GameField(Class<?> owner, String obfuscatedName, String unreadableMessage) {
        this.owner = owner;
        this.obfuscatedName = obfuscatedName;
        this.unreadableMessage = unreadableMessage;
    }

    /** The field's value on {@code target} as an int; null when it cannot be read. */
    Integer readInt(Object target) {
        Field found = field();
        if (found == null) {
            return null;
        }
        try {
            return found.getInt(target);
        } catch (IllegalAccessException | RuntimeException unread) {
            markUnreadable(unread);
            return null;
        }
    }

    /** The field's value on {@code target} as a float; null when it cannot be read. */
    Float readFloat(Object target) {
        Field found = field();
        if (found == null) {
            return null;
        }
        try {
            return found.getFloat(target);
        } catch (IllegalAccessException | RuntimeException unread) {
            markUnreadable(unread);
            return null;
        }
    }

    private Field field() {
        Field found = field;
        if (found != null || unreadable) {
            return found;
        }
        try {
            found = ObfuscationReflectionHelper.findField(owner, obfuscatedName);
            field = found;
            return found;
        } catch (RuntimeException e) {
            markUnreadable(e);
            return null;
        }
    }

    /** Stops further reads and writes the one {@code ERROR} of this launch. */
    private synchronized void markUnreadable(Exception cause) {
        if (unreadable) {
            return;
        }
        unreadable = true;
        field = null;
        ToolkitLog.error(unreadableMessage, cause.toString());
    }
}
