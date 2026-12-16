package com.thelads.core.client.hypixel.quickplay;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class QuickplayScreenLayoutTest {
    /** In a default-size window (GUI 427x240) the ten categories had 7 units each and were drawn over each other. */
    @Test
    void everyCategoryRowHoldsItsTextAtEveryWindowHeight() {
        for (int screenHeight = 240; screenHeight <= 1080; screenHeight++) {
            int dialog = QuickplayScreen.dialogHeight(screenHeight);
            int row = QuickplayScreen.contentHeight(dialog) / QuickplayCategory.values().length;
            assertTrue(row >= 10, "row " + row + " at height " + screenHeight);
            assertTrue(dialog <= screenHeight - 12, "dialog " + dialog + " at height " + screenHeight);
        }
    }
}
