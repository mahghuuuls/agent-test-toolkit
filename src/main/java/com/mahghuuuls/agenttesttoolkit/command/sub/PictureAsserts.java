package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.inspect.Assertions;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.PictureReport;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;

/**
 * {@code assert picture}: compares what the client measured in a run's picture with what the
 * bundle declares. The measuring is the client's; here are only its numbers.
 */
final class PictureAsserts {

    /** Failure key for a picture without the measurement asked of it, or not reported yet. Tolerable by declaration. */
    static final String KEY_NOT_MEASURED = "devtool.assert.notMeasured";

    static final String USAGE = "picture <label> <color <#RRGGBB> min <n> [max <n>] | same <otherLabel>>";

    private PictureAsserts() {
    }

    /** @param execution the run under way; null outside a bundle, where no picture is kept */
    static Assertions.Result check(BundleExecution execution, String[] args, LogRecord record)
            throws CommandException {
        if (args.length == 4 && "same".equals(args[2])) {
            return same(execution, args[1], args[3], record);
        }
        Integer color = args.length > 3 ? PictureOptions.parseColor(args[3]) : null;
        boolean ranged = (args.length == 6 || (args.length == 8 && "max".equals(args[6])));
        if (color == null || !ranged || !"color".equals(args[2]) || !"min".equals(args[4])) {
            throw new WrongUsageException("/devtool assert " + USAGE);
        }
        int min = CommandBase.parseInt(args[5], 0);
        Integer max = args.length == 8 ? Integer.valueOf(CommandBase.parseInt(args[7], min)) : null;
        PictureReport report = measured(execution, args[1]);
        PictureReport.Color found = report == null ? null : report.getColor(color);
        String text = PictureOptions.colorText(color);
        if (found == null) {
            throw notMeasured(args[1], "color " + text);
        }
        record.add("predicate", "picture.color").add("label", args[1]).add("color", text)
                .add("tolerance", report.getTolerance());
        if (!found.boxGui.isEmpty()) {
            record.add("boxGui", found.boxGui);
        }
        return Assertions.range(min, max, found.count);
    }

    private static Assertions.Result same(BundleExecution execution, String label, String other, LogRecord record)
            throws CommandException {
        String hash = hash(execution, label);
        String otherHash = hash(execution, other);
        record.add("predicate", "picture.same").add("label", label).add("otherLabel", other);
        return Assertions.equalsText(otherHash, hash);
    }

    private static String hash(BundleExecution execution, String label) throws CommandException {
        PictureReport report = measured(execution, label);
        if (report == null || report.getHash().isEmpty()) {
            throw notMeasured(label, "region");
        }
        return report.getHash();
    }

    private static PictureReport measured(BundleExecution execution, String label) {
        ClientReports.Picture picture = execution == null ? null : ClientReports.latestPicture(execution, label);
        return picture == null ? null : picture.getMeasured();
    }

    private static CommandException notMeasured(String label, String what) {
        ToolkitLog.error("No such measurement for this picture", label + " " + what);
        return new CommandException(KEY_NOT_MEASURED, label, what);
    }
}
