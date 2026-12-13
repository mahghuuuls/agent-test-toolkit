package com.mahghuuuls.agenttesttoolkit.inspect;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttribute;
import net.minecraft.entity.ai.attributes.IAttributeInstance;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Reads a living entity's attributes and their modifiers into plain observations (ARC-020).
 *
 * <p>The observations carry no Minecraft types, so the records they become and the assertion
 * rules over them are tested without a world. Attributes are sorted by name and modifiers by
 * UUID, so two inspections of the same state write the same lines in the same order.
 */
public final class Attributes {

    /** Vanilla 1.12.2 operation numbers, by index. */
    private static final String[] OPERATION_NAMES = {"add", "multiplyBase", "multiplyTotal"};

    /** Attribute names whose failed limit probe has already been reported in this launch. */
    private static final Set<String> UNREADABLE_LIMITS = new HashSet<String>();

    private Attributes() {
    }

    /** One modifier, as observed. */
    public static final class Modifier {
        private final String uuid;
        private final String name;
        private final int operation;
        private final double amount;

        public Modifier(String uuid, String name, int operation, double amount) {
            this.uuid = uuid;
            this.name = name;
            this.operation = operation;
            this.amount = amount;
        }

        public String getUuid() {
            return uuid;
        }

        public String getName() {
            return name;
        }

        public int getOperation() {
            return operation;
        }

        public double getAmount() {
            return amount;
        }
    }

    /** One attribute with its modifiers and its limits, as observed. */
    public static final class Attribute {
        private final String name;
        private final double base;
        private final double value;
        private final List<Modifier> modifiers;
        private final boolean limitsKnown;
        private final double min;
        private final double max;

        /**
         * @param min what the attribute's clamp makes of minus infinity: its lower limit, or minus
         *            infinity when it has none
         * @param max what it makes of plus infinity, the same way
         */
        public Attribute(String name, double base, double value, List<Modifier> modifiers, double min, double max) {
            this(name, base, value, modifiers, true, min, max);
        }

        /** An attribute whose limits could not be read, so its records leave them out. */
        public Attribute(String name, double base, double value, List<Modifier> modifiers) {
            this(name, base, value, modifiers, false, Double.NaN, Double.NaN);
        }

        private Attribute(String name, double base, double value, List<Modifier> modifiers, boolean limitsKnown,
                double min, double max) {
            this.name = name;
            this.base = base;
            this.value = value;
            this.modifiers = Collections.unmodifiableList(new ArrayList<Modifier>(modifiers));
            this.limitsKnown = limitsKnown;
            this.min = min;
            this.max = max;
        }

        /** False when the attribute's clamp failed on the probe, so min and max mean nothing. */
        public boolean hasLimits() {
            return limitsKnown;
        }

        public double getMin() {
            return min;
        }

        public double getMax() {
            return max;
        }

        public String getName() {
            return name;
        }

        public double getBase() {
            return base;
        }

        public double getValue() {
            return value;
        }

        public List<Modifier> getModifiers() {
            return modifiers;
        }
    }

    /** Every attribute of the entity, sorted by name. */
    public static List<Attribute> read(EntityLivingBase entity) {
        List<Attribute> attributes = new ArrayList<Attribute>();
        for (IAttributeInstance instance : entity.getAttributeMap().getAllAttributes()) {
            attributes.add(observe(instance));
        }
        Collections.sort(attributes, new Comparator<Attribute>() {
            @Override
            public int compare(Attribute a, Attribute b) {
                return a.getName().compareTo(b.getName());
            }
        });
        return attributes;
    }

    /** One attribute of the entity by its registry name, or null when it has none by that name. */
    public static Attribute read(EntityLivingBase entity, String name) {
        IAttributeInstance instance = entity.getAttributeMap().getAttributeInstanceByName(name);
        return instance == null ? null : observe(instance);
    }

    /** Package-private so a test can hand it an attribute whose clamp fails. */
    static Attribute observe(IAttributeInstance instance) {
        List<Modifier> modifiers = new ArrayList<Modifier>();
        for (AttributeModifier modifier : instance.getModifiers()) {
            modifiers.add(new Modifier(modifier.getID().toString(), modifier.getName(),
                    modifier.getOperation(), modifier.getAmount()));
        }
        Collections.sort(modifiers, new Comparator<Modifier>() {
            @Override
            public int compare(Modifier a, Modifier b) {
                return a.getUuid().compareTo(b.getUuid());
            }
        });
        // The limits through the attribute's own clamp, which every value passes: a cap another
        // mod raised shows whether it wrote the limit field, patched the clamp, or registered
        // another attribute under the name. The game keeps the limit fields private.
        IAttribute attribute = instance.getAttribute();
        double base = instance.getBaseValue();
        double value = instance.getAttributeValue();
        double min;
        double max;
        try {
            min = attribute.clampValue(Double.NEGATIVE_INFINITY);
            max = attribute.clampValue(Double.POSITIVE_INFINITY);
        } catch (RuntimeException failed) {
            // A mod's clamp may not expect an infinite value. The limits are an extra; the base,
            // value and modifiers an assertion or inspection needs must still come through.
            reportUnreadableLimits(attribute.getName(), failed);
            return new Attribute(attribute.getName(), base, value, modifiers);
        }
        return new Attribute(attribute.getName(), base, value, modifiers, min, max);
    }

    /**
     * One {@code ERROR} per attribute name per launch: the clamp fails the same way on every
     * inspection, so repeating it would only bury the records around it.
     */
    private static void reportUnreadableLimits(String name, RuntimeException cause) {
        synchronized (UNREADABLE_LIMITS) {
            if (!UNREADABLE_LIMITS.add(name)) {
                return;
            }
        }
        ToolkitLog.error("An attribute's limits cannot be read; its ATTRIBUTE records leave min, max and ranged out",
                name + " " + cause);
    }

    /**
     * One {@code ATTRIBUTE} record per attribute, each followed by one {@code ATTRIBUTE_MODIFIER}
     * per modifier.
     *
     * @param target the entity's registry id, for attribution
     * @param uuid   the entity's UUID
     */
    public static List<LogRecord> records(String target, String uuid, List<Attribute> attributes) {
        List<LogRecord> records = new ArrayList<LogRecord>();
        for (Attribute attribute : attributes) {
            LogRecord record = LogRecord.of(EventType.ATTRIBUTE)
                    .add("target", target)
                    .add("targetUuid", uuid)
                    .add("name", attribute.getName())
                    .addDecimal("base", attribute.getBase())
                    .addDecimal("value", attribute.getValue())
                    .add("modifiers", attribute.getModifiers().size());
            if (attribute.hasLimits()) {
                record.add("min", AttributeLimits.format(attribute.getMin()))
                        .add("max", AttributeLimits.format(attribute.getMax()))
                        .add("ranged", AttributeLimits.ranged(attribute.getMin(), attribute.getMax()));
            }
            records.add(record);
            for (Modifier modifier : attribute.getModifiers()) {
                records.add(LogRecord.of(EventType.ATTRIBUTE_MODIFIER)
                        .add("target", target)
                        .add("targetUuid", uuid)
                        .add("attribute", attribute.getName())
                        .add("uuid", modifier.getUuid())
                        .add("name", modifier.getName())
                        .add("operation", modifier.getOperation())
                        .add("operationName", operationName(modifier.getOperation()))
                        .addDecimal("amount", modifier.getAmount()));
            }
        }
        return records;
    }

    /** {@code add}, {@code multiplyBase} or {@code multiplyTotal}; the number as text otherwise. */
    public static String operationName(int operation) {
        return operation >= 0 && operation < OPERATION_NAMES.length
                ? OPERATION_NAMES[operation] : Integer.toString(operation);
    }

    /** True when the text has the shape of a UUID, so a modifier reference names one by id. */
    public static boolean looksLikeUuid(String text) {
        return text != null && text.toLowerCase(Locale.ROOT)
                .matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }
}
