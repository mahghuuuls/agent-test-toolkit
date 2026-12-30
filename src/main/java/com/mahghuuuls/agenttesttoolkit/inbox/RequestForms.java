package com.mahghuuuls.agenttesttoolkit.inbox;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The accepted form of every request line, for the {@code detail} of a {@code badArguments}
 * refusal that knows nothing more exact: a writer who got the words wrong learns the right ones
 * from the answer, without a second document.
 *
 * <p>Pure, and shared by the inboxes and the client request channel, whose words differ.
 */
public final class RequestForms {

    /** What such a detail starts with. */
    public static final String USE = "use: ";

    private static final String HIDE = "[hide=chat|hud|toasts[,...]]";
    /** What the steps that act share, so a wrong value of one of these is not read as "no such option". */
    private static final String WAITS = "; also [wait=started|done] [waitTicks=<1-1200>], and for most steps "
            + "[delay=<0-1200>] [screenshot=<label>]";
    private static final Map<String, String> INBOX = inbox();
    private static final Map<String, String> CLIENT = client();
    private static final Map<String, String> CHANNEL = channel();

    private RequestForms() {
    }

    private static Map<String, String> inbox() {
        Map<String, String> forms = new LinkedHashMap<String, String>();
        forms.put("run", "run <bundle> [quiet=true|false]");
        forms.put("check", "check <bundle>");
        forms.put("reload", "reload");
        forms.put("save", "save");
        forms.put("mark", "mark <label>");
        forms.put("inspect", "inspect <player [selector]|entity <selector>|block <x> <y> <z>|chunk [<x> <z>]"
                + "|container <x> <y> <z>|inventory [selector]|attributes [selector|uuid] [attributeName]>");
        forms.put("entities", "entities nearby <radius>");
        forms.put("nbt", "nbt <entity <selector|uuid|entityId>|block <x> <y> <z>|held> [path=<path>]");
        forms.put("find", "find block <block> [<property=value,...>] <x1> <y1> <z1> <x2> <y2> <z2> [limit <n>]");
        forms.put("blocks", "blocks snapshot <name> <x1> <y1> <z1> <x2> <y2> <z2> [dimension=<id>]"
                + ", or blocks compare <name> [from=<block>] [to=<block>] [limit=<0-1024>] [expect=<n>]"
                + ", or blocks count <x1> <y1> <z1> <x2> <y2> <z2> [dimension=<id>] [states=true] [block=<block>]"
                + " [blockLight=<min>-<max>] [skyLight=<min>-<max>] [positions=<0-64>]"
                + ", or blocks forget <name>");
        forms.put("phase", "phase <start|stop> <name>");
        forms.put("item", "item snapshot <name> [player], or item compare <name> [player] [expect=same|changed]");
        forms.put("screenshot", "screenshot <label> [delayTicks 0-600] " + HIDE
                + " [refuseInBlock=true] [wait=done [waitTicks=<1-1200>]]");
        forms.put("screenshots", PictureGroupOptions.USAGE);
        forms.put("tour", "tour <label> <place> ... [player=<name>] " + HIDE + " [landTicks=<0-1200>] [refuseInBlock=true], with 1 to 64 "
                + "places as [<name>@]<x>,<y>,<z>,<yaw>,<pitch>, or tour stop [player=<name>]");
        forms.put("walk", "walk add <label> <name>@<x>,<y>,<z>,<yaw>,<pitch> <text>, or walk start <label> "
                + "[player=<name>] [keys=arrows|numpad] [limitTicks=<1200-144000>] [wait=done], or walk stop [player=<name>]");
        forms.put("client", "client [for <player>] <step> [...], with a step of reconnect, respawn, close, quit, await, "
                + "select, use, attack, hold, drop, inventory, tooltip, key, keys, look, face, view, focus, camera, "
                + "hud, record, pose, body, distance, screen, click, scroll, hover, pointer, type, config");
        return Collections.unmodifiableMap(forms);
    }

    private static Map<String, String> client() {
        Map<String, String> forms = new LinkedHashMap<String, String>();
        forms.put("reconnect", "reconnect [awaySeconds 0-60] [logout]");
        forms.put("respawn", "respawn [wait=started|done] [waitTicks=<1-1200>]");
        forms.put("close", "close [wait=started|done] [waitTicks=<1-1200>]");
        forms.put("quit", "quit");
        forms.put("await", "await <use|attack|binding> [waitTicks 1-1200], or await screen [class] [timeoutTicks]");
        forms.put("select", "select <0-8>");
        forms.put("use", "use [route=binding|event|queue] [keepHold=true]");
        forms.put("attack", "attack [route=binding|event|queue] [keepHold=true]");
        forms.put("hold", "hold use|attack <ticks 1-1200> [keepHold=true]");
        forms.put("drop", "drop [all]");
        forms.put("inventory", "inventory");
        forms.put("tooltip", "tooltip <0-40> [advanced] [shift] [ctrl] [alt] [showTicks=<n>], or tooltip container <slot>|item=<id>[:<damage>] [in=container|player] [nth=<n>]");
        forms.put("key", "key <binding> press|hold <ticks>|release [raw=true] [keepHold=true]");
        forms.put("keys", "keys [prefix]");
        forms.put("look", "look <yaw> <pitch> [over=<0-200>]");
        forms.put("face", "face <selector|uuid>, or face block <x> <y> <z> [face]");
        forms.put("view", "view first|back|front");
        forms.put("focus", "focus lost|gained [force=true]");
        forms.put("camera", "camera");
        forms.put("hud", "hud on|off");
        forms.put("record", "record input|sounds|particles|camera|frames on|off [seconds=<1-600>] [players=<1-200> [playersTicks=<1-1200>]], or record off");
        forms.put("pose", "pose [player]");
        forms.put("body", "body <yaw> [of=<player>]");
        forms.put("distance", "distance <2-32>, or distance reset");
        forms.put("screen", "screen");
        forms.put("click", "click slot <n>|item=<id>[:<damage>] [in=container|player] [nth=<n>] [left|right|shift|key=<1-9>], or click button <id>|label=<text>, "
                + "or click at <x> <y> [left|right]; each with [route=queue|direct] [expect=<screen class>]");
        forms.put("scroll", "scroll <amount>");
        forms.put("hover", "hover <x> <y> [shift] [ctrl] [alt] [ticks=<1-200>] [item=<item id>|none] [probe=true] "
                + "[park=true]");
        forms.put("pointer", "pointer park|release");
        forms.put("type", "type <text>, or type key=<name> [times=<1-100>]");
        forms.put("config", "config <modid>");
        return Collections.unmodifiableMap(forms);
    }

    private static Map<String, String> channel() {
        Map<String, String> forms = new LinkedHashMap<String, String>();
        forms.put("create", "create <name of letters, digits, _ or -, at most 32> [option=value ...]");
        forms.put("open", "open <folder> [onQuestion=report|confirm|cancel]");
        forms.put("connect", "connect <host[:port]> [retries=<1-5>]");
        forms.put("quit", "quit");
        forms.put("leave", "leave");
        forms.put("close", "close <screen class>");
        forms.put("screenshot", "screenshot <label> " + HIDE);
        forms.put("mods", "mods <modId> [screenshot=<label>] " + HIDE);
        // The words of the same steps in a world, which is what these follow.
        for (String step : new String[] {"screen", "hover", "pointer", "click", "type", "config"}) {
            forms.put(step, CLIENT.get(step));
        }
        return Collections.unmodifiableMap(forms);
    }

    /** Whether the inboxes take a line with this first word: exactly those that have a form here. */
    static boolean takesInbox(String verb) {
        return INBOX.containsKey(verb);
    }

    /** Whether the client request channel takes this step: exactly those that have a form here. */
    public static boolean takesChannel(String step) {
        return CHANNEL.containsKey(step);
    }

    /** The first words the inboxes take. */
    static Set<String> inboxVerbs() {
        return INBOX.keySet();
    }

    /** The {@code client} steps with a form of their own. */
    static Set<String> clientSteps() {
        return CLIENT.keySet();
    }

    /** The client request channel's steps with a form. */
    public static Set<String> channelSteps() {
        return CHANNEL.keySet();
    }

    /**
     * The detail for an inbox line whose verb is allowed and whose words are not.
     *
     * @param step the step after {@code client}, or after {@code client for <player>}; null when
     *             there is none or the verb is another one
     */
    static String forInbox(String verb, String step) {
        if ("client".equals(verb) && step != null && CLIENT.containsKey(step)) {
            return USE + "client " + CLIENT.get(step)
                    + (ClientWaitOptions.takesWait(new String[] {step}) && !CLIENT.get(step).contains("wait=") ? WAITS : "");
        }
        return INBOX.containsKey(verb) ? USE + INBOX.get(verb) : null;
    }

    /** The detail for a client request channel line whose step exists and whose words are wrong. */
    public static String forChannel(String step) {
        return CHANNEL.containsKey(step) ? USE + CHANNEL.get(step) : null;
    }
}
