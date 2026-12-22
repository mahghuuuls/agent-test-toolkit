package com.mahghuuuls.agenttesttoolkit.client;

import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.client.settings.KeyBindingMap;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * The game's key bindings as {@link KeyLookup} reads them, and the two private values of a binding
 * the toolkit reads or sets: how many presses are counted and not yet taken, and whether it is held.
 * The game sets both by key code, so a binding without a key, code 0, can only be pressed here. The
 * key itself is never set: a save of the game's options during a press writes what the person chose.
 */
public final class KeyBindings {

    /** The press count's name in the obfuscated game; the helper maps it in a development game. */
    private static final String PRESS_TIME = "field_151474_i";

    /** Whether the binding is held, by the same rule. */
    private static final String PRESSED = "field_74513_e";

    /** The map of bindings by key, in the obfuscated game; the helper maps it in a development game. */
    private static final String HASH = "field_74514_b";

    private static boolean resolved;
    private static Field pressTime;
    private static Field pressed;
    private static boolean lookupResolved;
    private static KeyBindingMap lookup;

    private KeyBindings() {
    }

    /** Every registered binding, in the controls' order, as plain values. */
    static List<KeyLookup.Entry> entries(KeyBinding[] bindings) {
        List<KeyLookup.Entry> out = new ArrayList<KeyLookup.Entry>(bindings.length);
        for (KeyBinding binding : bindings) {
            out.add(new KeyLookup.Entry(binding.getKeyDescription(), binding.getKeyCategory(), binding.getKeyCode(),
                    displayName(binding), modifier(binding), context(binding)));
        }
        return out;
    }

    static String modifier(KeyBinding binding) {
        return binding.getKeyModifier().name();
    }

    /** The conflict context's name; a mod's own context, which is no enum, by its class. */
    static String context(KeyBinding binding) {
        IKeyConflictContext context = binding.getKeyConflictContext();
        if (context instanceof Enum) {
            return ((Enum<?>) context).name();
        }
        return context == null ? "none" : context.getClass().getSimpleName();
    }

    private static String displayName(KeyBinding binding) {
        try {
            return binding.getDisplayName();
        } catch (RuntimeException unnamed) {
            // A key code the keyboard library has no name for.
            return String.valueOf(binding.getKeyCode());
        }
    }

    /**
     * Counts one press of the named binding's key, as a key going down does, and says which
     * binding the game counted it on when that was not the named one (see
     * {@link KeyLookup#countedElsewhere}); null when it was, or when the counts cannot be read.
     */
    static String countPress(KeyBinding[] all, KeyBinding named) {
        int code = named.getKeyCode();
        List<KeyBinding> same = new ArrayList<KeyBinding>();
        List<String> names = new ArrayList<String>();
        int at = 0;
        for (KeyBinding binding : all) {
            if (binding.getKeyCode() == code) {
                if (binding == named) {
                    at = same.size();
                }
                same.add(binding);
                names.add(binding.getKeyDescription());
            }
        }
        if (!same.contains(named)) {
            at = same.size();
            same.add(named);
            names.add(named.getKeyDescription());
        }
        int[] before = counts(same);
        KeyBinding.onTick(code);
        return KeyLookup.countedElsewhere(names, before, counts(same), at);
    }

    /**
     * Which binding the game would count a press of the named binding's key on now, when not the
     * named one, decided before the key goes down (see {@link KeyLookup#countedOnActive}): the
     * one the game's own lookup finds, which is how the game picks the binding it counts a key
     * or button going down on. Null when it is the named one, or when the lookup cannot be read.
     */
    static String countedOnBeforePress(KeyBinding named) {
        KeyBindingMap map = lookup();
        if (map == null) {
            return KeyLookup.countedOnActive(false, false, null);
        }
        KeyBinding active;
        try {
            active = map.lookupActive(named.getKeyCode());
        } catch (RuntimeException unreadable) {
            return KeyLookup.countedOnActive(false, false, null);
        }
        return KeyLookup.countedOnActive(true, active == named, active == null ? null : active.getKeyDescription());
    }

    /** The binding the game would give a press of this key or button to now; empty for none or when it cannot be read. */
    public static String boundTo(int keyCode) {
        KeyBindingMap map = lookup();
        if (map == null) {
            return "";
        }
        try {
            KeyBinding active = map.lookupActive(keyCode);
            return active == null ? "" : active.getKeyDescription();
        } catch (RuntimeException unreadable) {
            return "";
        }
    }

    /** The game's own map of the bindings by key, the one its key handling reads; null when it cannot be read. */
    private static synchronized KeyBindingMap lookup() {
        if (!lookupResolved) {
            lookupResolved = true;
            try {
                Field field = ObfuscationReflectionHelper.findField(KeyBinding.class, HASH);
                Object value = field.get(null);
                lookup = value instanceof KeyBindingMap ? (KeyBindingMap) value : null;
            } catch (IllegalAccessException | RuntimeException notFound) {
                lookup = null;
            }
        }
        return lookup;
    }

    private static int[] counts(List<KeyBinding> bindings) {
        int[] out = new int[bindings.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = pressCount(bindings.get(i));
        }
        return out;
    }

    private static void resolve() {
        if (!resolved) {
            resolved = true;
            pressTime = field(PRESS_TIME);
            pressed = field(PRESSED);
        }
    }

    private static Field field(String name) {
        try {
            return ObfuscationReflectionHelper.findField(KeyBinding.class, name);
        } catch (RuntimeException notFound) {
            return null;
        }
    }

    /**
     * What an input is known by: the key code, since one key is one key whatever the bindings on it,
     * or the binding itself when it has no key, since all those share code 0.
     */
    static Object idOf(KeyBinding binding) {
        return binding.getKeyCode() == 0 ? binding : (Object) Integer.valueOf(binding.getKeyCode());
    }

    /** The private value of a binding this game does not have; null when a binding without a key can be pressed. */
    static synchronized String missingForUnbound() {
        resolve();
        return pressTime == null ? "KeyBinding.pressTime" : pressed == null ? "KeyBinding.pressed" : null;
    }

    /** Counts one press on this binding alone, as the game does for the binding of a key going down. */
    static synchronized void addPress(KeyBinding binding) {
        resolve();
        try {
            pressTime.setInt(binding, pressTime.getInt(binding) + 1);
        } catch (IllegalAccessException unreachable) {
            // The helper made the field accessible.
            throw new IllegalStateException(unreachable);
        }
    }

    /** Sets this binding alone held or let go, as the game does for the bindings of a key. */
    static synchronized void setHeld(KeyBinding binding, boolean down) {
        resolve();
        try {
            pressed.setBoolean(binding, down);
        } catch (IllegalAccessException unreachable) {
            throw new IllegalStateException(unreachable);
        }
    }

    /** The binding's counted presses not yet taken; -1 when this game's binding cannot be read. */
    static synchronized int pressCount(KeyBinding binding) {
        resolve();
        if (pressTime == null) {
            return -1;
        }
        try {
            return pressTime.getInt(binding);
        } catch (IllegalAccessException | RuntimeException unreadable) {
            return -1;
        }
    }
}
