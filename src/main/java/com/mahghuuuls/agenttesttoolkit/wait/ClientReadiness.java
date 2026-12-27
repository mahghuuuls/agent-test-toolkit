package com.mahghuuuls.agenttesttoolkit.wait;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How ready a player's client is to be sent a step, as {@code await client} last saw it: whether
 * the player is online, whether the client speaks the toolkit's action channel, whether it has
 * said hello, the version it said hello with, whether that hello allows actions, and whether a
 * reconnect the toolkit asked of it is still under way.
 *
 * <p>Pure, and the one owner of these fields' names, order and words, so the wait's record and its
 * timeout message say the same thing. A client without the toolkit never says hello, so its wait
 * can only time out, and the timeout then says why ({@code toolkitClient=false}).
 */
public final class ClientReadiness {

    /** {@code allowActions} before any hello: the client has not said. */
    static final String UNKNOWN = "unknown";
    /** {@code clientVersion} before any hello. */
    static final String NONE = "none";

    private final String player;
    private final boolean online;
    private final boolean toolkitClient;
    private final String helloVersion;
    private final Boolean allowActions;
    private final boolean reconnecting;

    /**
     * @param toolkitClient the client speaks the action channel (has the toolkit at 1.4.0 or later)
     * @param helloVersion  the version the client said hello with; null before any hello
     * @param allowActions  what the hello said about actions; null before any hello
     * @param reconnecting  a reconnect asked of this player is not finished: about to leave, away, or back and
     *                      not yet reported
     */
    ClientReadiness(String player, boolean online, boolean toolkitClient, String helloVersion, Boolean allowActions,
                    boolean reconnecting) {
        this.player = player;
        this.online = online;
        this.toolkitClient = online && toolkitClient;
        this.helloVersion = online ? helloVersion : null;
        this.allowActions = online ? allowActions : null;
        this.reconnecting = reconnecting;
    }

    /**
     * Whether the wait passes: online, and the client said hello with any toolkit version. A
     * hello that does not allow actions passes too; the fields then say {@code allowActions=false}.
     * Not while a reconnect is under way: the client may still be online on the connection it is
     * about to leave, and a step sent there is lost.
     */
    boolean ready() {
        return online && helloVersion != null && !reconnecting;
    }

    /** The fields in their order: player, online, toolkitClient, hello, clientVersion, allowActions, reconnecting. */
    Map<String, String> fields() {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("player", player);
        fields.put("online", String.valueOf(online));
        fields.put("toolkitClient", String.valueOf(toolkitClient));
        fields.put("hello", String.valueOf(helloVersion != null));
        fields.put("clientVersion", helloVersion == null ? NONE : helloVersion);
        fields.put("allowActions", allowActions == null ? UNKNOWN : allowActions.toString());
        fields.put("reconnecting", String.valueOf(reconnecting));
        return Collections.unmodifiableMap(fields);
    }

    /** The same fields as {@code name=value} words, for a timeout's or a cancellation's message. */
    String text() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, String> field : fields().entrySet()) {
            out.append(out.length() == 0 ? "" : " ").append(field.getKey()).append('=').append(field.getValue());
        }
        return out.toString();
    }
}
