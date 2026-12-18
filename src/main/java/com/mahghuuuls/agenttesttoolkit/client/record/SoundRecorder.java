package com.mahghuuuls.agenttesttoolkit.client.record;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.ISoundEventListener;
import net.minecraft.client.audio.SoundEventAccessor;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundManager;
import net.minecraft.util.SoundCategory;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

/**
 * Writes one {@code SOUND} line for each sound the game is about to play, through the listener
 * the game's subtitles use: after other mods replaced or cancelled the sound, and before the game
 * skips it for a volume of 0, so a muted test client still says what would be heard.
 */
final class SoundRecorder implements Recorder, ISoundEventListener {

    static final String REASON_NO_SOUND_SYSTEM = "noSoundSystem";

    /** {@code SoundHandler.sndManager} and {@code SoundManager.loaded}. */
    private static final String MANAGER = "field_147694_f";
    private static final String LOADED = "field_148617_f";

    private Lines lines;

    @Override
    public String refusal(Minecraft mc) {
        return soundSystemStarted(mc.getSoundHandler()) ? null : REASON_NO_SOUND_SYSTEM;
    }

    /** Without its sound system the game never calls a listener. One that cannot be read counts as started. */
    private static boolean soundSystemStarted(SoundHandler handler) {
        try {
            Object manager = ObfuscationReflectionHelper.findField(SoundHandler.class, MANAGER).get(handler);
            return ObfuscationReflectionHelper.findField(SoundManager.class, LOADED).getBoolean(manager);
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            return true;
        }
    }

    @Override
    public int linesPerTick() {
        return 32;
    }

    @Override
    public void begin(Minecraft mc, Lines recording) {
        this.lines = recording;
    }

    @Override
    public void soundPlay(ISound sound, SoundEventAccessor accessor) {
        LogRecord record = lines.next(EventType.SOUND);
        if (record == null) {
            return;
        }
        record.add("sound", String.valueOf(sound.getSoundLocation()));
        try {
            describe(sound, record);
        } catch (RuntimeException unreadable) {
            // On a muted client the game itself never asks a modded sound these things.
            record.add("unreadable", unreadable.getClass().getSimpleName());
        }
        ToolkitLog.write(record);
    }

    private static void describe(ISound sound, LogRecord record) {
        Minecraft mc = Minecraft.getMinecraft();
        SoundCategory category = sound.getCategory();
        if (category != null) {
            record.add("category", category.getName());
        }
        if (sound.getSound() != null) {
            // Volume and pitch are worked out from the chosen variant; without one they cannot be asked.
            record.addDecimal("volume", sound.getVolume()).addDecimal("pitch", sound.getPitch());
        }
        double x = sound.getXPosF();
        double y = sound.getYPosF();
        double z = sound.getZPosF();
        record.addDecimal("x", x).addDecimal("y", y).addDecimal("z", z);
        if (mc.player != null) {
            record.addDecimal("distance", mc.player.getDistance(x, y, z));
        }
        record.add("attenuation", String.valueOf(sound.getAttenuationType()))
                .add("repeats", sound.canRepeat())
                .add("muted", mc.gameSettings.getSoundLevel(SoundCategory.MASTER) <= 0.0F
                        || (category != null && mc.gameSettings.getSoundLevel(category) <= 0.0F));
    }

    @Override
    public void tickEnd(Minecraft mc) {
        // Each sound is its own line, written as it plays.
    }

    @Override
    public void finish(Minecraft mc) {
        // No summary.
    }
}
