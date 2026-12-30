package com.mahghuuuls.agenttesttoolkit.client.picture;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import net.minecraft.block.Block;
import net.minecraft.block.BlockLeaves;
import net.minecraft.init.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which blocks hide the view of a camera inside them, with the game's own blocks. */
class EyesInBlockTest {

    @BeforeAll
    static void blocks() {
        GameObjects.bootstrap();
    }

    private static boolean hides(Block block) {
        return EyesInBlock.hides(block.getDefaultState());
    }

    @Test
    @DisplayName("stone, dirt and wood hide the view; glass, water, a fence and a barrier do not")
    void hidden() {
        for (Block block : new Block[] {Blocks.STONE, Blocks.DIRT, Blocks.LOG, Blocks.NETHERRACK}) {
            assertTrue(hides(block), String.valueOf(block.getRegistryName()));
        }
        for (Block block : new Block[] {Blocks.GLASS, Blocks.WATER, Blocks.OAK_FENCE, Blocks.BARRIER, Blocks.TORCH}) {
            assertFalse(hides(block), String.valueOf(block.getRegistryName()));
        }
    }

    @Test
    @DisplayName("leaves hide nothing, with fancy graphics and with fast ones")
    void leaves() {
        BlockLeaves leaves = Blocks.LEAVES;
        try {
            leaves.setGraphicsLevel(false);
            assertTrue(leaves.getDefaultState().isOpaqueCube(), "the game calls them solid then");
            assertFalse(hides(leaves));
            leaves.setGraphicsLevel(true);
            assertFalse(hides(leaves));
        } finally {
            leaves.setGraphicsLevel(false);
        }
    }

    @Test
    @DisplayName("a covered view is a hidden one, whatever the block says")
    void covered() {
        assertTrue(new EyesInBlock.Seen("a:b", true, false).isHidden());
        assertTrue(new EyesInBlock.Seen("a:b", false, true).isHidden());
        assertFalse(new EyesInBlock.Seen("a:b", false, false).isHidden());
        assertEquals("a:b", new EyesInBlock.Seen("a:b", true, false).getBlock());
    }
}
