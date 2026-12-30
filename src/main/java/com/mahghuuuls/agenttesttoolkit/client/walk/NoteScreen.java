package com.mahghuuuls.agenttesttoolkit.client.walk;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.util.function.Consumer;

/** One line in which the owner says what looks wrong. The game goes on behind it. */
final class NoteScreen extends GuiScreen {

    private static final int WIDTH = 300;
    private static final int MARGIN = 6;

    private final Consumer<String> written;
    private final int maxLength;
    /** The key that opened the screen: while it is still down, its repeats are no text. */
    private int openedBy;
    private GuiTextField field;

    /** @param written told the words at Enter, empty without any; Escape tells nothing */
    NoteScreen(int openedBy, int maxLength, Consumer<String> written) {
        this.openedBy = openedBy;
        this.maxLength = maxLength;
        this.written = written;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        String before = field == null ? "" : field.getText();
        int wide = Math.min(WIDTH, width - 4 * MARGIN);
        field = new GuiTextField(0, fontRenderer, (width - wide) / 2, height / 2 + 30, wide, 18);
        field.setMaxStringLength(maxLength);
        field.setText(before);
        field.setCanLoseFocus(false);
        field.setFocused(true);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        field.updateCursorCounter();
        if (openedBy != Keyboard.KEY_NONE && !Keyboard.isKeyDown(openedBy)) {
            openedBy = Keyboard.KEY_NONE;
        }
    }

    @Override
    protected void keyTyped(char typed, int key) throws IOException {
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            String words = field.getText().trim();
            mc.displayGuiScreen(null);
            written.accept(words);
        } else if (key == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(null);
        } else if (key != openedBy) {
            field.textboxKeyTyped(typed, key);
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) throws IOException {
        super.mouseClicked(x, y, button);
        field.mouseClicked(x, y, button);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        int left = field.x - MARGIN;
        int top = field.y - MARGIN - 12;
        Gui.drawRect(left, top, field.x + field.width + MARGIN, field.y + field.height + MARGIN + 12, 0xC0101010);
        fontRenderer.drawStringWithShadow(I18n.format("agenttesttoolkit.walk.note"), field.x, top + 4, 0xFFAA00);
        field.drawTextBox();
        fontRenderer.drawStringWithShadow(I18n.format("agenttesttoolkit.walk.noteKeys"), field.x,
                field.y + field.height + 5, 0xC0C0C0);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    /** The world the owner writes about stays as it is, and on a server it goes on anyway. */
    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
