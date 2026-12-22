package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.net.OpenScreenReport;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;

/**
 * Tells the server which screen is open on this client, once per connection and then each time it
 * changes, so a run's end can say what it left open. Asked at each client tick's end, and before
 * each report of a step: the server then knows the screen a step opened or closed before it learns
 * that the step is done, and a run ending on that step says the right one. A command typed in the chat is sent before the chat
 * closes itself, so the chat is told as closed before it. Client thread only.
 */
final class OpenScreenTeller {

    /** The connection last told; another one is told from the start. */
    private Object toldTo;
    private String told;

    /**
     * Sends the open screen's name when this server reads it and does not know it yet.
     *
     * @param connection    the connection now; null for none
     * @param serverVersion the version its server said hello with; null when it has not
     * @param screen        the open screen's class, or {@code none}
     */
    void tell(Object connection, String serverVersion, String screen) {
        if (isNews(connection, serverVersion, screen)) {
            ToolkitChannel.sendToServer(new OpenScreenReport(screen));
        }
    }

    /** Whether the server is to be told, taken as told when so. */
    boolean isNews(Object connection, String serverVersion, String screen) {
        if (connection == null) {
            // Not kept past the leave.
            toldTo = null;
            return false;
        }
        if (!ToolkitChannel.saidAtLeast(serverVersion, ToolkitChannel.VERSION_1_15_0)
                || connection == toldTo && screen.equals(told)) {
            return false;
        }
        toldTo = connection;
        told = screen;
        return true;
    }
}
