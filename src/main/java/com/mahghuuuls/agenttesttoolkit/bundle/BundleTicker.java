package com.mahghuuuls.agenttesttoolkit.bundle;

import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Drives the bundle scheduler once per server tick.
 *
 * <p>Subscribed permanently at initialization: with nothing running the
 * handler costs one emptiness check. The same always-registered, cheaply-gated approach the
 * session ticker and the observers use.
 *
 * <p>Only the END phase is counted, for the same reason as {@code SessionTicker}: Forge fires
 * both START and END every tick, so advancing on both would double the rate and make
 * {@code durationTicks} disagree with the world clock by a factor of two.
 *
 * <p>Work that bundles wait on and that must be done first in the tick (sending the client steps
 * held for a teleport) runs here, just before the bundles advance, rather than in a handler of its
 * own: the order of two handlers of one event would rest on the order they were registered in.
 */
public final class BundleTicker {

    private final BundleRecorder recorder = new BundleRecorder();
    /** Run at each tick's end before the bundles advance; never null. */
    private final Runnable beforeBundles;

    public BundleTicker() {
        this(null);
    }

    /** @param beforeBundles run at each tick's end just before the bundles advance; null for nothing */
    public BundleTicker(Runnable beforeBundles) {
        this.beforeBundles = beforeBundles == null ? new Runnable() {
            @Override
            public void run() {
            }
        } : beforeBundles;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            beforeBundles.run();
            Bundles.scheduler().tick(recorder);
        }
    }
}
