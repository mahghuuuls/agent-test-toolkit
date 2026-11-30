package com.mahghuuuls.agenttesttoolkit.command.sub;

import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.world.World;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The sender a client step's selectors resolve as: it has the selector permission whatever the
 * target player's own level, so {@code client for <player>} with a selector works for a target
 * who is not an operator (REQ-292), and it reads everything else from that player.
 */
class StepSelectorSenderTest {

    /** A player who is not an operator, at a known place, who records any message sent to them. */
    private static final class NotOperator implements ICommandSender {
        int messages;

        @Override
        public String getName() {
            return "Second";
        }

        @Override
        public void sendMessage(ITextComponent component) {
            messages++;
        }

        @Override
        public boolean canUseCommand(int permLevel, String commandName) {
            return false;
        }

        @Override
        public BlockPos getPosition() {
            return new BlockPos(1, 2, 3);
        }

        @Override
        public Vec3d getPositionVector() {
            return new Vec3d(1.5, 2.0, 3.5);
        }

        @Override
        public World getEntityWorld() {
            return null;
        }

        @Override
        public Entity getCommandSenderEntity() {
            return null;
        }

        @Override
        public MinecraftServer getServer() {
            return null;
        }
    }

    @Test
    @DisplayName("the selector check passes for a player who is not an operator; other checks stay theirs")
    void selectorPermissionOnly() {
        StepSelectorSender sender = new StepSelectorSender(new NotOperator());
        assertTrue(sender.canUseCommand(1, "@"));
        assertTrue(sender.canUseCommand(2, "@"));
        assertFalse(sender.canUseCommand(2, "op"));
        assertFalse(sender.canUseCommand(0, "devtool"));
    }

    @Test
    @DisplayName("the name and place a selector sorts by are the player's")
    void readsThePlayer() {
        StepSelectorSender sender = new StepSelectorSender(new NotOperator());
        assertEquals("Second", sender.getName());
        assertEquals(new BlockPos(1, 2, 3), sender.getPosition());
        assertEquals(new Vec3d(1.5, 2.0, 3.5), sender.getPositionVector());
    }

    @Test
    @DisplayName("a message from the selector engine does not reach the target's chat")
    void messagesDropped() {
        NotOperator player = new NotOperator();
        new StepSelectorSender(player).sendMessage(null);
        assertEquals(0, player.messages);
    }

    @Test
    @DisplayName("every sender method is declared, so none falls back to an interface default")
    void noInterfaceDefaultLeft() {
        for (Method method : ICommandSender.class.getMethods()) {
            if (Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            try {
                StepSelectorSender.class.getDeclaredMethod(method.getName(), method.getParameterTypes());
            } catch (NoSuchMethodException missing) {
                fail("StepSelectorSender does not declare " + method.getName());
            }
        }
    }
}
