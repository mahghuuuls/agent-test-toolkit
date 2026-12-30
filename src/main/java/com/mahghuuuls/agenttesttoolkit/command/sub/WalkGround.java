package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import com.mahghuuuls.agenttesttoolkit.net.WalkState;
import com.mahghuuuls.agenttesttoolkit.walk.WalkAnswer;
import com.mahghuuuls.agenttesttoolkit.walk.WalkPlace;
import com.mahghuuuls.agenttesttoolkit.walk.WalkRun;
import com.mahghuuuls.agenttesttoolkit.walk.WalkStage;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/** The owner of a tour in the game: moved once to each place, and free there. */
final class WalkGround implements WalkStage {

    private final MinecraftServer server;
    private final UUID player;
    private final String keys;
    private WayBack before;

    /** @param keys the key set asked for; empty lets the client choose */
    WalkGround(MinecraftServer server, EntityPlayerMP player, String keys) {
        this.server = server;
        this.player = player.getUniqueID();
        this.keys = keys;
    }

    private EntityPlayerMP online() {
        return server.getPlayerList().getPlayerByUUID(player);
    }

    @Override
    public void begin() {
        before = new WayBack(online());
    }

    @Override
    public void go(WalkPlace place) {
        EntityPlayerMP owner = online();
        if (!WayBack.put(owner, before.getDimension(), new double[] {place.getX(), place.getY(), place.getZ()},
                new float[] {place.getYaw(), place.getPitch()})) {
            // Asked anyway, they would answer for a place that they do not see.
            throw new IllegalStateException("the player could not be moved to " + place.getName());
        }
        // In the air an owner who cannot fly would fall away from what they are asked about. After the
        // teleport, since a client that stands on the ground turns flying off by itself.
        owner.capabilities.allowFlying = true;
        owner.capabilities.isFlying = true;
        owner.sendPlayerAbilities();
        owner.fallDistance = 0.0F;
    }

    @Override
    public void show(WalkRun run) {
        EntityPlayerMP owner = online();
        if (owner != null) {
            WalkPlace place = run.getPlaces().get(run.getIndex());
            ToolkitChannel.send(new WalkState(run.getLabel(), keys, run.getPhase(), run.getStep(), run.getIndex(),
                    run.getPlaces().size(), place.getName(), place.getText(), run.getAnswer(run.getIndex()).getAnswer(),
                    run.count(WalkAnswer.NOT_ANSWERED)), owner);
        }
    }

    @Override
    public String interrupted() {
        EntityPlayerMP owner = online();
        return owner == null ? WalkRun.LEFT : owner.isDead || owner.getHealth() <= 0.0F ? WalkRun.DIED : null;
    }

    @Override
    public boolean comeBack() {
        return before.go(online());
    }

    @Override
    public Spot spot() {
        EntityPlayerMP owner = online();
        return owner == null ? null
                : new Spot(owner.dimension, owner.posX, owner.posY, owner.posZ, owner.rotationYaw, owner.rotationPitch);
    }

    @Override
    public RecordContext.Snapshot context() {
        EntityPlayerMP owner = online();
        return owner == null ? RecordContext.Snapshot.NONE : RecordContext.snapshot(owner.world);
    }
}
