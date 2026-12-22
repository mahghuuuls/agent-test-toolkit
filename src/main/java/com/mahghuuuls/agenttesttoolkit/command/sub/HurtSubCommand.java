package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.inspect.EntityTarget;
import com.mahghuuuls.agenttesttoolkit.inspect.Inspectors;
import com.mahghuuuls.agenttesttoolkit.logging.EntityNames;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.observe.damage.DamageSources;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DamageSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * {@code devtool hurt <target> <amount> [source=<name>] [resetCooldown]}: one hit on exactly one
 * living entity through the game's own damage call, with a vanilla static damage source
 * ({@link DamageSources}), so armor, potions, the hurt cooldown, Forge's damage events and every
 * mod's listeners treat it as any other hit of that source.
 *
 * <p>The step writes {@code HURT} at once, whatever logging is on, with {@code accepted}: what the
 * damage call answered. True means the game took the hit, not that health dropped (a listener or
 * the mitigation can still bring it to nothing); false is the game's answer, not a failure of the
 * command. How much got through is the damage observer's {@code ENTITY_DAMAGE}, written at the end
 * of the tick as for any hit, so it comes after {@code HURT}.
 *
 * <p>Needs no test session, as the other steps that only act on entities: only moving or mounting a
 * player does. Like every subcommand it needs the toolkit command's permission level.
 */
public final class HurtSubCommand implements SubCommand {

    static final String SOURCE = "source=";
    static final String RESET_COOLDOWN = "resetCooldown";

    @Override
    public String getName() {
        return "hurt";
    }

    @Override
    public String getDescription() {
        return "Hurt one living entity with a named vanilla damage source";
    }

    @Override
    public String getUsage() {
        return "hurt <selector|uuid|entityId|player> <amount> [source=<name>] [resetCooldown]";
    }

    @Override
    public boolean requiresPlayer() {
        // The target is named, so the console and its bundles may hurt something.
        return false;
    }

    /** What a hurt's words ask for. */
    static final class Request {
        final String target;
        final float amount;
        final DamageSource source;
        final boolean resetCooldown;

        Request(String target, float amount, DamageSource source, boolean resetCooldown) {
            this.target = target;
            this.amount = amount;
            this.source = source;
            this.resetCooldown = resetCooldown;
        }
    }

    /**
     * Reads the words after {@code hurt}: the target, the amount, then {@code source=<name>} and
     * {@code resetCooldown} in either order, each at most once. An unknown source or a bad amount is
     * a {@link LoggedRefusal}; any other word is the usage.
     */
    Request parse(String[] args) throws CommandException {
        if (args.length < 2 || args.length > 4) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        float amount = parseAmount(args[1]);
        DamageSource source = null;
        boolean reset = false;
        for (int i = 2; i < args.length; i++) {
            String word = args[i];
            String lower = word.toLowerCase(Locale.ROOT);
            if (source == null && lower.startsWith(SOURCE)) {
                source = requireSource(word.substring(SOURCE.length()));
            } else if (!reset && RESET_COOLDOWN.toLowerCase(Locale.ROOT).equals(lower)) {
                reset = true;
            } else {
                throw new WrongUsageException("/devtool " + getUsage());
            }
        }
        return new Request(args[0], amount, source == null ? DamageSources.byName(DamageSources.DEFAULT) : source,
                reset);
    }

    /**
     * The amount as the damage call takes it. Refused when it is not a number, not finite, or zero
     * or less: the game would make health NaN, or take a hit of nothing. Checked after the cast to
     * a float, so a number too large for one is refused rather than becoming infinite.
     */
    static float parseAmount(String text) throws CommandException {
        double value;
        try {
            value = Double.parseDouble(text);
        } catch (NumberFormatException notNumber) {
            throw new LoggedRefusal("Hurt amount is not a number", text, "The amount " + text + " is not a number.");
        }
        float amount = (float) value;
        if (Float.isNaN(amount) || Float.isInfinite(amount)) {
            throw new LoggedRefusal("Hurt amount is not finite", text, "The amount " + text + " is not a finite number.");
        }
        if (amount <= 0.0F) {
            throw new LoggedRefusal("Hurt amount is not above zero", text, "The amount " + text + " must be above zero.");
        }
        return amount;
    }

    /** The game's own source of this name; refused, listing every valid name, when there is none. */
    static DamageSource requireSource(String name) throws CommandException {
        DamageSource source = DamageSources.byName(name);
        if (source == null) {
            throw new LoggedRefusal("Unknown damage source", name,
                    "Unknown damage source: " + name + ". Valid sources: " + DamageSources.namesText() + ".");
        }
        return source;
    }

    @Override
    public LineNeeds needs(String[] args) {
        return WordCheck.of(args, () -> parse(args));
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        Request request;
        try {
            request = parse(args);
        } catch (LoggedRefusal refused) {
            throw refused.recorded();
        }
        Entity entity = resolve(server, sender, request.target);
        if (!(entity instanceof EntityLivingBase)) {
            // An item or an item frame takes the damage call without the events a living entity
            // fires, so the hit could not be read back; refused instead.
            String what = EntityNames.typeOf(entity);
            ToolkitLog.error("Hurt target is not a living entity", what + " " + entity.getUniqueID());
            throw new CommandException("[DevToolkit] " + what + " is not a living entity, so it cannot be hurt.");
        }
        EntityLivingBase living = (EntityLivingBase) entity;
        // Read before the hit, since it is the likeliest reason a hit on a player just joined is
        // refused: while it lasts the game refuses every source but outOfWorld, and on a dedicated
        // server with PvP on it lets fall through as well.
        Integer protection = living instanceof EntityPlayerMP
                ? Inspectors.spawnProtectionTicks((EntityPlayerMP) living) : null;
        float healthBefore = living.getHealth();
        boolean accepted = hit(living, request.source, request.amount, request.resetCooldown);
        float healthAfter = living.getHealth();

        ToolkitLog.write(record(RecordContext.snapshot(living.world), EntityNames.typeOf(living),
                living.getUniqueID().toString(), request.source.getDamageType(), request.amount,
                request.resetCooldown, accepted, healthBefore, healthAfter, protection));
        Replies.send(sender, "[DevToolkit] Hurt " + EntityNames.typeOf(living) + " by "
                + LogRecord.formatDecimal(request.amount) + " (" + request.source.getDamageType() + "): "
                + (accepted ? "accepted" : "refused by the game") + ", health "
                + LogRecord.formatDecimal(healthBefore) + " to " + LogRecord.formatDecimal(healthAfter) + ".");
    }

    /**
     * The game's damage call, with the hurt cooldown cleared first when asked. Inside the cooldown
     * the game applies only what exceeds the last hit, or nothing; with the cooldown at zero it
     * tries the full amount and starts a new cooldown.
     *
     * @return what the damage call answered
     */
    static boolean hit(EntityLivingBase living, DamageSource source, float amount, boolean resetCooldown) {
        if (resetCooldown) {
            living.hurtResistantTime = 0;
        }
        return living.attackEntityFrom(source, amount);
    }

    /**
     * The {@code HURT} record from values read around the hit, so the record does not depend on
     * the entity still being in the world when it is written.
     *
     * @param spawnProtectionTicks the protection's ticks left read before the hit, for a player;
     *                             null for any other target or when it cannot be read, and then
     *                             the field is left out
     */
    static LogRecord record(RecordContext.Snapshot context, String targetType, String targetUuid, String source,
            float amount, boolean resetCooldown, boolean accepted, float healthBefore, float healthAfter,
            Integer spawnProtectionTicks) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.HURT), context);
        SessionStamp.apply(record);
        EntityNames.add(record, "target", targetType, targetUuid);
        record.add("source", source);
        record.addDecimal("amount", amount);
        record.add("resetCooldown", resetCooldown);
        record.add("accepted", accepted);
        record.addDecimal("healthBefore", healthBefore);
        record.addDecimal("healthAfter", healthAfter);
        if (spawnProtectionTicks != null) {
            record.add("spawnProtectionTicks", spawnProtectionTicks);
        }
        return record;
    }

    /**
     * Exactly one entity, as the other entity commands find it. A count other than one is recorded
     * with the count before it fails; a selector that matched nothing and a direct handle that found
     * nothing loaded are recorded by the resolver itself.
     */
    private static Entity resolve(MinecraftServer server, ICommandSender sender, String target)
            throws CommandException {
        try {
            return EntityTarget.requireExactlyOne(server, sender, target);
        } catch (EntityTarget.CardinalityException e) {
            if (!EntityTarget.alreadyRecorded(e, target)) {
                ToolkitLog.error(e.getMessage(), "selector=" + target);
            }
            throw e;
        }
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args) {
        if (args.length == 1) {
            return CommandBase.getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
        }
        if (args.length >= 3 && args.length <= 4) {
            List<String> options = new ArrayList<String>();
            for (String name : DamageSources.names()) {
                options.add(SOURCE + name);
            }
            options.add(RESET_COOLDOWN);
            return CommandBase.getListOfStringsMatchingLastWord(args, options);
        }
        return Collections.emptyList();
    }
}
