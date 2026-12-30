package com.mahghuuuls.agenttesttoolkit.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Configuration validation.
 *
 * <p>This issue is Foundation work with no runtime behavior of its own, so these tests are
 * effectively all the evidence it can produce directly. Its real verification comes through
 * its consumers, principally the arena.
 */
class ToolkitConfigTest {

    @Test
    @DisplayName("defaults are self-consistent and usable")
    void defaultsAreUsable() {
        ToolkitConfig d = ToolkitConfig.DEFAULTS;
        assertTrue(d.getDefaultArenaWidth() >= ToolkitConfig.MIN_ARENA_DIMENSION);
        assertTrue(d.getDefaultArenaHeight() >= ToolkitConfig.MIN_ARENA_DIMENSION);
        assertTrue(d.getDefaultArenaLength() >= ToolkitConfig.MIN_ARENA_DIMENSION);
        assertTrue(d.getDefaultArenaWidth() <= d.getMaxArenaDimension());
        assertTrue(d.getDefaultArenaHeight() <= d.getMaxArenaDimension());
        assertTrue(d.getDefaultArenaLength() <= d.getMaxArenaDimension());
        assertTrue(d.getMaxNbtOutputLength() > 0);
        assertEquals(8192, d.getMaxNbtOutputLength(), "default NBT limit");
        assertFalse(d.isJoinExecutionEnabled(), "join execution is off by default");
        assertTrue(d.hasArenaCeiling(), "arenas have a ceiling by default");
        assertFalse(d.isClientHideChatHistory(), "the chat history is shown by default");
        assertEquals("auto", d.getClientLookKey());
        assertTrue(ToolkitConfig.builder().clientHideChatHistory(true).build().isClientHideChatHistory());
    }

    @Test
    @DisplayName("an arena dimension below the minimum is raised to it")
    void tooSmallDimensionIsRaised() {
        // Below three there is no interior at all, since walls consume two of every axis.
        ToolkitConfig c = ToolkitConfig.builder().arenaSize(0, 1, 2).arenaBlock("minecraft:stone").build();
        assertEquals(ToolkitConfig.MIN_ARENA_DIMENSION, c.getDefaultArenaWidth());
        assertEquals(ToolkitConfig.MIN_ARENA_DIMENSION, c.getDefaultArenaHeight());
        assertEquals(ToolkitConfig.MIN_ARENA_DIMENSION, c.getDefaultArenaLength());
    }

    @Test
    @DisplayName("a default dimension above the configured maximum is clamped to it")
    void oversizeDefaultIsClampedToMax() {
        ToolkitConfig c = ToolkitConfig.builder().arenaSize(100, 100, 100).arenaBlock("minecraft:stone").maxArenaDimension(32).build();
        assertEquals(32, c.getMaxArenaDimension());
        assertEquals(32, c.getDefaultArenaWidth());
        assertEquals(32, c.getDefaultArenaHeight());
        assertEquals(32, c.getDefaultArenaLength());
    }

    @Test
    @DisplayName("the configured maximum cannot exceed the absolute ceiling")
    void configuredMaximumCannotEscapeAbsoluteCeiling() {
        // The ceiling exists so a mistyped dimension cannot stall the server. A purely
        // configurable limit would not achieve that, because the mistype could land in the
        // limit itself.
        ToolkitConfig c = ToolkitConfig.builder().arenaBlock("minecraft:stone").maxArenaDimension(Integer.MAX_VALUE).build();
        assertEquals(ToolkitConfig.ABSOLUTE_MAX_ARENA_DIMENSION, c.getMaxArenaDimension());
    }

    @Test
    @DisplayName("the configured maximum cannot fall below the minimum")
    void configuredMaximumCannotFallBelowMinimum() {
        ToolkitConfig c = ToolkitConfig.builder().arenaBlock("minecraft:stone").maxArenaDimension(-5).build();
        assertEquals(ToolkitConfig.MIN_ARENA_DIMENSION, c.getMaxArenaDimension());
        assertEquals(ToolkitConfig.MIN_ARENA_DIMENSION, c.getDefaultArenaWidth());
    }

    @Test
    @DisplayName("a non-positive NBT limit is raised to one")
    void nonPositiveNbtLimitIsRaised() {
        assertEquals(1, ToolkitConfig.builder().arenaBlock("s").maxNbtOutputLength(0).build().getMaxNbtOutputLength());
        assertEquals(1, ToolkitConfig.builder().arenaBlock("s").maxNbtOutputLength(-10).build().getMaxNbtOutputLength());
    }

    @Test
    @DisplayName("a blank construction block falls back to the default")
    void blankBlockFallsBack() {
        assertEquals("minecraft:quartz_block",
                ToolkitConfig.builder().arenaBlock("").build().getDefaultArenaBlock());
        assertEquals("minecraft:quartz_block",
                ToolkitConfig.builder().arenaBlock(null).build().getDefaultArenaBlock());
    }

    @Test
    @DisplayName("adjustment is detectable so it can be reported rather than applied silently")
    void adjustmentIsDetectable() {
        assertTrue(ToolkitConfig.wasAdjusted(100, 32));
        assertFalse(ToolkitConfig.wasAdjusted(32, 32));
    }

    @Test
    @DisplayName("valid values pass through unchanged")
    void validValuesPassThrough() {
        ToolkitConfig c = ToolkitConfig.builder().arenaSize(31, 15, 41).arenaBlock("minecraft:glass").arenaCeiling(false).maxNbtOutputLength(4096).joinExecutionEnabled(true).build();
        assertEquals(31, c.getDefaultArenaWidth());
        assertEquals(15, c.getDefaultArenaHeight());
        assertEquals(41, c.getDefaultArenaLength());
        assertEquals("minecraft:glass", c.getDefaultArenaBlock());
        assertFalse(c.hasArenaCeiling());
        assertEquals(64, c.getMaxArenaDimension());
        assertEquals(4096, c.getMaxNbtOutputLength());
        assertTrue(c.isJoinExecutionEnabled());
    }

    @Test
    @DisplayName("master volume is off by default, passes a valid level through, and clamps the rest")
    void masterVolume() {
        assertFalse(ToolkitConfig.DEFAULTS.isClientMasterVolumeEnabled(), "a preference, so left alone");
        assertEquals(ToolkitConfig.LEAVE_MASTER_VOLUME, ToolkitConfig.DEFAULTS.getClientMasterVolume());

        ToolkitConfig half = ToolkitConfig.builder().clientMasterVolume(0.5F).build();
        assertTrue(half.isClientMasterVolumeEnabled());
        assertEquals(0.5F, half.getClientMasterVolume());

        assertEquals(1.0F, ToolkitConfig.builder().clientMasterVolume(3.0F).build().getClientMasterVolume());
        assertFalse(ToolkitConfig.builder().clientMasterVolume(-0.2F).build().isClientMasterVolumeEnabled(),
                "any negative value leaves it alone");
        assertEquals(0.0F, ToolkitConfig.builder().clientMasterVolume(Float.NaN).build().getClientMasterVolume(),
                "NaN is not passed on to the options file");
        assertEquals(0.0F, ToolkitConfig.builder().clientMusicVolume(Float.NaN).build().getClientMusicVolume());
    }

    @Test
    @DisplayName("weather, hostile, friendly and ambient each leave their category alone unless set")
    void otherVolumes() {
        for (ToolkitConfig.Volume volume : ToolkitConfig.Volume.values()) {
            assertFalse(ToolkitConfig.DEFAULTS.isClientVolumeSet(volume), volume.name());
        }
        ToolkitConfig quiet = ToolkitConfig.builder()
                .clientVolume(ToolkitConfig.Volume.WEATHER, 0F)
                .clientVolume(ToolkitConfig.Volume.HOSTILE, 0F)
                .clientVolume(ToolkitConfig.Volume.FRIENDLY, 0F)
                .clientVolume(ToolkitConfig.Volume.AMBIENT, 2F)
                .build();
        assertTrue(quiet.isClientVolumeSet(ToolkitConfig.Volume.WEATHER));
        assertEquals(0F, quiet.getClientVolume(ToolkitConfig.Volume.HOSTILE));
        assertEquals(1F, quiet.getClientVolume(ToolkitConfig.Volume.AMBIENT), "clamped");
        assertFalse(quiet.isClientVolumeSet(ToolkitConfig.Volume.MASTER), "untouched categories stay untouched");
    }

    @Test
    @DisplayName("each volume names its configuration key and a real vanilla 1.12.2 sound category")
    void volumeNames() {
        // Configuration keys and report prefixes are public: a rename breaks someone's file or parser.
        String[][] expected = {
                {"MASTER", "masterVolume", "master", "master"},
                {"WEATHER", "weatherVolume", "weather", "weather"},
                {"HOSTILE", "hostileVolume", "hostile", "hostile"},
                {"FRIENDLY", "friendlyVolume", "neutral", "friendly"},
                {"AMBIENT", "ambientVolume", "ambient", "ambient"}};
        assertEquals(expected.length, ToolkitConfig.Volume.values().length);
        for (String[] row : expected) {
            ToolkitConfig.Volume volume = ToolkitConfig.Volume.valueOf(row[0]);
            assertEquals(row[1], volume.getConfigKey());
            assertEquals(row[2], volume.getCategoryName());
            assertEquals(row[3], volume.getRecordPrefix());
            assertTrue(net.minecraft.util.SoundCategory.getByName(volume.getCategoryName()) != null,
                    "a real 1.12.2 category: " + volume.getCategoryName());
        }
    }

    @Test
    @DisplayName("no pause on lost focus is off by default and on only when asked for")
    void noPauseOnLostFocus() {
        assertFalse(ToolkitConfig.DEFAULTS.isClientNoPauseOnLostFocus(), "your own setting, so untouched");
        assertTrue(ToolkitConfig.builder().clientNoPauseOnLostFocus(true).build().isClientNoPauseOnLostFocus());
    }

    @Test
    @DisplayName("client actions are off by default and on only when asked for (REQ-203)")
    void allowActions() {
        assertFalse(ToolkitConfig.DEFAULTS.isClientAllowActions());
        assertTrue(ToolkitConfig.builder().clientAllowActions(true).build().isClientAllowActions());
    }

    @Test
    @DisplayName("the inbox rejoin window defaults to 120 seconds and is clamped to 10 to 600")
    void rejoinWindow() {
        assertEquals(120, ToolkitConfig.DEFAULTS.getInboxRejoinWindowSeconds());
        assertEquals(10, ToolkitConfig.builder().inboxRejoinWindowSeconds(1).build().getInboxRejoinWindowSeconds());
        assertEquals(600, ToolkitConfig.builder().inboxRejoinWindowSeconds(5000).build().getInboxRejoinWindowSeconds());
        assertEquals(45, ToolkitConfig.builder().inboxRejoinWindowSeconds(45).build().getInboxRejoinWindowSeconds());
    }

    @Test
    @DisplayName("a builder reused after build leaves the first configuration unchanged")
    void builderReuse() {
        ToolkitConfig.Builder builder = ToolkitConfig.builder().clientVolume(ToolkitConfig.Volume.WEATHER, 0.2F);
        ToolkitConfig first = builder.build();
        builder.clientVolume(ToolkitConfig.Volume.WEATHER, 0.9F).build();
        assertEquals(0.2F, first.getClientVolume(ToolkitConfig.Volume.WEATHER));
    }

    @Test
    @DisplayName("the three keys added in 1.12.0 are off by default, each set on its own, and leave the others alone")
    void keysOf1120() {
        ToolkitConfig d = ToolkitConfig.DEFAULTS;
        assertFalse(d.isRemoveIncludeUnloads(), "diagnostics.removeIncludeUnloads defaults to false");
        assertFalse(d.isInboxServerInbox(), "inbox.serverInbox defaults to false");
        assertFalse(d.isClientHudHeights(), "client.hudHeights defaults to false");
        ToolkitConfig unloads = ToolkitConfig.builder().removeIncludeUnloads(true).build();
        assertTrue(unloads.isRemoveIncludeUnloads());
        assertFalse(unloads.isInboxServerInbox());
        assertFalse(unloads.isClientHudHeights());
        ToolkitConfig server = ToolkitConfig.builder().inboxServerInbox(true).build();
        assertTrue(server.isInboxServerInbox());
        assertFalse(server.isInboxServerInboxSinglePlayer(), "each key is its own");
        ToolkitConfig single = ToolkitConfig.builder().inboxServerInboxSinglePlayer(true).build();
        assertTrue(single.isInboxServerInboxSinglePlayer());
        assertFalse(single.isInboxServerInbox());
        assertFalse(single.isClientHudHeights());
        assertFalse(server.isRemoveIncludeUnloads());
        assertFalse(server.isInboxEnabled(), "the server inbox does not turn the command inbox on");
        ToolkitConfig hud = ToolkitConfig.builder().clientHudHeights(true).build();
        assertTrue(hud.isClientHudHeights());
        assertFalse(hud.isInboxServerInbox());
        // The builder still carries every older value through the new constructor.
        ToolkitConfig all = ToolkitConfig.builder().clientHideChatHistory(true).inboxLocalJoinOperator(true)
                .clientHudHeights(true).build();
        assertTrue(all.isClientHideChatHistory());
        assertTrue(all.isInboxLocalJoinOperator());
        assertTrue(all.isClientHudHeights());
    }

    @Test
    @DisplayName("the game takes the mouse as vanilla does unless the key is set, and the key is its own")
    void leaveMouseAlone() {
        assertFalse(ToolkitConfig.DEFAULTS.isClientLeaveMouseAlone());
        ToolkitConfig set = ToolkitConfig.builder().clientLeaveMouseAlone(true).build();
        assertTrue(set.isClientLeaveMouseAlone());
        assertFalse(set.isClientHudHeights());
        assertFalse(ToolkitConfig.builder().clientHudHeights(true).build().isClientLeaveMouseAlone());
    }
}
