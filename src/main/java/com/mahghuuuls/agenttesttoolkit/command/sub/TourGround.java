package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.hold.Hold;
import com.mahghuuuls.agenttesttoolkit.hold.HoldTicker;
import com.mahghuuuls.agenttesttoolkit.hold.Holds;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.tour.TourPicture;
import com.mahghuuuls.agenttesttoolkit.tour.TourPlace;
import com.mahghuuuls.agenttesttoolkit.tour.TourRun;
import com.mahghuuuls.agenttesttoolkit.tour.TourStage;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The player of a tour in the game: moved with holds, asked for pictures as {@code devtool screenshot} asks. */
final class TourGround implements TourStage {

    /**
     * How long a picture waits at its place before the land is looked at: the client's hand and field
     * of view still swing for some ticks after a jump.
     */
    static final int SETTLE_TICKS = 10;

    private final MinecraftServer server;
    private final ICommandSender sender;
    private final BundleExecution run;
    private final UUID player;
    private final String name;
    private final String hide;
    private final int landTicks;
    private final boolean refuseInBlock;

    private final WayBack before;

    private Hold hold;
    private ClientReports.Picture picture;

    /** Remembers the player as they are now, which is how they get back. @param run the run it belongs to, or null */
    TourGround(MinecraftServer server, ICommandSender sender, BundleExecution run, EntityPlayerMP player, String hide,
               int landTicks, boolean refuseInBlock) {
        this.server = server;
        this.sender = sender;
        this.run = run;
        this.player = player.getUniqueID();
        this.name = player.getName();
        this.hide = hide;
        this.landTicks = landTicks;
        this.refuseInBlock = refuseInBlock;
        this.before = new WayBack(player);
    }

    private EntityPlayerMP online() {
        return server.getPlayerList().getPlayerByUUID(player);
    }

    @Override
    public String visit(TourPlace place) {
        letPictureGo();
        EntityPlayerMP moved = online();
        hold = Hold.untilReleased(player, name, before.getDimension(), place.getX(), place.getY(), place.getZ(),
                place.getYaw(), place.getPitch());
        Holds.start(hold, HoldTicker.of(moved));
        // In the air a player who cannot fly would fall and be put back again and again, and shake in the
        // picture. Told after the teleport: a client that stands on the ground turns flying off by itself,
        // and it can run a tick between the two messages. Told at every place, because a place can be on
        // the ground.
        moved.capabilities.allowFlying = true;
        moved.capabilities.isFlying = true;
        moved.sendPlayerAbilities();

        PictureAsk ask = new PictureAsk(moved, place.getLabel(), SETTLE_TICKS, hide,
                landAround(place, server.getPlayerList().getViewDistance(), landTicks, refuseInBlock));
        PictureAsk.Refusal refused = ask.refusal(true);
        if (refused != null) {
            return refused.message;
        }
        // Before the request goes out, so no answer can come first.
        picture = ClientReports.watchPicture(player, name, ask.label, ask.requestTick);
        ask.send(sender, run);
        return null;
    }

    /**
     * The land a picture waits for: one chunk less in every direction than the server's view distance.
     * The server sends only finished chunks, and a chunk is finished once its neighbours are loaded,
     * so in new land the outermost chunks never come.
     */
    static PictureOptions landAround(TourPlace place, int viewDistance, int landTicks, boolean refuseInBlock) {
        List<String> words = new ArrayList<String>();
        if (landTicks > 0) {
            int around = (Math.max(viewDistance, 2) - 1) * 16;
            int x = MathHelper.floor(place.getX());
            int z = MathHelper.floor(place.getZ());
            words.add("land=" + (x - around) + "," + (z - around) + "," + (x + around) + "," + (z + around));
            words.add("landTicks=" + landTicks);
        }
        if (refuseInBlock) {
            words.add(PictureOptions.REFUSE_IN_BLOCK + "=true");
        }
        return PictureOptions.parse(words);
    }

    @Override
    public TourPicture picture() {
        if (picture == null) {
            return null;
        }
        if (picture.isSaved() == null) {
            return picture.isPlayerGone() ? TourPicture.failed(TourRun.LEFT) : null;
        }
        return (picture.isSaved().booleanValue()
                ? TourPicture.saved(picture.getFile(), picture.getFrameClientTick())
                : TourPicture.failed(picture.getReason()))
                .withEyes(picture.getEyesInBlock(), picture.getViewCovered());
    }

    @Override
    public String interrupted() {
        return hold == null ? null : hold.getEndReason();
    }

    private void letPictureGo() {
        if (picture != null) {
            ClientReports.dropPicture(picture);
            picture = null;
        }
    }

    @Override
    public boolean comeBack() {
        letPictureGo();
        Holds.release(player, context());
        return before.go(online());
    }

    @Override
    public RecordContext.Snapshot context() {
        EntityPlayerMP there = online();
        return there == null ? RecordContext.Snapshot.NONE : RecordContext.snapshot(there.world);
    }
}
