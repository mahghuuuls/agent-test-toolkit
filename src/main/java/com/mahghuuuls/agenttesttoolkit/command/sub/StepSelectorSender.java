package com.mahghuuuls.agenttesttoolkit.command.sub;

import net.minecraft.command.CommandResultStats;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.world.World;

/**
 * The player a client step acts for, as the selector engine reads it: that player's name, world,
 * position and entity, with the selector permission of the {@code devtool} command that sent the
 * step (REQ-292).
 *
 * <p>Needed because {@code client for <player>} resolves selectors as the target, and the
 * engine refuses every selector, silently, for a sender without permission level 1. A target who
 * is not an operator then matched nothing. Only built after {@code devtool} itself passed its
 * permission check, so the selector permission it grants is never more than the sender already had.
 *
 * <p>Messages the engine sends, such as an unknown entity type, are dropped: they would reach the
 * target's chat, not the operator who typed the step, who sees the step's own refusal instead.
 */
final class StepSelectorSender implements ICommandSender {

    /** The command name the selector engine checks before it matches anything. */
    static final String SELECTOR_PERMISSION = "@";

    private final ICommandSender player;

    /** @param player the player the step acts for; any sender, so a test can stand one in */
    StepSelectorSender(ICommandSender player) {
        this.player = player;
    }

    @Override
    public String getName() {
        return player.getName();
    }

    @Override
    public ITextComponent getDisplayName() {
        return player.getDisplayName();
    }

    @Override
    public void sendMessage(ITextComponent component) {
        // Dropped on purpose; see the class comment.
    }

    @Override
    public boolean canUseCommand(int permLevel, String commandName) {
        return SELECTOR_PERMISSION.equals(commandName) || player.canUseCommand(permLevel, commandName);
    }

    @Override
    public BlockPos getPosition() {
        return player.getPosition();
    }

    @Override
    public Vec3d getPositionVector() {
        return player.getPositionVector();
    }

    @Override
    public World getEntityWorld() {
        return player.getEntityWorld();
    }

    @Override
    public Entity getCommandSenderEntity() {
        return player.getCommandSenderEntity();
    }

    @Override
    public boolean sendCommandFeedback() {
        return player.sendCommandFeedback();
    }

    @Override
    public void setCommandStat(CommandResultStats.Type type, int amount) {
        player.setCommandStat(type, amount);
    }

    @Override
    public MinecraftServer getServer() {
        return player.getServer();
    }
}
