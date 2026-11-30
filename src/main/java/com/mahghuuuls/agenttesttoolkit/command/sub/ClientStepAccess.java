package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inspect.EntityTarget;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.net.InputRequest;
import com.mahghuuuls.agenttesttoolkit.net.PlayerActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.ScreenRequest;
import com.mahghuuuls.agenttesttoolkit.net.TeleportPending;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What a client step reads from the game and does to it for one player: finding the named player,
 * what the server knows about that player's client, the entities a selector names as that player,
 * and sending the step to that client.
 *
 * <p>The one seam between the step's choices and the game. Each call takes the player it is
 * about, so a test can tell which player every part of a step used: after {@code client for}, the
 * target and never the sender. {@link #GAME} is the only implementation the mod uses.
 */
interface ClientStepAccess {

    /**
     * The online player a step names, as {@code CommandBase.getPlayer} finds them.
     *
     * @throws net.minecraft.command.PlayerNotFoundException when no such player is online
     */
    EntityPlayerMP findPlayer(MinecraftServer server, ICommandSender sender, String name) throws CommandException;

    /** What the server knows about this player and their client, for the refusal checks of this step. */
    ClientRequestGate.Facts facts(EntityPlayerMP player, String step);

    /**
     * Every entity a selector or UUID names, resolved as for this player (so {@code @s} and
     * {@code @p} are that player and its nearest), that is loaded in its dimension and not dead.
     */
    List<Entity> loadedTargets(MinecraftServer server, EntityPlayerMP player, String name);

    /** Whether this block is loaded in this player's dimension. */
    boolean isBlockLoaded(EntityPlayerMP player, BlockPos pos);

    /** Whether a teleport of this player waits for the client's confirmation, so a turn must be held. */
    TeleportPending.State teleport(EntityPlayerMP player);

    /** The player online with this UUID now, the one a held step is sent to; null when gone. */
    EntityPlayerMP online(MinecraftServer server, UUID player);

    /**
     * Says the failure of a held step that was never sent to whoever asked for it, as a late
     * failure line ({@link com.mahghuuuls.agenttesttoolkit.command.InboxClientFailures#sayNotSent}).
     *
     * @param requester the player who asked; null when no player did
     * @param request   whether a single inbox request asked it, rather than a typed command
     */
    void sayLate(MinecraftServer server, UUID requester, boolean request, String name, String reason);

    /** Whether this player's connection is the single-player host's own, which a leave need not log out. */
    boolean isLocal(EntityPlayerMP player);

    /**
     * Sends a step message to this player's client; false when the channel would not send it,
     * because the client is too old to read it.
     */
    boolean send(EntityPlayerMP player, IMessage message);

    /** The game itself. */
    ClientStepAccess GAME = new ClientStepAccess() {
        @Override
        public EntityPlayerMP findPlayer(MinecraftServer server, ICommandSender sender, String name)
                throws CommandException {
            return CommandBase.getPlayer(server, sender, name);
        }

        @Override
        public ClientRequestGate.Facts facts(EntityPlayerMP player, String step) {
            return new ClientRequestGate.Facts(
                    player.getHealth() <= 0.0F,
                    ClientCapabilities.isBusy(player, com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader.get()
                            .getInboxRejoinWindowSeconds() * 1000L),
                    ToolkitChannel.clientSpeaksActions(player),
                    ClientCapabilities.allowsActions(player),
                    ClientCapabilities.helloVersion(player),
                    ClientCapabilities.isStepPending(player, step));
        }

        @Override
        public List<Entity> loadedTargets(MinecraftServer server, EntityPlayerMP player, String name) {
            // A mob in its death animation is found only by its UUID: the UUID lookup returns it
            // until it is removed, while a vanilla selector already skips it. The selector reads the
            // player's position with the permission of devtool, so a target who is not an
            // operator still matches (REQ-292).
            List<Entity> found = new ArrayList<Entity>();
            try {
                for (Entity entity : EntityTarget.matchAll(server, new StepSelectorSender(player), name)) {
                    if (entity.world == player.world && !entity.isDead) {
                        found.add(entity);
                    }
                }
            } catch (CommandException unmatched) {
                // A selector the engine cannot read finds nothing, the same as one that matches nothing.
            }
            return found;
        }

        @Override
        public boolean isBlockLoaded(EntityPlayerMP player, BlockPos pos) {
            return player.world.isBlockLoaded(pos);
        }

        @Override
        public TeleportPending.State teleport(EntityPlayerMP player) {
            return TeleportPending.of(player);
        }

        @Override
        public EntityPlayerMP online(MinecraftServer server, UUID player) {
            return server == null || server.getPlayerList() == null ? null
                    : server.getPlayerList().getPlayerByUUID(player);
        }

        @Override
        public void sayLate(MinecraftServer server, UUID requester, boolean request, String name, String reason) {
            com.mahghuuuls.agenttesttoolkit.command.InboxClientFailures.sayNotSent(server, requester, request, name,
                    reason);
        }

        @Override
        public boolean isLocal(EntityPlayerMP player) {
            return player.connection.getNetworkManager().isLocalChannel();
        }

        @Override
        public boolean send(EntityPlayerMP player, IMessage message) {
            if (message instanceof ClientActionRequest) {
                ToolkitChannel.send((ClientActionRequest) message, player);
                return true;
            }
            if (message instanceof PlayerActionRequest) {
                ToolkitChannel.send((PlayerActionRequest) message, player);
                return true;
            }
            if (message instanceof InputRequest) {
                return ToolkitChannel.send((InputRequest) message, player);
            }
            if (message instanceof ScreenRequest) {
                return ToolkitChannel.send((ScreenRequest) message, player);
            }
            throw new IllegalArgumentException("not a client step message: " + message);
        }
    };
}
