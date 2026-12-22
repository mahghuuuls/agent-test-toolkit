package com.mahghuuuls.agenttesttoolkit.client.menu;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LaunchSettingTest {

    @Test
    @DisplayName("a world that did not start names Forge's launch setting and its value, and nothing without one")
    void named() {
        assertEquals("fml.queryResult=cancel", QuestionAnswers.launchSetting("cancel"));
        assertNull(QuestionAnswers.launchSetting(null));
        assertNull(QuestionAnswers.launchSetting(""));
    }
}
