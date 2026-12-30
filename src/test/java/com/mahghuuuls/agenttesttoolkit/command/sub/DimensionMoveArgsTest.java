package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.world.PlacingTeleporter;
import net.minecraft.command.CommandException;
import net.minecraft.command.NumberInvalidException;
import net.minecraft.command.WrongUsageException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code devtool dimension move}'s words and checks: a player and a dimension, then nothing, a
 * position, or a position and a view, and an optional {@code wait=arrived}; no {@code ~}, since
 * the player's own place is in another dimension; the refusals in the order they are checked;
 * and the Overworld's default, while every other dimension, the End included, needs a position.
 */
class DimensionMoveArgsTest {

    private static String[] words(String line) {
        return line.split(" ");
    }

    @Test
    @DisplayName("a player and a dimension alone ask for the dimension's default place and keep the view")
    void defaults() throws CommandException {
        DimensionSubCommand.Request request = DimensionSubCommand.parse(words("Alex -1"));
        assertEquals("Alex", request.player);
        assertEquals(-1, request.dimension);
        assertNull(request.position);
        assertNull(request.view);
        assertFalse(request.waitArrived);

        request = DimensionSubCommand.parse(words("Alex 1 wait=arrived"));
        assertEquals(1, request.dimension);
        assertNull(request.position);
        assertTrue(request.waitArrived);
    }

    @Test
    @DisplayName("a position is absolute with a whole x and z at the block's centre; a view follows it")
    void positionAndView() throws CommandException {
        DimensionSubCommand.Request request = DimensionSubCommand.parse(words("Alex -1 10 70 -5"));
        assertArrayEquals(new double[] {10.5D, 70.0D, -4.5D}, request.position, 1e-9);
        assertNull(request.view);

        request = DimensionSubCommand.parse(words("Alex -1 10.25 70 -5.75 180 -45 WAIT=ARRIVED"));
        assertArrayEquals(new double[] {10.25D, 70.0D, -5.75D}, request.position, 1e-9);
        assertArrayEquals(new float[] {180.0F, -45.0F}, request.view, 1e-6F);
        assertTrue(request.waitArrived);
    }

    @Test
    @DisplayName("one, two, four or six numbers, a ~, a word for a dimension and a pitch beyond 90 are refused")
    void refusedWords() {
        assertThrows(WrongUsageException.class, () -> DimensionSubCommand.parse(words("Alex")));
        assertThrows(WrongUsageException.class, () -> DimensionSubCommand.parse(words("Alex -1 10")));
        assertThrows(WrongUsageException.class, () -> DimensionSubCommand.parse(words("Alex -1 10 70")));
        assertThrows(WrongUsageException.class, () -> DimensionSubCommand.parse(words("Alex -1 10 70 5 90")));
        assertThrows(WrongUsageException.class,
                () -> DimensionSubCommand.parse(words("Alex -1 10 70 5 90 0 1")));
        assertThrows(WrongUsageException.class, () -> DimensionSubCommand.parse(words("Alex -1 ~ 70 5")));
        assertThrows(WrongUsageException.class,
                () -> DimensionSubCommand.parse(words("Alex -1 wait=arrived 10 70 5")),
                "the wait comes last");
        assertThrows(NumberInvalidException.class, () -> DimensionSubCommand.parse(words("Alex nether")));
        assertThrows(NumberInvalidException.class,
                () -> DimensionSubCommand.parse(words("Alex -1 10 70 5 0 91")));
    }

    @Test
    @DisplayName("refusals in order: unknown dimension, the same one, riding, dead, then a position needed")
    void refusalOrder() {
        assertEquals(DimensionSubCommand.KEY_UNKNOWN, DimensionSubCommand.refusal(false, 0, 0, true, true, false, false));
        assertEquals(DimensionSubCommand.KEY_SAME, DimensionSubCommand.refusal(true, 0, 0, true, true, false, false));
        assertEquals(DimensionSubCommand.KEY_RIDING, DimensionSubCommand.refusal(true, 0, -1, true, true, false, false));
        assertEquals(DimensionSubCommand.KEY_DEAD, DimensionSubCommand.refusal(true, 0, -1, false, true, false, false));
        assertEquals(DimensionSubCommand.KEY_POSITION_REQUIRED,
                DimensionSubCommand.refusal(true, 0, -1, false, false, false, false));
        assertNull(DimensionSubCommand.refusal(true, 0, -1, false, false, true, false));
        assertNull(DimensionSubCommand.refusal(true, -1, 0, false, false, false, false), "the Overworld has a default");
        assertEquals(DimensionSubCommand.KEY_POSITION_REQUIRED,
                DimensionSubCommand.refusal(true, 0, 1, false, false, false, false), "the End has no default");
    }

    @Test
    @DisplayName("dimension move @p 1 with no position is refused positionRequired, since the End's spawn can be over the void")
    void endNeedsPosition() throws CommandException {
        DimensionSubCommand.Request request = DimensionSubCommand.parse(words("@p 1"));
        assertEquals(DimensionSubCommand.KEY_POSITION_REQUIRED, DimensionSubCommand.refusal(true, 0, request.dimension,
                false, false, request.position != null, false));
        request = DimensionSubCommand.parse(words("@p 1 100 49 0"));
        assertNull(DimensionSubCommand.refusal(true, 0, request.dimension, false, false, request.position != null, false),
                "with a position the End is a move like any other");
    }

    @Test
    @DisplayName("only the Overworld has a default place, and the record names which was asked")
    void defaultsByDimension() {
        assertTrue(DimensionSubCommand.hasDefault(0));
        assertFalse(DimensionSubCommand.hasDefault(1));
        assertFalse(DimensionSubCommand.hasDefault(-1));
        assertFalse(DimensionSubCommand.hasDefault(7));
        assertEquals(PlacingTeleporter.ASKED_POSITION, PlacingTeleporter.askedFor(true));
        assertEquals(PlacingTeleporter.ASKED_SPAWN, PlacingTeleporter.askedFor(false));
    }

    @Test
    @DisplayName("same=teleport and wait=arrived go last, in any order, each once")
    void sameWord() throws CommandException {
        for (String line : new String[] {"Alex -1 1 2 3 same=teleport wait=arrived", "Alex -1 1 2 3 wait=arrived same=teleport"}) {
            DimensionSubCommand.Request request = DimensionSubCommand.parse(words(line));
            assertTrue(request.sameTeleport && request.waitArrived, line);
        }
        assertFalse(DimensionSubCommand.parse(words("Alex -1 1 2 3 wait=arrived")).sameTeleport);
        for (String wrong : new String[] {"Alex -1 same=teleport same=teleport", "Alex -1 wait=arrived same=teleport wait=arrived",
                "Alex -1 same=stay"}) {
            assertThrows(WrongUsageException.class, () -> DimensionSubCommand.parse(words(wrong)), wrong);
        }
    }

    @Test
    @DisplayName("same=teleport lifts only the refusal of the same dimension")
    void sameRefusals() {
        assertNull(DimensionSubCommand.refusal(true, -1, -1, false, false, true, true));
        assertNull(DimensionSubCommand.refusal(true, 0, 0, false, false, false, true), "the Overworld has a default");
        assertEquals(DimensionSubCommand.KEY_RIDING, DimensionSubCommand.refusal(true, 0, 0, true, false, true, true));
        assertEquals(DimensionSubCommand.KEY_DEAD, DimensionSubCommand.refusal(true, 0, 0, false, true, true, true));
        assertEquals(DimensionSubCommand.KEY_POSITION_REQUIRED,
                DimensionSubCommand.refusal(true, -1, -1, false, false, false, true));
    }
}
