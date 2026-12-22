package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.LineNeeds;
import com.mahghuuuls.agenttesttoolkit.bundle.Replies;
import com.mahghuuuls.agenttesttoolkit.command.SubCommand;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureGroupOptions;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import com.mahghuuuls.agenttesttoolkit.wait.ScreenshotGroupWait;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Asks up to 8 players' clients for a picture in the same tick, and in a bundle waits for them as
 * one result. Every player is checked first, so a group is asked whole or not at all.
 */
public final class ScreenshotsSubCommand implements SubCommand {

    /** Failure key for a group none of whose pictures were asked, naming every player that cannot take one. */
    public static final String KEY_REFUSED = "devtool.screenshots.refused";

    @Override
    public String getName() {
        return "screenshots";
    }

    @Override
    public String getDescription() {
        return "Ask up to 8 players' clients for a screenshot in the same tick, with one result";
    }

    @Override
    public String getUsage() {
        return PictureGroupOptions.USAGE;
    }

    @Override
    public boolean requiresPlayer() {
        return false;
    }

    @Override
    public LineNeeds needs(String[] args) {
        PictureGroupOptions options = PictureGroupOptions.parse(args);
        if (options == null) {
            return WordCheck.wrong(this);
        }
        LineNeeds needs = LineNeeds.right();
        for (PictureGroupOptions.Member member : options.getMembers()) {
            needs.client(member.getPlayer(), version -> PictureAsk.clientRefusal(member.getPlayer(), true, version,
                    options.getHide(), member.getOptions(), true) != null);
        }
        return needs;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        PictureGroupOptions options = PictureGroupOptions.parse(args);
        if (options == null) {
            throw new WrongUsageException("/devtool " + getUsage());
        }
        List<PictureAsk> asks = new ArrayList<PictureAsk>();
        List<String> problems = new ArrayList<String>();
        for (PictureGroupOptions.Member member : options.getMembers()) {
            EntityPlayerMP target = server.getPlayerList().getPlayerByUsername(member.getPlayer());
            if (target == null) {
                problems.add("Not online: " + member.getPlayer());
                continue;
            }
            PictureAsk ask = new PictureAsk(target, PictureGroupOptions.labelFor(options.getLabel(), target.getName()),
                    options.getDelay(), options.getHide(), member.getOptions());
            PictureAsk.Refusal refusal = ask.refusal(true);
            if (refusal != null) {
                problems.add(refusal.message + ": " + refusal.detail);
            }
            asks.add(ask);
        }
        if (!problems.isEmpty()) {
            String named = String.join(", ", problems);
            ToolkitLog.error("No screenshots were asked", named);
            throw new CommandException(KEY_REFUSED, named);
        }
        BundleExecution run = Bundles.scheduler().getCurrentExecution();
        List<ClientReports.Picture> pictures = new ArrayList<ClientReports.Picture>();
        for (PictureAsk ask : asks) {
            ask.send(sender);
            if (run != null) {
                pictures.add(ClientReports.latestPicture(run, ask.label));
            }
        }
        if (run != null) {
            int limit = options.getDelay() + options.getWaitTicks();
            // At the limit the group answers before the run does, so a late picture is the group's result.
            run.await(new ScreenshotGroupWait(options.getLabel(), pictures, limit, run::getContext), limit);
        }
        Replies.send(sender, "[DevToolkit] " + asks.size() + " screenshots '" + options.getLabel() + "' requested"
                + (options.getDelay() > 0 ? " in " + options.getDelay() + " ticks." : "."));
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args) {
        return args.length < 3 ? Collections.<String>emptyList()
                : CommandBase.getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
    }
}
