package com.mahghuuuls.agenttesttoolkit.inbox;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The words of {@code screenshots}: one label and delay, then 1 to 8 different players, each with
 * its own camera or none, then the options. Read by the command and by the inbox, so both refuse
 * the same lines.
 */
public final class PictureGroupOptions {

    public static final int MAX_PLAYERS = 8;
    public static final int DEFAULT_WAIT_TICKS = 200;
    public static final String USAGE = "screenshots <label> <delayTicks> <player>[@<yaw>,<pitch>,<distance>] ..."
            + " [hide=chat|hud|toasts[,...]] [waitTicks=<1-1200>]";

    /** A picture's label is this one, a hyphen and a name of up to 16, within the 48 a label may have. */
    private static final Pattern LABEL = Pattern.compile("[A-Za-z0-9_-]{1,31}");
    private static final Pattern DELAY = Pattern.compile("[0-9]|[1-9][0-9]|[1-5][0-9][0-9]|600");
    private static final Pattern WAIT = Pattern.compile("[1-9][0-9]{0,2}|1[01][0-9]{2}|1200");
    private static final Pattern PLAYER = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final String HIDE = "hide=";
    private static final String WAIT_TICKS = "waitTicks=";

    /** One player to picture, and from where. */
    public static final class Member {
        private final String player;
        private final PictureOptions options;

        private Member(String player, PictureOptions options) {
            this.player = player;
            this.options = options;
        }

        public String getPlayer() {
            return player;
        }

        /** The camera, or no options at all. */
        public PictureOptions getOptions() {
            return options;
        }
    }

    private final List<Member> members = new ArrayList<Member>();
    private String label;
    private int delay;
    private String hide = "";
    private int waitTicks = DEFAULT_WAIT_TICKS;

    private PictureGroupOptions() {
    }

    /** Reads the words after {@code screenshots}; null when they do not form one request. */
    public static PictureGroupOptions parse(String[] words) {
        if (words == null || words.length < 3 || !LABEL.matcher(words[0]).matches()
                || !DELAY.matcher(words[1]).matches()) {
            return null;
        }
        PictureGroupOptions read = new PictureGroupOptions();
        read.label = words[0];
        read.delay = Integer.parseInt(words[1]);
        int next = 2;
        Set<String> names = new HashSet<String>();
        while (next < words.length && words[next].indexOf('=') < 0) {
            Member member = member(words[next++]);
            if (member == null || !names.add(member.player.toLowerCase(Locale.ROOT))) {
                return null;
            }
            read.members.add(member);
        }
        Set<String> given = new HashSet<String>();
        for (; next < words.length; next++) {
            String word = words[next];
            if (!given.add(word.substring(0, word.indexOf('=') + 1)) || !read.option(word)) {
                return null;
            }
        }
        return read.members.isEmpty() || read.members.size() > MAX_PLAYERS ? null : read;
    }

    private static Member member(String word) {
        int at = word.indexOf('@');
        String player = at < 0 ? word : word.substring(0, at);
        List<String> camera = at < 0 ? Collections.<String>emptyList()
                : Collections.singletonList(PictureOptions.CAMERA + "=" + word.substring(at + 1));
        PictureOptions options = PictureOptions.parse(camera);
        return options == null || !PLAYER.matcher(player).matches() ? null : new Member(player, options);
    }

    private boolean option(String word) {
        if (word.startsWith(HIDE)) {
            hide = HideSet.canonical(word.substring(HIDE.length()));
            return hide != null && !hide.isEmpty();
        }
        String ticks = word.startsWith(WAIT_TICKS) ? word.substring(WAIT_TICKS.length()) : "";
        if (!WAIT.matcher(ticks).matches()) {
            return false;
        }
        waitTicks = Integer.parseInt(ticks);
        return true;
    }

    public List<Member> getMembers() {
        return Collections.unmodifiableList(members);
    }

    public String getLabel() {
        return label;
    }

    public int getDelay() {
        return delay;
    }

    /** What the pictures leave out; empty for nothing. */
    public String getHide() {
        return hide;
    }

    /** How long after the delay a picture may still come. */
    public int getWaitTicks() {
        return waitTicks;
    }

    /** The label of one player's picture, which every step that takes a label works on. */
    public static String labelFor(String label, String player) {
        return label + "-" + player;
    }
}
