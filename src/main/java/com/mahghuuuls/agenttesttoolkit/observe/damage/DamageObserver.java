package com.mahghuuuls.agenttesttoolkit.observe.damage;

import com.mahghuuuls.agenttesttoolkit.logging.EntityNames;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.LoggingCategory;
import com.mahghuuuls.agenttesttoolkit.logging.PendingRecords;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.observe.ObserverGate;
import com.mahghuuuls.agenttesttoolkit.observe.OwnerRule;
import com.mahghuuuls.agenttesttoolkit.state.DiagnosticSession;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSourceIndirect;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.RayTraceResult;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.List;

/**
 * Produces exactly one {@code ENTITY_DAMAGE} record per logical damage attempt.
 *
 * <p>See {@link DamageCorrelation} for why three Forge events are stages rather than
 * duplicates, and {@link DamageCorrelationBuffer} for why entries are held until a tick
 * boundary instead of being emitted at the final stage.
 *
 * <h2>Cancellation, and why two handlers opt in to receiving cancelled events</h2>
 *
 * <p>Forge's dispatcher skips a handler entirely when an event is cancelable, cancelled, and
 * the handler has not opted in. All three damage events are cancelable, and these handlers run
 * last, so any other mod's cancellation is already in effect by the time they would be called.
 *
 * <p>For the attack stage that default is actively wrong. If another mod cancels the attack,
 * the handler never runs, no correlation is opened, and the hit disappears from the log
 * completely. A cancelled hit that leaves no trace is the precise failure this observer exists
 * to prevent, and the not-applied default cannot save it because nothing was created to
 * default. So {@code onLivingAttack} opts in: it must observe every attempt, including ones
 * another mod refuses.
 *
 * <p>{@code onLivingHurt} opts in for accuracy rather than existence. A hurt stage cancelled by
 * another mod did happen, and skipping it would report {@code stoppedAt=ATTACK} for something
 * that actually reached and was stopped at the hurt stage, which have different causes.
 *
 * <p>{@code onLivingDamage} deliberately keeps the default. A cancelled damage event means the
 * damage was not applied, and skipping the handler leaves the correlation at not-applied with
 * {@code stoppedAt=HURT}, which is exactly right. Opting in there would flip the outcome to
 * applied for damage that never touched health.
 */
public final class DamageObserver implements PendingRecords.Flusher {

    private final DamageCorrelationBuffer<Entity> buffer = new DamageCorrelationBuffer<Entity>();

    /**
     * Projectiles seen hitting an entity and not yet matched to a hit, by the victim's UUID.
     *
     * <p>Some sources never name the projectile: a Wither skull's hit names the Wither as both
     * sources. Forge's impact event, posted just before the hit, is the only place the skull and
     * its victim meet, so the first hit on that victim after the impact, in the same tick, gets
     * the projectile from here when its sources do not name it. The impact is used up by that
     * hit, and emptied at every tick end.
     */
    private final ImpactMemory impacts = new ImpactMemory();

    /** Lowest priority and not for cancelled events: a cancelled impact strikes nothing. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onProjectileImpact(ProjectileImpactEvent event) {
        Entity projectile = event.getEntity();
        RayTraceResult ray = event.getRayTraceResult();
        if (projectile == null || projectile.world == null || projectile.world.isRemote || ray == null
                || ray.entityHit == null || !ToolkitState.isEnabled(LoggingCategory.ENTITY_DAMAGE)) {
            return;
        }
        impacts.struck(ray.entityHit.getUniqueID().toString(), EntityNames.typeOf(projectile),
                projectile.getUniqueID().toString(), ray.entityHit.world.getTotalWorldTime());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onLivingAttack(LivingAttackEvent event) {
        EntityLivingBase target = event.getEntityLiving();
        if (!shouldObserve(target)) {
            return;
        }
        DiagnosticSession session = ToolkitState.getActiveSession();
        buffer.onAttack(target,
                target.world.getTotalWorldTime(),
                target.world.provider.getDimension(),
                RecordContext.side(target.world),
                session == null ? null : session.getName(),
                session == null ? -1L : session.getTick(),
                event.getSource() == null ? null : event.getSource().getDamageType(),
                event.getAmount(),
                target.getHealth(),
                sourcesOf(target, event.getSource()));
    }

    /**
     * Both sources of a hit as text, read now, since the record is written later; the owner rule;
     * and a projectile that struck this target in this tick that neither source names, used up
     * by this hit.
     */
    private DamageCorrelation.Sources sourcesOf(EntityLivingBase target, DamageSource source) {
        Entity immediate = source == null ? null : source.getImmediateSource();
        Entity trueSource = source == null ? null : source.getTrueSource();
        String immediateUuid = immediate == null ? null : immediate.getUniqueID().toString();
        String trueUuid = trueSource == null ? null : trueSource.getUniqueID().toString();
        boolean ownerUnknown = OwnerRule.ownerUnknown(source instanceof EntityDamageSourceIndirect,
                immediateUuid, trueUuid);
        ImpactMemory.Impact impact =
                impacts.take(target.getUniqueID().toString(), target.world.getTotalWorldTime());
        boolean unnamed = impact != null
                && !impact.uuid.equals(immediateUuid) && !impact.uuid.equals(trueUuid);
        return new DamageCorrelation.Sources(
                immediate == null ? null : EntityNames.typeOf(immediate), immediateUuid,
                trueSource == null ? null : EntityNames.typeOf(trueSource), trueUuid,
                ownerUnknown,
                unnamed ? impact.type : null, unnamed ? impact.uuid : null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onLivingHurt(LivingHurtEvent event) {
        EntityLivingBase target = event.getEntityLiving();
        if (!shouldObserve(target)) {
            return;
        }
        buffer.onHurt(target, event.getAmount());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDamage(LivingDamageEvent event) {
        EntityLivingBase target = event.getEntityLiving();
        if (!shouldObserve(target)) {
            return;
        }
        buffer.onDamage(target, event.getAmount());
    }

    /**
     * Flushes at the end of the server tick.
     *
     * <p>Damage resolves synchronously within a tick, so by this point every attempt observed
     * during it has finished advancing through whatever stages it was going to reach. This is
     * also why health after the fact can be read directly rather than computed by subtraction:
     * the game has already applied the damage.
     */
    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        impacts.clear();
        if (buffer.isEmpty()) {
            return;
        }
        List<DamageCorrelationBuffer.Entry<Entity>> drained = buffer.drain();
        for (DamageCorrelationBuffer.Entry<Entity> entry : drained) {
            emit(entry.getTarget(), entry.getCorrelation());
        }
    }

    /**
     * Writes one target's finished hits now, before its death record (ARC-025). Every stage of
     * a normal hit fires before the death it causes, so nothing is split.
     */
    @Override
    public void flushFinished(Object target) {
        if (!(target instanceof Entity) || buffer.isEmpty()) {
            return;
        }
        for (DamageCorrelationBuffer.Entry<Entity> entry : buffer.drainFinished((Entity) target)) {
            emit(entry.getTarget(), entry.getCorrelation());
        }
    }

    /**
     * Writes everything pending now, before a logging change (ARC-025). Commands never run
     * inside a damage call, so every pending hit has gone as far as it will go; after a disable
     * the stage handlers are gated off and an open entry could never complete anyway.
     */
    @Override
    public void flushAll() {
        if (buffer.isEmpty()) {
            return;
        }
        for (DamageCorrelationBuffer.Entry<Entity> entry : buffer.drain()) {
            emit(entry.getTarget(), entry.getCorrelation());
        }
    }

    private void emit(Entity target, DamageCorrelation correlation) {
        LogRecord record = LogRecord.of(EventType.ENTITY_DAMAGE);

        // Every context field comes from the correlation rather than from the current moment,
        // because the record is written up to a tick after the attack was observed. Reading
        // the session tick here instead would report the following tick's value, since the
        // session ticker is registered first and has already advanced it by the time this runs.
        record.add("side", correlation.getSide());
        record.add("worldTick", correlation.getWorldTick());
        if (correlation.getSessionName() != null) {
            record.add("session", correlation.getSessionName());
            record.add("sessionTick", correlation.getSessionTick());
        }

        ResourceLocation id = EntityList.getKey(target);
        record.add("target", id == null ? null : id.toString());
        record.add("targetId", target.getEntityId());
        record.add("targetUuid", target.getUniqueID().toString());
        if (target.hasCustomName()) {
            record.add("name", target.getCustomNameTag());
        }
        record.add("dimension", correlation.getDimension());

        record.addDecimal("amountRaw", correlation.getAmountRaw());
        if (correlation.reachedHurt()) {
            record.addDecimal("amountPreMitigation", correlation.getAmountPreMitigation());
        }
        if (correlation.reachedDamage()) {
            record.addDecimal("amountFinal", correlation.getAmountFinal());
        }

        record.addDecimal("healthBefore", correlation.getHealthBefore());
        if (target instanceof EntityLivingBase) {
            // Read now rather than computed as healthBefore minus amountFinal. A read reflects
            // whatever the game actually did, including effects the three stages do not expose,
            // and disagreeing with the subtraction is itself diagnostically useful.
            record.addDecimal("healthAfter", ((EntityLivingBase) target).getHealth());
        }

        record.add("source", correlation.getSource());
        record.add("outcome", correlation.getOutcome());
        record.add("stoppedAt", correlation.getStoppedAt());

        // Added after the fields earlier versions wrote, so their order is kept for older parsers.
        DamageCorrelation.Sources sources = correlation.getSources();
        EntityNames.add(record, "immediateSource", sources.getImmediateType(), sources.getImmediateUuid());
        EntityNames.add(record, "trueSource", sources.getTrueType(), sources.getTrueUuid());
        if (sources.isOwnerUnknown()) {
            record.add("owner", "unknown");
        }
        record.add("projectile", sources.getProjectileType());
        record.add("projectileUuid", sources.getProjectileUuid());

        ToolkitLog.write(record);
    }

    /**
     * Discards pending correlations when the server stops.
     *
     * <p>In-flight, server-bound state must not survive the server it is bound to.
     * Entries hold entity references from a world about to unload, and this observer
     * is registered permanently, so a crash between the attack stage and the tick-end flush
     * would otherwise leak them into the next world's first tick.
     *
     * <p>Distinct from {@code ToolkitState}, which deliberately survives a server stop.
     */
    public int discardPending() {
        impacts.clear();
        return buffer.discardPending();
    }

    private static boolean shouldObserve(EntityLivingBase target) {
        if (target == null || target.world == null) {
            return false;
        }
        // Filtered on the victim's position. Damage from a distant source into a filtered
        // region is still damage happening in that region, which is what an operator narrowing
        // to an arena is asking about.
        return ObserverGate.shouldRecord(LoggingCategory.ENTITY_DAMAGE, target.world.isRemote,
                target.world.provider.getDimension(), target.posX, target.posY, target.posZ);
    }
}
