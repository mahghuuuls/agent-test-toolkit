package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.command.Senders;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;

/** One picture asked of one player's client: checked, sent, recorded and kept for the run that asked. */
final class PictureAsk {

    final EntityPlayerMP target;
    final String label;
    final int delay;
    final String hide;
    final PictureOptions options;
    final long requestTick;

    PictureAsk(EntityPlayerMP target, String label, int delay, String hide, PictureOptions options) {
        this.target = target;
        this.label = label;
        this.delay = delay;
        this.hide = hide;
        this.options = options;
        this.requestTick = target.world.getTotalWorldTime();
    }

    /** Why a picture cannot be asked: the record's message and detail, and the failure's key and arguments. */
    static final class Refusal {
        final String message;
        final String detail;
        final String key;
        final Object[] arguments;

        private Refusal(String message, String detail, String key, Object... arguments) {
            this.message = message;
            this.detail = detail;
            this.key = key;
            this.arguments = arguments;
        }

        /** Records the refusal and fails the command with it. */
        CommandException recorded() {
            ToolkitLog.error(message, detail);
            return new CommandException(key, arguments);
        }
    }

    /**
     * Why this client cannot take the picture, or the label is already asked of it in this tick; null
     * when it can be asked.
     *
     * @param mustReport whether the asker waits for the client's report of it
     */
    Refusal refusal(boolean mustReport) {
        Refusal client = clientRefusal(target.getName(), ToolkitChannel.canReceive(target),
                ClientCapabilities.helloVersion(target), hide, options, mustReport);
        return client != null ? client : labelRefusal(target, label, requestTick);
    }

    static Refusal clientRefusal(String player, boolean canReceive, String helloVersion, String hide,
                                 PictureOptions options, boolean mustReport) {
        if (!canReceive) {
            return new Refusal("Screenshot target has no toolkit", player, ScreenshotSubCommand.KEY_NO_CLIENT, player);
        }
        Object[] tooOld = ScreenshotSubCommand.tooOld(player, helloVersion, hide, options);
        if (tooOld != null) {
            return new Refusal("This screenshot needs a newer toolkit on the client", String.valueOf(tooOld[0]),
                    ScreenshotSubCommand.KEY_NO_CLIENT, tooOld);
        }
        String key = mustReport ? ScreenshotSubCommand.reportRefusal(helloVersion) : null;
        if (key != null) {
            Object[] arguments = ScreenshotSubCommand.reportRefusalArguments(player, helloVersion, false);
            return new Refusal("The client does not report pictures", String.valueOf(arguments[0]), key, arguments);
        }
        return null;
    }

    static Refusal labelRefusal(EntityPlayerMP target, String label, long requestTick) {
        return !ClientReports.pictureAsked(target.getUniqueID(), label, requestTick) ? null
                : new Refusal("Screenshot label already asked in this tick", target.getName() + " label=" + label
                        + " requestTick=" + requestTick, ScreenshotSubCommand.KEY_LABEL_IN_USE, target.getName(), label,
                        requestTick);
    }

    /** Sends the request, writes its record, and keeps it for a wait of the run that asked, if one did. */
    void send(ICommandSender sender) {
        send(sender, Bundles.scheduler().getCurrentExecution());
    }

    /** As above, for a request made later than its command: {@code run} is the run it belongs to, or null. */
    void send(ICommandSender sender, BundleExecution run) {
        ScreenshotRequest request = new ScreenshotRequest(label, delay, requestTick, hide, options);
        ToolkitChannel.send(request, target);

        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.SCREENSHOT), sender);
        SessionStamp.apply(record);
        record.add("action", "requested");
        record.add("label", label);
        record.add("delayTicks", delay);
        record.add("target", target.getName());
        record.add("requestTick", requestTick);
        // The first picture's, for a burst; the others count up from it.
        record.add("file", "screenshots/" + (options.getBurst() > 0 ? request.fileName(1) : request.fileName()));
        if (!ScreenshotRequest.HIDE_NONE.equals(hide)) {
            record.add("hide", hide);
        }
        if (!options.isEmpty()) {
            record.add("options", options.toText());
        }
        record.add("serverViewDistance", target.server.getPlayerList().getViewDistance());
        ToolkitLog.write(record);
        if (run != null) {
            // Kept for a wait later in this run; a typed request keeps nothing.
            EntityPlayer self = Senders.asPlayer(sender);
            ClientReports.requestedPicture(run, target.getUniqueID(), target.getName(),
                    self == null || !self.getUniqueID().equals(target.getUniqueID()), label, requestTick);
        }
    }
}
