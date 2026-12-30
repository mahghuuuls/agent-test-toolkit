package com.mahghuuuls.agenttesttoolkit.inbox;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mahghuuuls.agenttesttoolkit.files.FileKeeper;
import com.mahghuuuls.agenttesttoolkit.state.InboxOpening;

import java.io.File;
import java.nio.charset.Charset;

/**
 * {@code status.json} in the inbox folder: present exactly while the inbox is open.
 *
 * <p>Lets the agent tell "not up yet" from "closed" from "open" without reading the log: no
 * file means closed or not started; the file names the opener, the world, and when it opened.
 * Deleted when the inbox closes and when the server stops.
 */
public final class InboxStatus {

    public static final String FILE_NAME = "status.json";

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private InboxStatus() {
    }

    public static void write(File directory, InboxOpening opening, String worldFolder) {
        if (directory == null || opening == null) {
            return;
        }
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", 1);
        root.addProperty("open", true);
        root.addProperty("operator", opening.getOperatorName());
        // The server inbox's opening has no player behind it, so no UUID: its operator is "server".
        if (opening.getOperatorUuid() != null) {
            root.addProperty("operatorUuid", opening.getOperatorUuid().toString());
        }
        if (worldFolder != null) {
            root.addProperty("world", worldFolder);
        }
        root.addProperty("openedWorldTick", opening.getOpenedWorldTick());
        root.addProperty("openedAtMillis", opening.getOpenedAtMillis());
        // What a request may run beside the inbox's own words, so nobody has to try.
        com.google.gson.JsonArray allowed = new com.google.gson.JsonArray();
        for (String command : ListedCommands.usable()) {
            allowed.add(command);
        }
        root.add("allowedCommands", allowed);
        if (opening.isSuspended()) {
            // Requests may still be written: they wait and run when the operator is back. Past
            // the deadline the inbox has closed, even if a crash left this file behind.
            root.addProperty("suspended", true);
            root.addProperty("reason", "reconnect");
            root.addProperty("resumeDeadlineMillis", opening.getSuspendedUntilMillis());
        }
        FileKeeper.keepLatest(new File(directory, FILE_NAME),
                new GsonBuilder().setPrettyPrinting().create().toJson(root).getBytes(UTF8),
                "Inbox status could not be written");
    }

    public static void delete(File directory) {
        if (directory != null) {
            // A reader that keeps the file open for longer defeats every try; the stale-status
            // cleanup at server start covers that case.
            FileKeeper.remove(new File(directory, FILE_NAME), "Inbox status could not be deleted");
        }
    }
}
