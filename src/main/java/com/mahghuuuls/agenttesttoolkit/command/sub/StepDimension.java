package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

/** The world a step with an optional {@code dimension=} acts on. */
final class StepDimension {

    static final String OPTION = "dimension";
    /** Failure key for a dimension that exists and is not loaded, for a step that starts none. */
    static final String KEY_NOT_LOADED = com.mahghuuuls.agenttesttoolkit.inspect.LoadedPositions.KEY_NOT_LOADED;

    private StepDimension() {
    }

    /** The asked dimension, or the sender's own when none was. */
    static int id(ICommandSender sender, Integer asked) {
        return asked != null ? asked : sender.getEntityWorld().provider.getDimension();
    }

    /**
     * The loaded world, never loading one: {@link DimensionManager#getWorld} only looks it up, while
     * the server's own lookup starts the dimension.
     */
    static WorldServer loaded(int dimension) throws CommandException {
        requireKnown(dimension);
        WorldServer world = DimensionManager.getWorld(dimension);
        if (world == null) {
            ToolkitLog.error("Dimension not loaded", String.valueOf(dimension));
            throw new CommandException(KEY_NOT_LOADED, "dimension " + dimension);
        }
        return world;
    }

    /** The world, started when it exists and is not loaded. */
    static WorldServer started(int dimension) throws CommandException {
        requireKnown(dimension);
        if (DimensionManager.getWorld(dimension) == null) {
            DimensionManager.initDimension(dimension);
        }
        return loaded(dimension);
    }

    private static void requireKnown(int dimension) throws CommandException {
        if (!DimensionManager.isDimensionRegistered(dimension)) {
            ToolkitLog.error("Unknown dimension", String.valueOf(dimension));
            throw new CommandException(DimensionSubCommand.KEY_UNKNOWN, dimension);
        }
    }
}
