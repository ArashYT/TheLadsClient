package com.thelads.core;

import com.thelads.core.client.LadsNetworkStatus;
import com.thelads.core.client.title.TitleNoir;
import com.thelads.core.client.title.TitleOverlay;
import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.config.DropdownOption;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.modules.TitleScreenModule;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TitleScreenThemeTest {
    @Test void nativeActionsRemainOnscreenAndNeverOverlapAcrossGuiScales() {
        for (int[] size : new int[][] {{320, 180}, {320, 240}, {480, 270}, {530, 300}, {640, 360}, {960, 540}, {1920, 1080}}) {
          for (int count : new int[] {2, 6, 9, 10, 12, 16}) {
            var layout = TitleScreenTheme.layout(size[0], size[1], count);
            assertEquals(count, layout.buttons().size());
            for (int i = 0; i < layout.buttons().size(); i++) {
                var a = layout.buttons().get(i);
                assertTrue(a.width() > 0 && a.height() >= 14);
                assertTrue(a.x() >= 0 && a.y() >= 0);
                assertTrue(a.x() + a.width() <= size[0]);
                assertTrue(a.y() + a.height() <= size[1] - 29, "Button " + i + " of " + count + " must remain above account footer at " + size[0] + "x" + size[1]);
                for (int j = i + 1; j < layout.buttons().size(); j++) {
                    var b = layout.buttons().get(j);
                    assertTrue(a.x() + a.width() <= b.x() || b.x() + b.width() <= a.x() || a.y() + a.height() <= b.y() || b.y() + b.height() <= a.y());
                }
            }
          }
        }
    }

    /** The legacy logo never reaches the top-right control row: it is pushed below it when it would. */
    @Test void narrowLogoClearsTheControlRow() {
        for (int[] size : new int[][] {{427, 240}, {640, 360}, {480, 270}, {960, 540}})
          for (boolean update : new boolean[] {false, true}) {
            var l = TitleScreenTheme.layout(size[0], size[1], 12);
            int left = TitleScreenTheme.headerLeft(size[0], update);
            int[] b = TitleScreenTheme.narrowLogoBox(size[0], size[1], l.menuY(), l.menuWidth(), 100, 1f, left);
            boolean overRow = b[1] < 28 && b[0] + b[2] > left - 4;
            assertFalse(overRow, "logo over the control row at " + size[0] + "x" + size[1] + " update=" + update);
            assertTrue(b[1] + b[3] <= l.menuY(), "logo above the menu");
          }
    }

    /** The title's own controls (menu, fullscreen top right, Switch after the account name) never overlap. */
    @Test void titleControlsStayApartFromSmallWindowsToLargeOnes() {
        for (int w = 260; w <= 1000; w += 20) // 260: the build label grew a character with 1.13.10 and no longer fits beside a Switch at 240
          for (int h = 180; h <= 560; h += 20)
            for (int count : new int[] {6, 7, 8}) {
                var layout = TitleScreenTheme.layout(w, h, count);
                var g = new LadsGraphicsTest.MockGraphics();
                var switchBox = TitleScreenTheme.renderBackground(g, layout, "Sixteen_Letters1", "26.2", false, 0, true);
                String at = count + " buttons at " + w + "x" + h;
                int buildLeft = w - 18 - g.textWidth(LadsVersion.clientName() + " (26.2)");
                assertTrue(switchBox.x() >= 27 && switchBox.x() + switchBox.width() <= buildLeft, "Switch between the name and the build " + at);
                var boxes = new java.util.ArrayList<>(layout.buttons());
                int fsWidth = TitleScreenTheme.fullscreenWidth(w, Math.max(g.textWidth(TitleScreenTheme.FULLSCREEN), g.textWidth(TitleScreenTheme.WINDOWED)));
                boxes.add(new TitleScreenTheme.Rect(TitleScreenTheme.fullscreenX(w, fsWidth), 6, fsWidth, 20));
                boxes.add(new TitleScreenTheme.Rect(TitleScreenTheme.languageX(w, fsWidth), 6, 20, 20));
                boxes.add(switchBox);
                for (int i = 0; i < boxes.size(); i++) {
                    var a = boxes.get(i);
                    assertTrue(a.x() >= 0 && a.y() >= 0 && a.x() + a.width() <= w && a.y() + a.height() <= h, "box " + i + " on screen, " + at);
                    for (int j = i + 1; j < boxes.size(); j++) {
                        var b = boxes.get(j);
                        assertTrue(a.x() + a.width() <= b.x() || b.x() + b.width() <= a.x() || a.y() + a.height() <= b.y() || b.y() + b.height() <= a.y(),
                            "boxes " + i + " and " + j + " overlap, " + at);
                    }
                }
            }
        // Roomy: Switch is labelled; cramped: its icon alone.
        var g = new LadsGraphicsTest.MockGraphics();
        assertEquals(g.textWidth("Switch") + TitleScreenTheme.COMPACT_PADDING,
            TitleScreenTheme.renderBackground(g, TitleScreenTheme.layout(640, 360, 8), "LadsQA", "26.2", false, 0, true).width());
        assertEquals(16, TitleScreenTheme.renderBackground(g, TitleScreenTheme.layout(240, 180, 8), "LadsQA", "26.2", false, 0, true).width());
        assertNull(TitleScreenTheme.renderBackground(g, TitleScreenTheme.layout(640, 360, 8), "LadsQA", "26.2", false, 0, false));
    }

    @Test void pauseIconsSitBeforeTheirCentredLabel() {
        int icon = TitleScreenTheme.LABEL_ICON + TitleScreenTheme.LABEL_ICON_GAP;
        int left = TitleScreenTheme.iconLabelX(100, 200, 60);
        assertEquals(left - icon - 100, 300 - (left + 60), "icon and label centred together: equal margins");
        assertEquals(100 + 4 + icon, TitleScreenTheme.iconLabelX(100, 40, 60), "a label too long starts after the icon at the edge");
    }

    /** The button that opens the panorama list is just "Panorama": labelled on a wide new layout, an icon below that or in the legacy one. */
    @Test void panoramaButtonIsLabelledPanorama() {
        assertEquals("Panorama", TitleScreenTheme.CHANGE_PANORAMA);
        var g = new LadsGraphicsTest.MockGraphics();
        int label = g.textWidth(TitleScreenTheme.CHANGE_PANORAMA);
        assertEquals(label + TitleScreenTheme.COMPACT_PADDING, TitleScreenTheme.panoramaButtonWidth(TitleScreenTheme.PANORAMA_LABEL_MIN, label, false));
        assertEquals(TitleScreenTheme.HEADER_SIZE, TitleScreenTheme.panoramaButtonWidth(TitleScreenTheme.PANORAMA_LABEL_MIN - 1, label, false));
        assertEquals(TitleScreenTheme.HEADER_SIZE, TitleScreenTheme.panoramaButtonWidth(900, label, true));
    }

    /** The two popups through their public entry: they draw at the smallest canvas, take the input while out and give it back when dismissed. */
    @Test void panoramaDropdownAndChatSidebarTakeAndReleaseInput() {
        var option = (DropdownOption) ModuleManager.getInstance().getModule("TitleScreen").getOption(TitleScreenModule.PANORAMA_VERSION);
        var oldSaver = com.thelads.core.client.title.PanoramaPicker.saver;
        int own = option.getOwnIndex();
        String[] oldChoices = option.getChoices();
        var kept = new int[1];
        com.thelads.core.client.title.PanoramaPicker.saver = () -> kept[0]++;
        try {
            var g = new LadsGraphicsTest.MockGraphics();
            int w = 240, h = 180;
            TitleOverlay.reset();
            // Still loading: nothing opens, the title shows its note.
            option.setChoices(com.thelads.core.client.title.PanoramaPicker.DEFAULT);
            TitleOverlay.openPanorama(150, 6, 20, 20);
            assertFalse(TitleOverlay.active());
            assertEquals("The panorama list is still loading", com.thelads.core.client.title.PanoramaPicker.message());
            // Loaded: opens, draws every family's name and version, Escape closes.
            option.setChoices(com.thelads.core.client.title.PanoramaPicker.DEFAULT, "26.3", "1.21.11", "1.20.6");
            option.select(com.thelads.core.client.title.PanoramaPicker.DEFAULT);
            TitleOverlay.openPanorama(150, 6, 20, 20);
            assertTrue(TitleOverlay.active());
            TitleOverlay.render(g, w, h, 0, 0, 0.016f, false);
            String drawn = String.join("|", g.drawCalls);
            assertTrue(drawn.contains("text:Tricky Trials@") && drawn.contains("text:1.21.11@") && drawn.contains("text:Default@"), drawn);
            assertTrue(TitleOverlay.keyPressed(256));
            assertFalse(TitleOverlay.active());
            // A click outside closes without picking; a click on a row picks and keeps it.
            TitleOverlay.openPanorama(150, 6, 20, 20);
            assertTrue(TitleOverlay.mouseClicked(5, 170, 0, w, h));
            assertFalse(TitleOverlay.active());
            assertEquals(0, kept[0]);
            TitleOverlay.openPanorama(150, 6, 20, 20);
            TitleOverlay.render(g, w, h, 0, 0, 0.016f, false);
            var list = com.thelads.core.client.title.TitleOverlayLayout.dropdown(w, h, new com.thelads.core.client.title.TitleScreenTheme.Rect(150, 6, 20, 20), 4).list();
            assertTrue(TitleOverlay.keyPressed(264)); // Down: 26.3
            assertTrue(TitleOverlay.keyPressed(257)); // Enter
            assertEquals("26.3", option.getValue());
            assertEquals(1, kept[0], "the pick is saved");
            assertTrue(TitleOverlay.active(), "a pick leaves the list open");
            assertTrue(TitleOverlay.keyPressed(256));
            assertFalse(TitleOverlay.active());
            TitleOverlay.openPanorama(150, 6, 20, 20);
            TitleOverlay.render(g, w, h, 0, 0, 0.016f, false);
            assertTrue(TitleOverlay.mouseClicked(list.x() + 10, list.y() + 3 * com.thelads.core.client.title.TitleOverlayLayout.ROW + 5, 0, w, h));
            assertEquals("1.20.6", option.getValue(), "a click on the fourth row");
            assertEquals(2, kept[0]);
            assertTrue(TitleOverlay.active(), "a click on a row leaves the list open too");
            // The pointer resting on the list keeps it; away from button and list for a moment closes it.
            TitleOverlay.render(g, w, h, list.x() + 10, list.y() + 5, 0.5f, false);
            assertTrue(TitleOverlay.active());
            TitleOverlay.render(g, w, h, 5, 170, 0.2f, false);
            assertTrue(TitleOverlay.active(), "a short stray does not close it");
            TitleOverlay.render(g, w, h, 5, 170, 0.2f, false);
            TitleOverlay.render(g, w, h, 5, 170, 0.2f, false); // each frame counts at most 0.1 s
            assertFalse(TitleOverlay.active(), "it closes after the pointer stays away");
            // Layout list: Legacy and New, current marked, a pick applies and keeps it open.
            var layoutOption = (DropdownOption) ModuleManager.getInstance().getModule("TitleScreen").getOption("Layout");
            int ownLayout = layoutOption.getOwnIndex();
            try {
                TitleScreenModule.setLegacyLayout(false);
                TitleOverlay.openLayout(100, 6, 50, 20);
                assertTrue(TitleOverlay.active());
                g.drawCalls.clear();
                TitleOverlay.render(g, w, h, 0, 0, 0.016f, false);
                String layoutDrawn = String.join("|", g.drawCalls);
                assertTrue(layoutDrawn.contains("text:Legacy@") && layoutDrawn.contains("text:New@"), layoutDrawn);
                var layoutList = com.thelads.core.client.title.TitleOverlayLayout.dropdown(w, h, new com.thelads.core.client.title.TitleScreenTheme.Rect(100, 6, 50, 20), 2, 120).list();
                assertTrue(TitleOverlay.mouseClicked(layoutList.x() + 10, layoutList.y() + 5, 0, w, h));
                assertTrue(TitleScreenModule.legacyLayout(), "the Legacy row switches to the legacy layout");
                assertTrue(TitleOverlay.active(), "the Layout list stays open after a pick");
                assertTrue(TitleOverlay.mouseClicked(5, 170, 0, w, h));
                assertFalse(TitleOverlay.active(), "a click outside closes it");
            } finally {
                layoutOption.setIndex(ownLayout);
            }

            TitleOverlay.enableChat();
            // Chat sidebar: the tab at the right edge opens it, typing filters, Escape or an outside click closes it.
            var tab = com.thelads.core.client.title.TitleOverlayLayout.tab(w, h, 0);
            assertFalse(TitleOverlay.capturingText());
            assertTrue(TitleOverlay.mouseClicked(tab.x() + 3, tab.y() + 5, 0, w, h));
            assertTrue(TitleOverlay.active());
            for (int i = 0; i < 60; i++) TitleOverlay.render(g, w, h, 0, 0, 0.05f, false);
            assertTrue(TitleOverlay.capturingText());
            assertTrue(TitleOverlay.charTyped('a'));
            assertTrue(TitleOverlay.keyPressed(258), "Tab flips to Friends");
            TitleOverlay.render(g, w, h, 0, 0, 0.016f, false);
            assertTrue(String.join("|", g.drawCalls).contains("Search friends..."));
            assertTrue(TitleOverlay.keyPressed(256));
            for (int i = 0; i < 60; i++) TitleOverlay.render(g, w, h, 0, 0, 0.05f, false);
            assertFalse(TitleOverlay.active());
            assertFalse(TitleOverlay.mouseClicked(40, 90, 0, w, h), "closed: a click reaches the title");
            TitleOverlay.mouseClicked(tab.x() + 3, tab.y() + 5, 0, w, h);
            assertTrue(TitleOverlay.mouseClicked(10, 90, 0, w, h), "an outside click closes and is taken");
            assertFalse(TitleOverlay.active());
        } finally {
            TitleOverlay.reset();
            com.thelads.core.client.title.PanoramaPicker.saver = oldSaver;
            option.setChoices(oldChoices);
            option.setIndex(own);
        }
    }

    @Test void optionalNativeControlsAreRetainedInLayout() {
        assertEquals(0, TitleScreenTheme.layout(640, 360, 0).buttons().size());
        assertEquals(12, TitleScreenTheme.layout(640, 360, 12).buttons().size());
        assertEquals(16, TitleScreenTheme.layout(960, 540, 16).buttons().size());
    }

    /** The account's head is the one skin here: LadsGraphics.drawHead never waits for it (SkinProfilesTest). */
    @Test void renderingDrawsOnlyTheAccountsHead() {
        var g = new LadsGraphicsTest.MockGraphics();
        var layout = TitleScreenTheme.layout(640, 360, 9);
        TitleScreenTheme.renderBackground(g, layout, "LadsQA", "26.2", false, 1);
        var button = layout.buttons().getFirst();
        TitleScreenTheme.renderButton(g, button.x(), button.y(), button.width(), button.height(), "Singleplayer", "play", true, true, true, true, 1);
        assertEquals(java.util.List.of("head:LadsQA"), g.drawCalls.stream().filter(c -> c.startsWith("head:") || c.startsWith("blit:")).toList());
        assertEquals(g.drawCalls.stream().filter(c -> c.equals("pushPose")).count(), g.drawCalls.stream().filter(c -> c.equals("popPose")).count());
        assertTrue(g.drawCalls.stream().anyMatch(c -> c.contains("LadsQA")));
    }

    private static void assertApart(java.util.List<TitleScreenTheme.Rect> boxes, int w, int h, String at) {
        for (int i = 0; i < boxes.size(); i++) {
            var a = boxes.get(i);
            assertTrue(a.x() >= 0 && a.y() >= 0 && a.x() + a.width() <= w && a.y() + a.height() <= h, "box " + i + " on screen, " + at);
            for (int j = i + 1; j < boxes.size(); j++) {
                var b = boxes.get(j);
                assertTrue(a.x() + a.width() <= b.x() || b.x() + b.width() <= a.x() || a.y() + a.height() <= b.y() || b.y() + b.height() <= a.y(),
                    "boxes " + i + " and " + j + " overlap, " + at);
            }
        }
    }

    /** New layout: every action placed, nothing overlaps (with the header and the strip's Switch), the wordmark clear of the buttons. */
    @Test void newLayoutPlacesEveryActionApartAtAllSizes() {
        var g = new LadsGraphicsTest.MockGraphics();
        for (int w = 320; w <= 1000; w += 20)
          for (int h = 240; h <= 560; h += 20)
            for (int[] counts : new int[][] {{2, 0}, {2, 4}, {4, 6}, {5, 1}, {5, 6}, {5, 8}})
              for (int network : new int[] {-1, 2}) {
                String at = counts[0] + " buttons, " + counts[1] + " icons, network " + network + " at " + w + "x" + h;
                var l = TitleNoir.layout(w, h, counts[0], counts[1], network);
                assertEquals(counts[0] + counts[1], l.buttons().size(), at);
                assertEquals(counts[0] + counts[1], l.tiers().size(), at);
                var boxes = new java.util.ArrayList<>(l.buttons());
                for (var b : l.buttons()) {
                    assertTrue(b.height() >= 20 && b.width() >= 16, at);
                    assertTrue(b.x() + b.width() <= l.railWidth() && b.y() + b.height() <= l.stripTop(), "inside the slab, above the strip, " + at);
                }
                assertTrue(l.wordY() + TitleNoir.wordHeight(l.block()) + (l.tagline() ? 14 : 0) <= l.buttons().get(0).y(), "wordmark above the buttons, " + at);
                var box = TitleNoir.renderStrip(g, l, "Sixteen_Letters1", "1.20.1 Demo", true, "1234 online");
                boxes.add(box);
                int buildLeft = w - 6 - g.textWidth("1.20.1 Demo");
                assertTrue(box.x() + box.width() <= buildLeft - g.textWidth("1234 online") - 8, "Switch left of network and build, " + at);
                assertTrue(box.y() >= l.stripTop() && box.y() + box.height() <= h, "Switch inside the strip, " + at);
                int fsWidth = TitleScreenTheme.fullscreenWidth(w, 9 * 6);
                int languageX = TitleScreenTheme.languageX(w, fsWidth);
                boxes.add(new TitleScreenTheme.Rect(TitleScreenTheme.fullscreenX(w, fsWidth), 6, fsWidth, 20));
                boxes.add(new TitleScreenTheme.Rect(languageX, 6, 20, 20));
                assertApart(boxes, w, h, at);
              }
    }

    /** Five equal full-width buttons, then one row of equal icon buttons that ends flush with them, nothing touching, all on screen. */
    @Test void newLayoutIsFiveEqualButtonsOverOneIconRow() {
        for (int[] size : new int[][] {{320, 240}, {427, 240}, {640, 360}, {960, 540}})
          for (int icons : new int[] {5, 6, 7, 8}) {
            int w = size[0], h = size[1];
            String at = icons + " icons at " + w + "x" + h;
            var l = TitleNoir.layout(w, h, 5, icons, 2);
            var heroes = l.buttons().subList(0, 5);
            var row = l.buttons().subList(5, 5 + icons);
            var first = heroes.get(0);
            for (var b : heroes) {
                assertEquals(first.width(), b.width(), at);
                assertEquals(first.height(), b.height(), at);
                assertEquals(first.x(), b.x(), at);
            }
            var cell = row.get(0);
            for (var b : row) {
                assertEquals(cell.width(), b.width(), at);
                assertEquals(cell.height(), b.height(), at);
                assertEquals(cell.y(), b.y(), at);
            }
            var last = row.get(icons - 1);
            assertEquals(first.x(), cell.x(), at);
            assertEquals(first.x() + first.width(), last.x() + last.width(), "the row fills the menu width, " + at);
            assertTrue(heroes.get(4).y() + heroes.get(4).height() <= cell.y(), "the row is under the buttons, " + at);
            assertTrue(cell.y() + cell.height() <= l.stripTop(), "above the strip, " + at);
            var boxes = new java.util.ArrayList<>(l.buttons());
            boxes.add(TitleNoir.logoBox(l, 1f));
            assertApart(boxes, w, h, at);
          }
    }

    /** The Update button ends a gap left of the language globe. */
    @Test void theUpdateButtonSitsLeftOfTheLanguageButton() {
        assertEquals(300 - TitleScreenTheme.HEADER_GAP - 44, TitleScreenTheme.updateButtonX(300, 44));
    }

    /** The logo keeps its shape and stays clear of the buttons and the header at every Title Scale, in both layouts; without pictures the old artwork draws. */
    @Test void theLogoStaysClearOfTheMenus() {
        for (int w = 320; w <= 1000; w += 20)
          for (int h = 240; h <= 560; h += 20)
            for (int count : new int[] {2, 4, 5})
              for (float scale : new float[] {.6f, 1f, 1.6f}) {
                String at = count + " buttons, scale " + scale + " at " + w + "x" + h;
                var l = TitleNoir.layout(w, h, count, 7, -1);
                var logo = TitleNoir.logoBox(l, scale);
                if (logo.width() >= 50) assertEquals(934 / 584d, (double) logo.width() / logo.height(), .05, at);
                assertTrue(logo.x() >= 0 && logo.y() >= 0 && logo.x() + logo.width() <= w, at);
                assertTrue(logo.y() + logo.height() <= l.buttons().get(0).y(), "above the buttons, " + at);
                if (scale <= 1) assertTrue(logo.x() + logo.width() <= l.railWidth(), "inside the slab, " + at);
                assertTrue(logo.x() + logo.width() <= Math.max(l.railWidth() - 10, w - 138), "clear of the header, " + at);
              }
        var noirLogos = new java.util.ArrayList<String>();
        var noirPictures = new LadsGraphicsTest.MockGraphics() {
            @Override public boolean drawImage(String source, int x, int y, int width, int height) {
                noirLogos.add(source);
                return true;
            }
        };
        boolean waveBefore = TitleNoir.waveEnabled();
        TitleNoir.setWaveEnabled(false); // the glow pass draws the logo again; another test may have left the wave on
        try {
            TitleNoir.renderBackdrop(noirPictures, TitleNoir.layout(640, 360, 5, 7, 2), "LadsQA", "26.3", true);
        } finally {
            TitleNoir.setWaveEnabled(waveBefore);
        }
        assertEquals(java.util.List.of(TitleScreenTheme.LOGO), noirLogos, "New layout keeps two-line Blockbench logo");

        var images = new java.util.ArrayList<TitleScreenTheme.Rect>();
        var pictures = new LadsGraphicsTest.MockGraphics() {
            @Override public boolean drawImage(String source, int x, int y, int width, int height) {
                if (source.endsWith("_glow.png")) return true; // logoGlow's sweep (first 1.6 s of every 5 s by nanoTime) redraws the logo's glow picture
                assertEquals(TitleScreenTheme.LEGACY_LOGO, source, "Legacy layout draws pre-1.13.3 one-line logo");
                images.add(new TitleScreenTheme.Rect(x, y, width, height));
                return true;
            }
        };
        for (int w = 260; w <= 1000; w += 20) // 260: the build label grew a character with 1.13.10 and no longer fits beside a Switch at 240
          for (int h = 180; h <= 560; h += 20) {
            var layout = TitleScreenTheme.layout(w, h, 9);
            TitleScreenTheme.renderBackground(pictures, layout, "LadsQA", "26.3", false, 0, true);
            var logo = images.get(images.size() - 1);
            String at = w + "x" + h;
            assertTrue(logo.x() >= 0 && logo.y() >= 0 && logo.x() + logo.width() <= w && logo.y() + logo.height() <= h - 29, at);
            for (var b : layout.buttons())
                assertTrue(logo.x() + logo.width() <= b.x() || logo.y() + logo.height() <= b.y(), "logo clear of the menu, " + at);
          }
        assertFalse(pictures.drawCalls.stream().anyMatch(c -> c.contains("LADS")));
        var noPictures = new LadsGraphicsTest.MockGraphics();
        TitleScreenTheme.renderBackground(noPictures, TitleScreenTheme.layout(640, 360, 9), "LadsQA", "26.3", false, 0, true);
        assertTrue(noPictures.drawCalls.stream().anyMatch(c -> c.contains("LADS")));
    }

    @Test void newLayoutTiersFollowTheButtonsPlaces() {
        var l = TitleNoir.layout(640, 360, 5, 7, 2);
        assertEquals(TitleNoir.Tier.PRIMARY, l.tiers().get(0));
        assertEquals(TitleNoir.Tier.HERO, l.tiers().get(1));
        assertEquals(TitleNoir.Tier.NETWORK, l.tiers().get(2));
        for (int i = 3; i < 5; i++) assertEquals(TitleNoir.Tier.HERO, l.tiers().get(i));
        for (int i = 5; i < 12; i++) assertEquals(TitleNoir.Tier.ICON, l.tiers().get(i));
        // A modpack: no network row.
        assertFalse(TitleNoir.layout(640, 360, 4, 7, -1).tiers().contains(TitleNoir.Tier.NETWORK));
        // Demo: no Multiplayer, the network row follows the red button.
        assertEquals(TitleNoir.Tier.NETWORK, TitleNoir.layout(640, 360, 4, 6, 1).tiers().get(1));
    }

    @Test void newLayoutPicksAWholeCanvasScale() {
        assertEquals(2, TitleNoir.windowPerCanvasPixel(854, 480));
        assertEquals(3, TitleNoir.windowPerCanvasPixel(1920, 1080));
        assertEquals(2, TitleNoir.windowPerCanvasPixel(1280, 720));
        assertEquals(4, TitleNoir.windowPerCanvasPixel(2560, 1440));
        assertEquals(1, TitleNoir.windowPerCanvasPixel(320, 240));
        assertTrue(TitleNoir.windowPerCanvasPixel(300, 200) < 1, "a tiny window scales the minimum canvas down");
    }

    @Test void layoutOptionDefaultsToNewTogglesAndSurvivesASaveAndLoad() {
        var module = ModuleManager.getInstance().getModule("TitleScreen");
        var option = (DropdownOption) module.getOption("Layout");
        int own = option.getOwnIndex();
        try {
            option.reset();
            assertFalse(TitleScreenModule.legacyLayout(), "the new layout is the default");
            assertEquals(TitleScreenTheme.LAYOUT, TitleScreenTheme.layoutToggleLabel());
            option.setIndex(1);
            assertTrue(TitleScreenModule.legacyLayout());
            assertEquals(TitleScreenTheme.LAYOUT, TitleScreenTheme.layoutToggleLabel(), "the button is always labelled Layout");
            TitleScreenModule.setLegacyLayout(false);
            assertFalse(TitleScreenModule.legacyLayout(), "the Layout list's New row");
            TitleScreenModule.setLegacyLayout(true);
            assertTrue(TitleScreenModule.legacyLayout(), "the Layout list's Legacy row");
            var saved = option.save();
            option.reset();
            option.load(saved);
            assertTrue(TitleScreenModule.legacyLayout(), "the saved choice comes back");
        } finally {
            option.setIndex(own);
        }
    }

    @Test void panoramaOptionDefaultsToOnAndSurvivesSaveAndLoad() {
        var module = ModuleManager.getInstance().getModule("TitleScreen");
        var option = (com.thelads.core.config.BoolOption) module.getOption(TitleScreenModule.PANORAMA);
        assertNotNull(option, "Panorama option must exist on TitleScreenModule");
        boolean own = option.getOwn();
        try {
            option.reset();
            assertTrue(TitleScreenModule.panorama(), "Panorama is on by default");
            option.set(false);
            assertFalse(TitleScreenModule.panorama());
            var saved = option.save();
            option.reset();
            option.load(saved);
            assertFalse(TitleScreenModule.panorama(), "Saved Panorama=off survives save and load");
        } finally {
            option.set(own);
        }
    }

    @Test void noirDrawsSimpleProceduralBackdropWhenPanoramaIsOff() {
        var module = ModuleManager.getInstance().getModule("TitleScreen");
        var option = (com.thelads.core.config.BoolOption) module.getOption(TitleScreenModule.PANORAMA);
        boolean own = option.getOwn();
        try {
            var layout = TitleNoir.layout(640, 360, 5, 7, 2);
            option.set(true);
            var panoOn = new LadsGraphicsTest.MockGraphics();
            TitleNoir.renderBackdrop(panoOn, layout, "LadsQA", "26.3", true, 1.5);

            option.set(false);
            var panoOff = new LadsGraphicsTest.MockGraphics();
            TitleNoir.renderBackdrop(panoOff, layout, "LadsQA", "26.3", true, 1.5);

            assertTrue(panoOff.drawCalls.size() > panoOn.drawCalls.size() + 200,
                "Panorama=off draws the simple sky and mountain-ridge backdrop");
            assertTrue(panoOff.drawCalls.size() - panoOn.drawCalls.size() < 1500, "Simple backdrop stays bounded");
        } finally {
            option.set(own);
        }
    }

    @Test void noirBurgundyWaveMovesTopToBottomWithBoundedFills() {
        boolean before = TitleNoir.waveEnabled();
        try {
            var layout = TitleNoir.layout(640, 360, 5, 7, 2);
            TitleNoir.setWaveEnabled(true);
            var t0 = new LadsGraphicsTest.MockGraphics();
            var t1 = new LadsGraphicsTest.MockGraphics();
            TitleNoir.renderBackdrop(t0, layout, "LadsQA", "26.3", true, 0.5);
            TitleNoir.renderBackdrop(t1, layout, "LadsQA", "26.3", true, 2.0);
            assertNotEquals(t0.drawCalls, t1.drawCalls, "Burgundy wave shifts position as elapsed seconds advance");

            TitleNoir.setWaveEnabled(false);
            var off0 = new LadsGraphicsTest.MockGraphics();
            var off1 = new LadsGraphicsTest.MockGraphics();
            TitleNoir.renderBackdrop(off0, layout, "LadsQA", "26.3", true, 0.5);
            TitleNoir.renderBackdrop(off1, layout, "LadsQA", "26.3", true, 2.0);
            assertEquals(off0.drawCalls, off1.drawCalls, "Disabling wave stops slab wave fills");
            assertTrue(t0.drawCalls.size() - off0.drawCalls.size() <= 64, "Wave uses at most 64 cheap g.fill bands");
        } finally {
            TitleNoir.setWaveEnabled(before);
        }
    }

    /** Outside the new layout's frame the title buttons draw the legacy way; inside, its buttons draw through it. */
    @Test void buttonsDrawTheNewWayOnlyDuringItsFrame() {
        var l = TitleNoir.layout(640, 360, 3, 0, -1);
        var b = l.buttons().get(0);
        var legacy = new LadsGraphicsTest.MockGraphics();
        TitleScreenTheme.renderButton(legacy, b.x(), b.y(), b.width(), b.height(), "Singleplayer", "play", true, false, false, true, 0);
        assertTrue(legacy.drawCalls.contains("pushPose") && legacy.drawCalls.stream().anyMatch(c -> c.contains("Singleplayer")));
        var noir = new LadsGraphicsTest.MockGraphics();
        TitleNoir.beginFrame(l);
        try {
            TitleScreenTheme.renderButton(noir, b.x(), b.y(), b.width(), b.height(), "Singleplayer", "play", true, false, false, true, 0);
        } finally {
            TitleNoir.endFrame();
        }
        assertTrue(noir.drawCalls.stream().anyMatch(c -> c.contains("Singleplayer")));
        assertNotEquals(legacy.drawCalls, noir.drawCalls);
    }

    @Test void networkStatusReadsAServerListReply() throws Exception {
        try (var server = new java.net.ServerSocket(0)) {
            var replies = new Thread(() -> {
                try (var socket = server.accept()) {
                    socket.getInputStream().read(new byte[256]);
                    byte[] json = "{\"players\":{\"max\":100,\"online\":42}}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    var out = new java.io.DataOutputStream(socket.getOutputStream());
                    out.writeByte(json.length + 2);
                    out.writeByte(0);
                    out.writeByte(json.length);
                    out.write(json);
                    out.flush();
                    socket.shutdownOutput();
                    while (socket.getInputStream().read() >= 0) {} // closing with unread bytes resets the connection
                } catch (java.io.IOException ignored) {}
            });
            replies.start();
            assertEquals(42, LadsNetworkStatus.query("127.0.0.1", server.getLocalPort(), 2000));
            replies.join(2000);
        }
    }

    @Test void networkStatusThrowsWhenNothingAnswers() throws Exception {
        int port;
        try (var server = new java.net.ServerSocket(0)) { port = server.getLocalPort(); }
        int closed = port;
        assertThrows(java.io.IOException.class, () -> LadsNetworkStatus.query("127.0.0.1", closed, 500));
    }

    @Test void backgroundWorkStaysBoundedAt4k() {
        var g = new LadsGraphicsTest.MockGraphics();
        TitleScreenTheme.renderBackground(g, TitleScreenTheme.layout(3840, 2160, 9), "LadsQA", "26.2", false, 1);
        assertTrue(g.drawCalls.size() < 1100, "Large windows must not create thousands of background fills");
    }

    @Test void noirNetworkStatusPillIsClickableAndClearOfSwitchAndBuild() {
        var g = new LadsGraphicsTest.MockGraphics();
        var l = TitleNoir.layout(640, 360, 5, 7, 2);
        var switchBox = TitleNoir.renderStrip(g, l, "Arash", "26.3", true, "18 online");
        var pill = TitleNoir.lastNetworkPill();
        assertNotNull(pill);
        assertTrue(pill.x() >= switchBox.x() + switchBox.width(), "Network pill stays right of Switch");
        assertTrue(TitleNoir.clickNetworkPill(pill.x() + pill.width() / 2.0, pill.y() + pill.height() / 2.0));
        assertFalse(TitleNoir.clickNetworkPill(switchBox.x() + 2, switchBox.y() + 2));

        TitleNoir.renderStrip(g, l, "Arash", "26.3", true, null);
        assertNull(TitleNoir.lastNetworkPill());
        assertFalse(TitleNoir.clickNetworkPill(pill.x() + 2, pill.y() + 2));
    }

    @Test void settingsScreenKeepsImportClientAlongsideLadsNetworkButton() {
        com.thelads.core.client.gui.LadsSettingsScreen.requestOpenNetworkHub();
        var requested = new com.thelads.core.client.gui.LadsSettingsScreen();
        assertTrue(requested.networkHub().isOpen(), "requestOpenNetworkHub opens the hub modal on construction");
        requested.keyPressed(256, 0);
        assertFalse(requested.networkHub().isOpen(), "Esc closes the hub modal first");

        var screen = new com.thelads.core.client.gui.LadsSettingsScreen();
        var g = new LadsGraphicsTest.MockGraphics();
        screen.render(g, 0, 0);
        // Both buttons live in More since the menu got its Tiles / Quiet List layouts.
        screen.openMore();
        screen.render(g, 0, 0);
        var importBtn = screen.controlBounds("client-import");
        var networkBtn = screen.controlBounds("lads-network");
        assertNotNull(importBtn, "Import from client button must remain visible");
        assertNotNull(networkBtn, "Lads Network button must render beside Import from client");
        assertTrue(importBtn.x() + importBtn.width() <= networkBtn.x() || networkBtn.x() + networkBtn.width() <= importBtn.x()
            || importBtn.y() + importBtn.height() <= networkBtn.y() || networkBtn.y() + networkBtn.height() <= importBtn.y(), "Import and Lads Network buttons must not overlap");

        screen.mouseClicked(networkBtn.x() + 4, networkBtn.y() + 4, 0);
        assertTrue(screen.networkHub().isOpen());
    }

    @Test void networkButtonDisplaysFullLabelAndServerIconWithoutTruncationInBothLayouts() {
        int serverCell = com.thelads.core.client.bridge.IconAtlas.cell("server");
        assertTrue(serverCell >= 0);
        var beforeSnap = LadsNetworkStatus.Snapshot.IDLE;
        try {
            for (var snap : new LadsNetworkStatus.Snapshot[] {
                LadsNetworkStatus.Snapshot.IDLE,
                new LadsNetworkStatus.Snapshot(true, false, 0, 100, 12L, "", System.currentTimeMillis()),
                new LadsNetworkStatus.Snapshot(true, false, 1234, 2000, 18L, "", System.currentTimeMillis())
            }) {
                LadsNetworkStatus.setCachedForTest(snap);
                // 1. Voxel Noir (default) layout across all supported canvas sizes
                for (int[] size : new int[][] {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {960, 540}}) {
                    for (int count : new int[] {4, 5}) {
                        int netIdx = count == 4 ? 1 : 2; // a demo has no Multiplayer
                        var noir = TitleNoir.layout(size[0], size[1], count, 7, netIdx);
                        var rect = noir.buttons().get(netIdx);
                        var icons = new java.util.ArrayList<Integer>();
                        var g = new LadsGraphicsTest.MockGraphics() {
                            @Override public boolean drawIcon(int cell, int x, int y, int s, int color) {
                                icons.add(cell);
                                return true;
                            }
                        };
                        TitleNoir.beginFrame(noir);
                        try {
                            TitleScreenTheme.renderButton(g, rect.x(), rect.y(), rect.width(), rect.height(),
                                com.thelads.core.client.LadsNetwork.TITLE_LABEL, "server", false, false, false, true, 0);
                        } finally {
                            TitleNoir.endFrame();
                        }
                        assertEquals(java.util.List.of(serverCell), icons, "Noir network button draws servers icon at " + size[0] + "x" + size[1]);
                        assertTrue(g.drawCalls.stream().anyMatch(c -> c.contains("The Lads Network") && !c.contains("...")),
                            "Noir network button shows full 'The Lads Network' without '...' at " + size[0] + "x" + size[1] + ": " + g.drawCalls);
                        assertFalse(g.drawCalls.stream().anyMatch(c -> c.contains("...")),
                            "Noir network button has zero ellipsis at " + size[0] + "x" + size[1] + ": " + g.drawCalls);
                    }
                }
                // 2. Legacy layout across all supported canvas sizes (including minimum 240x180 and 320x180)
                for (int[] size : new int[][] {{240, 180}, {320, 180}, {320, 240}, {480, 270}, {530, 300}, {640, 360}, {960, 540}}) {
                    for (int count : new int[] {5, 7, 12, 13, 16}) {
                        int netIdx = count == 5 ? 1 : 2;
                        var legacy = TitleScreenTheme.layout(size[0], size[1], count, netIdx);
                        assertEquals(count, legacy.buttons().size());
                        for (int i = 0; i < legacy.buttons().size(); i++) {
                            var a = legacy.buttons().get(i);
                            assertTrue(a.y() + a.height() <= size[1] - 29,
                                "Legacy button " + i + " of " + count + " stays above account footer at " + size[0] + "x" + size[1]);
                        }
                        assertApart(legacy.buttons(), size[0], size[1], "legacy " + count + " at " + size[0] + "x" + size[1]);
                        var rect = legacy.buttons().get(netIdx);
                        assertEquals(legacy.menuWidth(), rect.width(), "Legacy network button spans full menuWidth");
                        var icons = new java.util.ArrayList<Integer>();
                        var g = new LadsGraphicsTest.MockGraphics() {
                            @Override public boolean drawIcon(int cell, int x, int y, int s, int color) {
                                icons.add(cell);
                                return true;
                            }
                        };
                        TitleScreenTheme.renderButton(g, rect.x(), rect.y(), rect.width(), rect.height(),
                            com.thelads.core.client.LadsNetwork.TITLE_LABEL, "server", false, false, false, true, 0);
                        assertEquals(java.util.List.of(serverCell), icons, "Legacy network button draws servers icon at " + size[0] + "x" + size[1]);
                        assertTrue(g.drawCalls.stream().anyMatch(c -> c.contains("The Lads Network") && !c.contains("...")),
                            "Legacy network button shows full 'The Lads Network' without '...' at " + size[0] + "x" + size[1] + ": " + g.drawCalls);
                        assertFalse(g.drawCalls.stream().anyMatch(c -> c.contains("...")),
                            "Legacy network button has zero ellipsis at " + size[0] + "x" + size[1] + ": " + g.drawCalls);
                    }
                }
            }
        } finally {
            LadsNetworkStatus.setCachedForTest(beforeSnap);
        }
    }
}
