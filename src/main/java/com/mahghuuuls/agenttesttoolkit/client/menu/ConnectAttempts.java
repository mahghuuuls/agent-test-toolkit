package com.mahghuuuls.agenttesttoolkit.client.menu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The attempts of one {@code connect}: whether one that ended on the Disconnected screen may be
 * made again, and what the answer says about them.
 *
 * <p>Only a login that got no answer within the game's own time is made again. A refused
 * connection, a kick, a server's own message or a mod mismatch would end the same way again, so
 * they fail at once. Both the retry and {@code cause=noAnswer} are decided by the same test, so they
 * cannot disagree, and it holds in every language of the game: the message is known by its
 * translation key. The screen keeps its title only as shown text, so the channel compares that with
 * the game's own text for {@link #TITLE_KEY} in the language in use.
 *
 * <p>Pure, so the rule is tested without a game; the channel reads the screen and asks here.
 */
final class ConnectAttempts {

    /** The most times {@code retries=} may ask for. */
    static final int MAX_RETRIES = 5;
    /** The pause before the next attempt. */
    static final long PAUSE_MS = 2000L;
    /** The login got no answer within the game's own time. */
    static final String CAUSE_NO_ANSWER = "noAnswer";
    /** The title of the Disconnected screen of a connection that failed before the server took the player. */
    static final String TITLE_KEY = "connect.failed";
    /** The message of a connection on which nothing arrived for the game's read timeout. */
    static final String TIMEOUT_KEY = "disconnect.timeout";

    private final int retries;
    private final List<Long> times = new ArrayList<Long>();
    private String lastReason;
    private int begun = 1;

    /** @param retries how many times more the connection may be tried, 0 for a single attempt */
    ConnectAttempts(int retries) {
        this.retries = retries;
    }

    /**
     * Whether the Disconnected screen says that the login got no answer.
     *
     * @param beforeJoin whether the screen's title is the one of a connection that failed before the
     *                   server took the player, so a connection lost later is something else
     * @param messageKey the message's translation key; null for a text without one
     */
    static boolean isNoAnswer(boolean beforeJoin, String messageKey) {
        return beforeJoin && TIMEOUT_KEY.equals(messageKey);
    }

    /**
     * The attempt under way ended.
     *
     * @param noAnswer whether it ended because the login got no answer
     * @param tookMs   how long it took
     * @return true when the connection is to be tried again, after {@link #PAUSE_MS}
     */
    boolean ended(boolean noAnswer, long tookMs) {
        times.add(Long.valueOf(tookMs));
        if (!noAnswer || begun > retries) {
            return false;
        }
        lastReason = CAUSE_NO_ANSWER;
        return true;
    }

    /** The next attempt begins. */
    void next() {
        begun++;
    }

    /**
     * {@code attempts}; with more than one also {@code attemptsMs}, how long each took, and
     * {@code lastReason}, why the last one that was made again had ended.
     *
     * @param sinceBegunMs how long ago the last attempt began: its time when it did not end on the
     *                     Disconnected screen but with a join or the step's own deadline
     */
    Map<String, String> fields(long sinceBegunMs) {
        if (times.size() < begun) {
            times.add(Long.valueOf(sinceBegunMs));
        }
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("attempts", String.valueOf(begun));
        if (begun > 1) {
            StringBuilder ms = new StringBuilder();
            for (Long time : times) {
                ms.append(ms.length() == 0 ? "" : ",").append(time);
            }
            fields.put("attemptsMs", ms.toString());
            fields.put("lastReason", lastReason);
        }
        return fields;
    }
}
