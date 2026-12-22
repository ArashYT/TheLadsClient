package com.thelads.core.v1_21_11.gui;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

/** 1.21.11: not possible because Screen has no isInputCaptured(); screens that take typed text declare it here. */
public interface InputCapture {
    boolean isInputCaptured();

    /** Screen.isInputCaptured as in 26.x: the screen's own answer, else a focused text box. */
    static boolean captured(Screen screen) {
        return screen instanceof InputCapture own ? own.isInputCaptured()
            : screen != null && screen.getFocused() instanceof EditBox box && box.canConsumeInput();
    }
}
