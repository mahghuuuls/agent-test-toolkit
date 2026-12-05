package com.mahghuuuls.agenttesttoolkit.inspect;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;

import java.util.List;

/**
 * Who rides what, read the same way for every record that names it: the inspections, the riding
 * assertions and the ride step.
 */
public final class Riding {

    /** The word for no vehicle, in records and in a riding assertion. */
    public static final String NONE = "none";

    private Riding() {
    }

    /**
     * Adds {@code vehicle} (its type, or {@code none}) with {@code vehicleUuid}, and
     * {@code passengers} (a count) with {@code passengerUuids} when there are any.
     */
    public static void addTo(LogRecord record, Entity entity) {
        Entity vehicle = entity.getRidingEntity();
        record.add("vehicle", vehicle == null ? NONE : typeOf(vehicle));
        if (vehicle != null) {
            record.add("vehicleUuid", vehicle.getUniqueID().toString());
        }
        List<Entity> passengers = entity.getPassengers();
        record.add("passengers", passengers.size());
        if (!passengers.isEmpty()) {
            record.add("passengerUuids", passengerUuids(entity));
        }
    }

    /** The UUID of what the entity rides, or {@link #NONE}. */
    public static String vehicleUuid(Entity entity) {
        Entity vehicle = entity.getRidingEntity();
        return vehicle == null ? NONE : vehicle.getUniqueID().toString();
    }

    /** The passengers' UUIDs, comma separated, in the game's order; empty for none. */
    public static String passengerUuids(Entity entity) {
        StringBuilder out = new StringBuilder();
        for (Entity passenger : entity.getPassengers()) {
            out.append(out.length() == 0 ? "" : ",").append(passenger.getUniqueID());
        }
        return out.toString();
    }

    /**
     * An entity's registry id; a player has none, so {@code minecraft:player}, as the toolkit's other
     * records name a player; an unregistered entity, its class's simple name.
     */
    public static String typeOf(Entity entity) {
        if (entity instanceof EntityPlayer) {
            return "minecraft:player";
        }
        ResourceLocation id = EntityList.getKey(entity);
        return id == null ? entity.getClass().getSimpleName() : id.toString();
    }
}
