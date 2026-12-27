package com.mahghuuuls.agenttesttoolkit.logging;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.world.WorldServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RecordContextTest {

    @Test
    @DisplayName("a run that the server started can still end after its worlds are gone")
    void stoppedServer() {
        MinecraftServer server = GameObjects.allocate(DedicatedServer.class);
        for (WorldServer[] none : new WorldServer[][] {new WorldServer[0], null}) {
            server.worlds = none;
            // What the game does when it is asked: without this there is nothing to guard against.
            assertThrows(RuntimeException.class, server::getEntityWorld);
            assertEquals("side=SERVER", RecordContext.stamp(LogRecord.of(EventType.MARK), server).toString()
                    .replaceAll(".*(side=\\S+).*", "$1"));
            assertEquals(-1L, RecordContext.worldTick(server));
        }
    }
}
