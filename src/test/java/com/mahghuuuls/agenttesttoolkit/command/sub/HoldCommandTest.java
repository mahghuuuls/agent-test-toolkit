package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.TestPlayers;
import com.mahghuuuls.agenttesttoolkit.hold.Hold;
import com.mahghuuuls.agenttesttoolkit.hold.Holds;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.hold.HoldTicker;
import com.mahghuuuls.agenttesttoolkit.net.TeleportPending;
import com.mahghuuuls.agenttesttoolkit.wait.DeferredSends;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.NumberInvalidException;
import net.minecraft.command.PlayerNotFoundException;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code devtool hold}'s words (the ticks' bounds, {@code ~}, the optional view, {@code wait=done}),
 * and a turn asked of a held player, own or forwarded, refused at once with
 * {@code devtool.hold.active} while other steps and turns of a player not held still go out, also a
 * turn that waited behind a teleport when the hold started; a held player's mount refused with the
 * same key; and a dead or riding player refused a hold. The client command runs for real; only the
 * game behind it is replaced.
 */
class HoldCommandTest {

    private static final UUID ALEX_ID = UUID.fromString("00000000-0000-0000-0000-00000000a1e1");
    /** x, y, z, yaw, pitch of the player the words are read against. */
    private static final double[] BASE = {100.25D, 64.0D, -20.75D, 45.0D, 10.0D};

    private EntityPlayerMP alex;
    private final List<IMessage> sent = new ArrayList<IMessage>();
    private final List<String> late = new ArrayList<String>();
    private TeleportPending.State teleport = TeleportPending.State.NONE;
    private ClientSubCommand client;

    /** Alex online with a 1.12.0 client that allows actions, and no teleport pending. */
    private final ClientStepAccess game = new ClientStepAccess() {
        @Override
        public EntityPlayerMP findPlayer(MinecraftServer server, ICommandSender sender, String name)
                throws CommandException {
            if ("Alex".equals(name)) {
                return alex;
            }
            throw new PlayerNotFoundException("commands.generic.player.notFound", name);
        }

        @Override
        public ClientRequestGate.Facts facts(EntityPlayerMP player, String step) {
            return new ClientRequestGate.Facts(false, false, true, Boolean.TRUE, "1.12.0");
        }

        @Override
        public List<Entity> loadedTargets(MinecraftServer server, EntityPlayerMP player, String name) {
            return Collections.emptyList();
        }

        @Override
        public boolean isBlockLoaded(EntityPlayerMP player, BlockPos pos) {
            return true;
        }

        @Override
        public TeleportPending.State teleport(EntityPlayerMP player) {
            return teleport;
        }

        @Override
        public EntityPlayerMP online(MinecraftServer server, UUID player) {
            return ALEX_ID.equals(player) ? alex : null;
        }

        @Override
        public void sayLate(MinecraftServer server, UUID requester, boolean request, String name, String reason) {
            late.add(name + " " + reason);
        }

        @Override
        public boolean isLocal(EntityPlayerMP player) {
            return false;
        }

        @Override
        public boolean send(EntityPlayerMP player, IMessage message) {
            sent.add(message);
            return true;
        }
    };

    /** The console, which sends a step to Alex's client by name. */
    private static final ICommandSender CONSOLE = new ICommandSender() {
        @Override
        public String getName() {
            return "Server";
        }

        @Override
        public boolean canUseCommand(int permLevel, String commandName) {
            return true;
        }

        @Override
        public net.minecraft.world.World getEntityWorld() {
            return null;
        }

        @Override
        public MinecraftServer getServer() {
            return null;
        }

        @Override
        public void sendMessage(net.minecraft.util.text.ITextComponent component) {
        }
    };

    /** A held player as the holds read them; it stays where it is put. */
    private static final Holds.HeldPlayer STILL = new Holds.HeldPlayer() {
        @Override
        public boolean isDead() {
            return false;
        }

        @Override
        public int dimension() {
            return 0;
        }

        @Override
        public boolean isRiding() {
            return false;
        }

        @Override
        public double[] place() {
            return new double[] {0, 64, 0, 0, 0};
        }

        @Override
        public void teleport(Hold hold) {
        }

        @Override
        public int teleportCount() {
            return 0;
        }

        @Override
        public double fallen() {
            return 0.0D;
        }

        @Override
        public void clearFall() {
        }

        @Override
        public RecordContext.Snapshot context() {
            return RecordContext.Snapshot.NONE;
        }
    };

    @BeforeEach
    void setUp() {
        alex = TestPlayers.player("Alex", ALEX_ID);
        client = new ClientSubCommand(game);
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        Holds.endAll(Holds.REASON_SERVER_STOPPING, null);
        DeferredSends.loggedOut(ALEX_ID);
        ToolkitLog.stopCaptureForTesting();
    }

    private static String[] words(String line) {
        return line.split(" ");
    }

    @Test
    @DisplayName("ticks run from 1 to 1200: 1201 and 0 are refused with the game's number errors, a missing ticks= is a usage error")
    void ticksBounds() throws CommandException {
        assertEquals(1200, HoldSubCommand.parse(words("0 64 0 ticks=1200"), BASE).ticks);
        assertEquals(1, HoldSubCommand.parse(words("0 64 0 ticks=1"), BASE).ticks);
        NumberInvalidException tooBig = assertThrows(NumberInvalidException.class,
                () -> HoldSubCommand.parse(words("0 64 0 ticks=1201"), BASE));
        assertEquals("commands.generic.num.tooBig", tooBig.getMessage());
        assertThrows(NumberInvalidException.class, () -> HoldSubCommand.parse(words("0 64 0 ticks=0"), BASE));
        assertThrows(WrongUsageException.class, () -> HoldSubCommand.parse(words("0 64 0"), BASE));
        assertThrows(WrongUsageException.class, () -> HoldSubCommand.parse(words("0 64 ticks=20"), BASE));
        assertThrows(WrongUsageException.class, () -> HoldSubCommand.parse(words("0 64 0 90 ticks=20"), BASE),
                "a yaw without a pitch");
        assertThrows(WrongUsageException.class, () -> HoldSubCommand.parse(words("0 64 0 ticks=20 wait=started"), BASE));
        assertThrows(WrongUsageException.class, () -> HoldSubCommand.parse(words("0 64 ticks=20 0"), BASE),
                "the position before the options");
    }

    @Test
    @DisplayName("a whole x and z are the block's centre, ~ is the player's own, and without a view the player's is kept")
    void positionAndView() throws CommandException {
        HoldSubCommand.Request request = HoldSubCommand.parse(words("10 70 -5 ticks=40"), BASE);
        assertEquals(10.5D, request.x, 1e-9);
        assertEquals(70.0D, request.y, 1e-9);
        assertEquals(-4.5D, request.z, 1e-9);
        assertEquals(45.0F, request.yaw, 1e-6);
        assertEquals(10.0F, request.pitch, 1e-6);
        assertFalse(request.waitDone);

        request = HoldSubCommand.parse(words("~ ~1 ~ 90 -30 ticks=40 wait=done"), BASE);
        assertEquals(100.25D, request.x, 1e-9);
        assertEquals(65.0D, request.y, 1e-9);
        assertEquals(-20.75D, request.z, 1e-9);
        assertEquals(90.0F, request.yaw, 1e-6);
        assertEquals(-30.0F, request.pitch, 1e-6);
        assertTrue(request.waitDone);

        assertThrows(NumberInvalidException.class, () -> HoldSubCommand.parse(words("0 64 0 0 91 ticks=20"), BASE),
                "a pitch beyond straight down");
    }

    @Test
    @DisplayName("a look or face of a held player is refused at once with devtool.hold.active, own or forwarded; nothing is sent")
    void turnOfHeldPlayerRefused() throws CommandException {
        Holds.start(new Hold(ALEX_ID, "Alex", 0, 0.5D, 64.0D, 0.5D, 0.0F, 0.0F, 100), STILL);

        CommandException forwarded = assertThrows(CommandException.class,
                () -> client.execute(null, CONSOLE, words("for Alex look 90 0")));
        assertEquals(Holds.KEY_ACTIVE, forwarded.getMessage());
        CommandException own = assertThrows(CommandException.class,
                () -> client.execute(null, alex, words("face block 0 64 5")));
        assertEquals(Holds.KEY_ACTIVE, own.getMessage());
        assertTrue(sent.isEmpty(), "no turn reached the client: " + sent);

        // Another step of the held player still goes out; it does not fight the hold's view.
        client.execute(null, CONSOLE, words("for Alex select 2"));
        assertEquals(1, sent.size());

        // Released, the same turn is sent.
        Holds.release(ALEX_ID, RecordContext.Snapshot.NONE);
        client.execute(null, CONSOLE, words("for Alex look 90 0"));
        assertEquals(2, sent.size());
    }

    /** Tick ends of the held steps with Alex online and no teleport pending, until none is held. */
    private static void settleHeldSteps() {
        DeferredSends.Probe probe = new DeferredSends.Probe() {
            @Override
            public boolean online(UUID player) {
                return true;
            }

            @Override
            public TeleportPending.State teleport(UUID player) {
                return TeleportPending.State.NONE;
            }
        };
        for (int i = 0; i < 5; i++) {
            DeferredSends.tick(probe);
        }
    }

    @Test
    @DisplayName("a turn that waited behind a teleport is refused devtool.hold.active when a hold started meanwhile")
    void waitingTurnRefusedWhenHoldStarts() throws CommandException {
        teleport = TeleportPending.State.PENDING;
        client.execute(null, CONSOLE, words("for Alex look 90 0"));
        assertTrue(sent.isEmpty(), "held behind the teleport");

        Holds.start(new Hold(ALEX_ID, "Alex", 0, 0.5D, 64.0D, 0.5D, 0.0F, 0.0F, 100), STILL);
        teleport = TeleportPending.State.NONE;
        settleHeldSteps();

        assertTrue(sent.isEmpty(), "the turn never reached the client: " + sent);
        assertEquals(1, late.size(), late.toString());
        assertTrue(late.get(0).endsWith(Holds.KEY_ACTIVE), late.toString());
    }

    @Test
    @DisplayName("a ride mount of a held player is refused devtool.hold.active; once released it may go on")
    void mountOfHeldPlayerRefused() throws CommandException {
        RideSubCommand.refuseIfHeld(alex);
        Holds.start(new Hold(ALEX_ID, "Alex", 0, 0.5D, 64.0D, 0.5D, 0.0F, 0.0F, 100), STILL);
        CommandException refused = assertThrows(CommandException.class, () -> RideSubCommand.refuseIfHeld(alex));
        assertEquals(Holds.KEY_ACTIVE, refused.getMessage());
        Holds.release(ALEX_ID, RecordContext.Snapshot.NONE);
        RideSubCommand.refuseIfHeld(alex);
    }

    /** A player as the hold's refusal reads them. */
    private static Holds.HeldPlayer player(final boolean dead, final boolean riding) {
        return new Holds.HeldPlayer() {
            @Override
            public boolean isDead() {
                return dead;
            }

            @Override
            public int dimension() {
                return 0;
            }

            @Override
            public boolean isRiding() {
                return riding;
            }

            @Override
            public double[] place() {
                return new double[] {0, 64, 0, 0, 0};
            }

            @Override
            public void teleport(Hold hold) {
            }

            @Override
            public int teleportCount() {
                return 0;
            }

            @Override
            public double fallen() {
                return 0.0D;
            }

            @Override
            public void clearFall() {
            }

            @Override
            public RecordContext.Snapshot context() {
                return RecordContext.Snapshot.NONE;
            }
        };
    }

    @Test
    @DisplayName("a dead player is refused devtool.hold.dead, before riding; a riding one devtool.hold.riding")
    void deadOrRidingRefused() {
        assertNull(HoldSubCommand.refusal(player(false, false)));
        assertEquals(HoldSubCommand.KEY_DEAD, HoldSubCommand.refusal(player(true, false)));
        assertEquals(HoldSubCommand.KEY_DEAD, HoldSubCommand.refusal(player(true, true)));
        assertEquals(HoldSubCommand.KEY_RIDING, HoldSubCommand.refusal(player(false, true)));
        assertEquals("devtool.hold.dead", HoldSubCommand.KEY_DEAD);

        // The game's player as the command reads it; a test player has no health to read, so only
        // the dead flag, which is read first, is set here.
        alex.isDead = true;
        assertEquals(HoldSubCommand.KEY_DEAD, HoldSubCommand.refusal(HoldTicker.of(alex)));
    }
}
