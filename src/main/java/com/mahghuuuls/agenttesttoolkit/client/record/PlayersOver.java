package com.mahghuuuls.agenttesttoolkit.client.record;

import net.minecraft.client.Minecraft;

/** Told once how the wait of a recording for its players ended. */
public interface PlayersOver {

    /**
     * @param refusal why the recording did not start; null when it did
     * @param highest the most other players one frame drew while it waited
     */
    void over(Minecraft mc, String refusal, int highest);
}
