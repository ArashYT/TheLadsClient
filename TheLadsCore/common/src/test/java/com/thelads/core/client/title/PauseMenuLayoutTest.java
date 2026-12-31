package com.thelads.core.client.title;

import static com.thelads.core.client.title.PauseMenuLayout.Slot.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class PauseMenuLayoutTest {
    @Test void groupsWithQuitApartAtTheBottom() {
        // The order buttons arrive in does not matter; their slots do.
        var slots = List.of(QUIT, LADS, BACK, EXTRAS, STATS, OPTIONS, MULTIPLAYER, ADVANCEMENTS, WORLD, REPLAYS);
        var boxes = PauseMenuLayout.arrange(slots, 640, 90, 300);
        var back = boxes.get(2); var quit = boxes.get(0);
        assertEquals(320, back.width(), "Back to Game spans the menu");
        assertEquals(320, quit.width(), "Save and Quit spans the menu");
        assertTrue(quit.y() > boxes.get(9).y(), "Save and Quit is last");
        assertEquals(boxes.get(7).y(), boxes.get(4).y(), "Advancements and Statistics share a row");
        assertTrue(boxes.get(7).x() < boxes.get(4).x());
        assertEquals(boxes.get(5).y(), boxes.get(1).y(), "Options and Lads Client share a row");
        assertEquals(boxes.get(6).y(), boxes.get(8).y(), "Multiplayer and world options share a row");
        assertEquals(boxes.get(9).y(), boxes.get(3).y(), "Replays and Extras share a row");
        int gapAboveQuit = quit.y() - (boxes.get(9).y() + boxes.get(9).height());
        assertEquals(PauseMenuLayout.GAP + PauseMenuLayout.APART, gapAboveQuit, "Save and Quit sits apart");
        assertTrue(back.y() >= 90 && quit.y() + quit.height() <= 300, "inside the space given");
    }

    @Test void loneGroupMembersSpanAndOthersPair() {
        var boxes = PauseMenuLayout.arrange(List.of(BACK, OPTIONS, OTHER, OTHER, OTHER, QUIT), 640, 90, 300);
        assertEquals(320, boxes.get(1).width(), "Options without Lads Client spans the row");
        assertEquals(boxes.get(2).y(), boxes.get(3).y(), "other mods' buttons pair up");
        assertEquals(320, boxes.get(4).width(), "an odd one out spans");
    }

    @Test void everyButtonHasItsOwnIcon() {
        var icons = java.util.Arrays.stream(PauseMenuLayout.Slot.values()).map(PauseMenuLayout::icon).toList();
        assertEquals(icons.size(), new java.util.HashSet<>(icons).size(), "one icon per kind of button " + icons);
    }

    @Test void narrowScreensGetOneColumn() {
        var boxes = PauseMenuLayout.arrange(List.of(BACK, ADVANCEMENTS, STATS, QUIT), 300, 60, 260);
        for (int i = 1; i < boxes.size(); i++) assertTrue(boxes.get(i).y() > boxes.get(i - 1).y());
        assertTrue(boxes.stream().allMatch(b -> b.width() == 268));
    }

    @Test void screenshotsPairsWithReplaysOrSpansWhenAlone() {
        var withReplays = PauseMenuLayout.arrange(List.of(BACK, OPTIONS, LADS, SCREENSHOTS, REPLAYS, QUIT), 640, 90, 300);
        assertEquals(withReplays.get(3).y(), withReplays.get(4).y(), "Screenshots and Replays share a row");
        assertTrue(withReplays.get(3).x() < withReplays.get(4).x());

        var alone = PauseMenuLayout.arrange(List.of(BACK, OPTIONS, LADS, SCREENSHOTS, QUIT), 640, 90, 300);
        assertEquals(320, alone.get(3).width(), "Screenshots alone spans the row");
    }

    @Test void idleRecordingRowFollowsFriendsAndCosmetics() {
        var boxes = PauseMenuLayout.arrange(List.of(BACK, FRIENDS, COSMETICS, SCREENSHOTS, REPLAYS, EXTRAS, RECORD, QUIT), 640, 90, 300);
        var record = boxes.get(6); var replays = boxes.get(4);
        assertEquals(record.y(), replays.y(), "Start Recording and Replays share a row");
        assertEquals(record.width(), replays.width());
        assertTrue(record.x() < replays.x());
        assertTrue(record.y() > boxes.get(1).y() && record.y() < boxes.get(3).y(), "between Friends and Screenshots");
        assertEquals(boxes.get(3).y(), boxes.get(5).y(), "Screenshots then pairs with Extras");
        assertNoOverlaps(boxes);
    }

    @Test void whileRecordingThreeControlsShareOneRow() {
        var boxes = PauseMenuLayout.arrange(List.of(BACK, FRIENDS, COSMETICS, SCREENSHOTS, REPLAYS, REC_CANCEL, REC_FINISH, REC_PAUSE, QUIT), 640, 90, 300);
        var finish = boxes.get(6); var pause = boxes.get(7); var cancel = boxes.get(5);
        assertTrue(finish.y() == pause.y() && pause.y() == cancel.y(), "one row");
        assertTrue(finish.width() == pause.width() && pause.width() == cancel.width(), "equal widths");
        assertTrue(finish.x() < pause.x() && pause.x() < cancel.x(), "Finish, Pause, Cancel");
        assertEquals(boxes.get(0).x(), finish.x());
        assertEquals(boxes.get(0).x() + boxes.get(0).width(), cancel.x() + cancel.width(), "spanning the menu");
        assertEquals(boxes.get(3).y(), boxes.get(4).y(), "Replays pairs with Screenshots again");
        assertTrue(finish.y() < boxes.get(3).y());
        assertNoOverlaps(boxes);
    }

    @Test void narrowScreensStackTheRecordingControls() {
        var boxes = PauseMenuLayout.arrange(List.of(BACK, REC_FINISH, REC_PAUSE, REC_CANCEL, QUIT), 300, 60, 260);
        for (int i = 1; i < boxes.size(); i++) assertTrue(boxes.get(i).y() > boxes.get(i - 1).y());
        assertTrue(boxes.stream().allMatch(b -> b.width() == 268));
    }

    private static void assertNoOverlaps(List<PauseMenuLayout.Box> boxes) {
        for (int i = 0; i < boxes.size(); i++)
            for (int j = i + 1; j < boxes.size(); j++) {
                var a = boxes.get(i); var b = boxes.get(j);
                assertFalse(a.x() < b.x() + b.width() && b.x() < a.x() + a.width()
                    && a.y() < b.y() + b.height() && b.y() < a.y() + a.height(), a + " overlaps " + b);
            }
    }
}
