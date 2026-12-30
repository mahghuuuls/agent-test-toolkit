package com.mahghuuuls.agenttesttoolkit.client.walk;

import com.mahghuuuls.agenttesttoolkit.client.PromptPanel;
import com.mahghuuuls.agenttesttoolkit.client.ScreenshotTaker;
import com.mahghuuuls.agenttesttoolkit.inbox.HideSet;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import com.mahghuuuls.agenttesttoolkit.net.WalkPress;
import com.mahghuuuls.agenttesttoolkit.net.WalkState;
import com.mahghuuuls.agenttesttoolkit.walk.WalkAnswer;
import com.mahghuuuls.agenttesttoolkit.walk.WalkPlace;
import com.mahghuuuls.agenttesttoolkit.walk.WalkRun;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.List;

/**
 * The owner's side of their tour: the panel that says what is asked and which keys count, the keys, the
 * picture of a wrong place and the line for a note. The server decides everything else, so a key is only
 * told to it, with the step it was pressed for.
 */
public final class Walk implements ToolkitChannel.WalkReceiver {

    private static final int OVER_TICKS = 100;

    private final ScreenshotTaker screenshots;
    private final PromptPanel panel;
    /** Null while there is no tour. Client thread, as all of this class but {@link #receive}. */
    private WalkState state;
    private WalkKeys keys;
    /** A wrong place's picture is on its way; no key but the stop counts until it is there. */
    private boolean picturing;
    /** Stopped while the picture was on its way: the answer goes first, and no note is asked for. */
    private boolean stopping;
    private NoteScreen noting;
    /** The step whose place the note is about. */
    private int notedStep;

    public Walk(ScreenshotTaker screenshots, PromptPanel panel) {
        this.screenshots = screenshots;
        this.panel = panel;
    }

    @Override
    public void receive(WalkState message) {
        Minecraft.getMinecraft().addScheduledTask(() -> apply(message));
    }

    private void apply(WalkState message) {
        WalkRun.Phase phase = message.getPhase();
        if (phase == WalkRun.Phase.OVER) {
            if (state != null) {
                forget();
                panel.tell(I18n.format("agenttesttoolkit.walk.over"), OVER_TICKS);
            }
            return;
        }
        if (state == null || phase == WalkRun.Phase.READY) {
            keys = WalkKeys.choose(message.getKeys(), Walk::isUsed);
            picturing = false;
            stopping = false;
        }
        state = message;
        if (noting != null && message.getStep() != notedStep) {
            closeNote();
        }
        show();
    }

    private void forget() {
        state = null;
        picturing = false;
        panel.showWalk(null, null);
        closeNote();
    }

    /** The tour went on: what is being written is about a place that is no longer asked about. */
    private void closeNote() {
        Minecraft mc = Minecraft.getMinecraft();
        if (noting != null && mc.currentScreen == noting) {
            mc.displayGuiScreen(null);
        }
        noting = null;
    }

    private static boolean isUsed(int code) {
        for (KeyBinding binding : Minecraft.getMinecraft().gameSettings.keyBindings) {
            if (binding.getKeyCode() == code) {
                return true;
            }
        }
        return false;
    }

    private void show() {
        List<String> lines = new ArrayList<String>();
        String title;
        if (state.getPhase() == WalkRun.Phase.READY) {
            title = I18n.format("agenttesttoolkit.walk.ready", state.getLabel(), state.getCount());
            lines.add(key("next", "start"));
        } else if (state.getPhase() == WalkRun.Phase.ASK) {
            title = I18n.format("agenttesttoolkit.walk.ask");
            if (state.getNotAnswered() > 0) {
                lines.add(I18n.format("agenttesttoolkit.walk.open", state.getNotAnswered()));
            }
            lines.add(key("next", "done"));
            lines.add(key("back", "back"));
        } else {
            title = I18n.format("agenttesttoolkit.walk.place", state.getIndex() + 1, state.getCount(), state.getName());
            lines.add(state.getText());
            if (!WalkAnswer.NOT_ANSWERED.equals(state.getAnswer())) {
                lines.add(I18n.format("agenttesttoolkit.walk.answered",
                        I18n.format("agenttesttoolkit.walk." + state.getAnswer())));
            }
            lines.add(key("good", "good"));
            lines.add(key("wrong", "wrong"));
            lines.add(key("next", "next"));
            lines.add(key("back", "back"));
        }
        lines.add(key("stop", "stop"));
        if (WalkKeys.NUMPAD.equals(keys.name)) {
            lines.add(I18n.format("agenttesttoolkit.walk.numLock"));
        }
        panel.showWalk(title, lines);
    }

    /** Such as "Up: looks good". */
    private String key(String key, String meaning) {
        return I18n.format("agenttesttoolkit.walk.key", I18n.format("agenttesttoolkit.walk." + keys.name + "." + key),
                I18n.format("agenttesttoolkit.walk." + meaning));
    }

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent event) {
        if (state == null || !Keyboard.getEventKeyState() || Keyboard.isRepeatEvent()
                || Minecraft.getMinecraft().currentScreen != null) {
            return;
        }
        int code = Keyboard.getEventKey();
        WalkRun.Press press = keys.meaning(code);
        if (picturing) {
            stopping |= press == WalkRun.Press.STOP;
            return;
        }
        if (press == WalkRun.Press.WRONG) {
            if (state.getPhase() == WalkRun.Phase.PLACE) {
                wrong(code);
            }
        } else if (press != null) {
            send(press, "", "");
        }
    }

    private void send(WalkRun.Press press, String text, String file) {
        ToolkitChannel.sendToServer(new WalkPress(state.getLabel(), state.getStep(), press, text, file, keys.name,
                keys.taken));
    }

    /** The picture first, so neither the panel nor the note's line is in it. */
    private void wrong(int code) {
        picturing = true;
        String label = state.getLabel() + "-" + state.getName();
        int step = state.getStep();
        screenshots.takeLocal(new ScreenshotRequest(label, 0, System.currentTimeMillis(), HideSet.canonical("hud,toasts")),
                (saved, file, reason) -> {
                    // Before the check below: a tour that went on meanwhile must still get its keys back.
                    picturing = false;
                    boolean stop = stopping;
                    stopping = false;
                    if (state != null && state.getStep() == step) {
                        send(WalkRun.Press.WRONG, saved ? "" : String.valueOf(reason), saved ? file : "");
                    }
                    if (state != null && stop) {
                        send(WalkRun.Press.STOP, "", "");
                    }
                    if (state == null || stop || state.getStep() != step) {
                        return;
                    }
                    Minecraft mc = Minecraft.getMinecraft();
                    if (mc.currentScreen == null && mc.world != null) {
                        notedStep = step;
                        noting = new NoteScreen(code, WalkPlace.MAX_TEXT, this::note);
                        mc.displayGuiScreen(noting);
                    }
                });
    }

    private void note(String words) {
        noting = null;
        if (state != null && state.getStep() == notedStep) {
            send(WalkRun.Press.NOTE, words, "");
        }
    }

    /** Posted on the network thread as the connection closes. */
    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Minecraft.getMinecraft().addScheduledTask(this::forget);
    }
}
