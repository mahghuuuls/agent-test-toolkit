package com.mahghuuuls.agenttesttoolkit.client.record;

import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * The wait of a {@code frames} recording for the players it asks to see drawn. Registered by
 * {@link Recordings} while it waits, and only then.
 */
final class PlayersWait {

    final int seconds;
    final long requestTick;
    final int asked;
    final PlayersOver over;
    private final DrawnPlayers players;
    private int ticksLeft;
    private int highest;

    PlayersWait(int seconds, long requestTick, int asked, int ticks, PlayersOver over) {
        this.seconds = seconds;
        this.requestTick = requestTick;
        this.asked = asked;
        this.over = over;
        this.players = new DrawnPlayers(asked);
        this.ticksLeft = ticks;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onFrameStart(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            players.frameStart();
        }
    }

    @SubscribeEvent
    public void onDrawn(RenderPlayerEvent.Post event) {
        if (event.getEntityPlayer() != Minecraft.getMinecraft().player) {
            players.drawn(event.getEntityPlayer().getEntityId());
            highest = Math.max(highest, players.inLastFrame());
        }
    }

    /** The end of a client tick, when the last frame is whole. */
    boolean isMet() {
        return players.inLastFrame() >= asked;
    }

    /** One tick of the wait; false when its time is over. */
    boolean tick() {
        return --ticksLeft > 0;
    }

    int highest() {
        return highest;
    }
}
