package com.mahghuuuls.agenttesttoolkit.observe;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleScheduler;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.logging.EntityNames;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.OperatorBinding;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.DamageSource;
import net.minecraft.util.text.ITextComponent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.UUID;

/**
 * The death of an operator: the player a running bundle acts as, or the session's operator.
 *
 * <p>Writes one {@code OPERATOR_DEATH} record whatever logging is on, since a death changes what
 * every later step of a test means and must never depend on a category being enabled, then tells
 * the scheduler, which stops the runs of that player that do not allow it. Unlike the other
 * observers it reads the bundle scheduler: whether a dead player is an operator is the
 * scheduler's knowledge, and the stop is the scheduler's to make.
 *
 * <p>Lowest priority and not for cancelled events, so a mod that prevents the death is heard
 * first. A totem of undying prevents the death before the event is posted, so it writes nothing.
 * Another player's death is not an operator's and is ignored.
 */
public final class OperatorDeathObserver {

    private static final String NONE = EntityNames.NONE;

    /** The last death recorded, so one death posted twice writes one record. */
    private UUID lastPlayer;
    private long lastTick = Long.MIN_VALUE;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntityLiving() instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) event.getEntityLiving();
        if (player.world == null || player.world.isRemote) {
            return;
        }
        UUID id = player.getUniqueID();
        long tick = player.world.getTotalWorldTime();
        if (id.equals(lastPlayer) && tick == lastTick) {
            return;
        }
        BundleScheduler scheduler = Bundles.scheduler();
        BundleExecution running = scheduler.runningFor(id);
        OperatorBinding session = ToolkitState.getOperator();
        if (running == null && (session == null || !session.isPlayer(id))) {
            return;
        }
        lastPlayer = id;
        lastTick = tick;

        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.OPERATOR_DEATH),
                RecordContext.snapshot(player.world));
        SessionStamp.apply(record);
        record.add("player", player.getName());
        record.add("playerUuid", id.toString());
        record.addEntityPos("pos", player.posX, player.posY, player.posZ);
        record.add("dimension", player.world.provider.getDimension());
        DamageSource source = event.getSource();
        record.add("damageType", source == null ? NONE : source.getDamageType());
        EntityNames.add(record, "trueSource", source == null ? null : source.getTrueSource());
        EntityNames.add(record, "immediateSource", source == null ? null : source.getImmediateSource());
        ITextComponent message = player.getCombatTracker().getDeathMessage();
        record.add("deathMessage", message == null ? NONE : message.getUnformattedText());
        record.add("bundle", running == null ? NONE : running.getBundleName());
        int step = running == null ? -1 : running.getLastDispatchedIndex();
        record.add("step", step < 0 ? NONE : String.valueOf(step));
        ToolkitLog.write(record);

        scheduler.operatorDied(id);
    }
}
