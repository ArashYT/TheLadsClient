package com.thelads.core.client.title;

import com.thelads.core.client.bridge.LadsGraphics;
import com.thelads.core.modules.TitleScreenModule;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Minecraft's splash text over the title logo: the game's own splashes.txt, one line per launch, placed and pulsing as vanilla does. */
public final class TitleSplash {
    private static String text;

    private TitleSplash() {}

    public static String text() {
        if (text == null) text = pick(LocalDate.now(), lines(), new Random());
        return text;
    }

    static String pick(LocalDate date, List<String> lines, Random random) {
        int month = date.getMonthValue(), day = date.getDayOfMonth();
        if (month == 12 && day == 24) return "Merry X-mas!";
        if (month == 1 && day == 1) return "Happy new year!";
        if (month == 10 && day == 31) return "OOoooOOOoooo! Spooky!";
        return lines.isEmpty() ? "" : lines.get(random.nextInt(lines.size()));
    }

    private static List<String> lines() {
        List<String> out = new ArrayList<>();
        try (InputStream in = TitleSplash.class.getResourceAsStream("/assets/minecraft/texts/splashes.txt")) {
            if (in == null) return out;
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line; (line = reader.readLine()) != null; ) {
                line = line.trim();
                // Vanilla never shows this one (it skips it by its hash).
                if (!line.isEmpty() && !line.equals("This message will never appear on the splash screen, isn't that weird?")) out.add(line);
            }
        } catch (java.io.IOException ignored) {
        }
        return out;
    }

    /** Tilted over the logo's bottom right corner, kept between {@code minX} and {@code maxX} and above {@code maxY}. */
    static void draw(LadsGraphics g, int logoX, int logoY, int logoWidth, int logoHeight, int minX, int maxX, int maxY) {
        if (!TitleScreenModule.splashText() || logoWidth < 50 || text().isEmpty()) return;
        int textWidth = g.textWidth(text());
        double pulse = 1.8 - Math.abs(Math.sin(System.nanoTime() / 1_000_000 % 1000 / 1000.0 * Math.PI * 2) * .1);
        float size = (float)(pulse * 100 / (textWidth + 32) * Math.max(.5, Math.min(1.2, logoWidth / 200.0)));
        float half = textWidth * size / 2;
        float x = Math.max(minX + half, Math.min(maxX - half, logoX + logoWidth * .84f));
        // The tilt drops a long line's left end by half its width * sin 20: lift it clear of the line under the logo.
        float y = Math.min(logoY + logoHeight * .88f, maxY - half * .342f - g.fontHeight() * size / 2);
        g.pushPose();
        g.translate(x, y);
        g.rotate(-20);
        g.scale(size, size);
        g.drawCenteredText(text(), 0, -g.fontHeight() / 2, 0xFFFFFF00, true);
        g.popPose();
    }
}
