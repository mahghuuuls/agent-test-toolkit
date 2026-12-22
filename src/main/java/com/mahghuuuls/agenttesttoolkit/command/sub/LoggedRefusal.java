package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.command.CommandException;

/**
 * Refused words that a run also writes to the log. The reader only throws it, since the check of a
 * bundle reads the same words and must write nothing; the run records it.
 */
final class LoggedRefusal extends CommandException {

    private final String error;
    private final String detail;

    LoggedRefusal(String error, String detail, String text) {
        super("[DevToolkit] " + text);
        this.error = error;
        this.detail = detail;
    }

    /** Writes the {@code ERROR} and gives the failure to throw. */
    LoggedRefusal recorded() {
        ToolkitLog.error(error, detail);
        return this;
    }
}
