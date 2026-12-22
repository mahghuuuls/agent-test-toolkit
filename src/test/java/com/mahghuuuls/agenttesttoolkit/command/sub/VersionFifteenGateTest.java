package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.command.sub.ClientRequestGate.Facts;
import com.mahghuuuls.agenttesttoolkit.command.sub.ClientRequestGate.Refusal;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** What an older client is refused at once: a body turned, and a picture in a group it cannot take or report. */
class VersionFifteenGateTest {

    private static Refusal body(String version) {
        return ClientRequestGate.refusal(ClientStepRoute.of("body 40 of=Alex wait=done".split(" ")).gateStep(false),
                new Facts(false, false, true, Boolean.TRUE, version));
    }

    @Test
    @DisplayName("client body needs a 1.15.0 client")
    void body() {
        assertEquals(Refusal.CLIENT_TOO_OLD, body("1.14.0"));
        assertNull(body("1.15.0"));
    }

    @Test
    @DisplayName("a group needs clients that report pictures, and 1.14.0 for a camera")
    void group() {
        PictureOptions none = PictureOptions.parse(Collections.<String>emptyList());
        PictureOptions camera = PictureOptions.parse(Collections.singletonList("camera=90,0,4"));
        assertEquals("Screenshot target has no toolkit", refused(false, null, "", none));
        assertEquals("The client does not report pictures", refused(true, null, "", none));
        assertEquals("The client does not report pictures", refused(true, "1.9.0", "", none));
        assertNull(refused(true, "1.10.0", "chat,hud", none));
        assertEquals("This screenshot needs a newer toolkit on the client", refused(true, "1.13.0", "", camera));
        assertNull(refused(true, "1.14.0", "", camera));
        assertNull(PictureAsk.clientRefusal("Bob", true, "1.9.0", "", none, false), "one picture is not waited on");
    }

    private static String refused(boolean canReceive, String version, String hide, PictureOptions options) {
        PictureAsk.Refusal refusal = PictureAsk.clientRefusal("Bob", canReceive, version, hide, options, true);
        return refusal == null ? null : refusal.message;
    }
}
