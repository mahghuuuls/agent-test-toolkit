package com.mahghuuuls.agenttesttoolkit.observe;

import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.entity.projectile.EntityLlamaSpit;
import net.minecraft.entity.projectile.EntityThrowable;

/** Who is behind a vanilla projectile, as the observers read it. */
public final class Projectiles {

    private Projectiles() {
    }

    /**
     * Who shot or threw a vanilla projectile, or null when the game no longer knows or the entity
     * is not one of these kinds. Read from the projectile itself, so it is what the game would
     * credit a hit to at this moment.
     */
    public static Entity shooterOf(Entity projectile) {
        if (projectile instanceof EntityArrow) {
            return ((EntityArrow) projectile).shootingEntity;
        }
        if (projectile instanceof EntityThrowable) {
            return ((EntityThrowable) projectile).getThrower();
        }
        if (projectile instanceof EntityFireball) {
            return ((EntityFireball) projectile).shootingEntity;
        }
        if (projectile instanceof EntityLlamaSpit) {
            return ((EntityLlamaSpit) projectile).owner;
        }
        return null;
    }
}
