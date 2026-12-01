package com.thelads.core.client.qa;

import static org.junit.jupiter.api.Assertions.*;

import com.thelads.core.config.ActionOption;
import com.thelads.core.config.BoolOption;
import com.thelads.core.config.ColorOption;
import com.thelads.core.config.DropdownOption;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.config.SliderOption;
import com.thelads.core.config.SoundOption;
import com.thelads.core.config.StringOption;
import com.thelads.core.config.TextOption;
import org.junit.jupiter.api.Test;

class FeatureSweepQaTest {
    private static void runToEnd() {
        for (int ticks = 0; ticks < 5000 && !FeatureSweepQa.tick(); ticks++) { /* until the sweep ends */ }
        assertFalse(FeatureSweepQa.running(), "sweep ended");
    }

    @Test void sweepsModulesAndPutsEveryValueBack() {
        Module good = new Module("QaSweepGood", "test");
        BoolOption flag = good.addOption(new BoolOption("Flag", true));
        SliderOption size = good.addOption(new SliderOption("Size", 70, 50, 200, 5));
        DropdownOption mode = good.addOption(new DropdownOption("Mode", 1, "A", "B", "C"));
        ColorOption tint = good.addOption(new ColorOption("Tint", true, 0x80123456));
        TextOption text = good.addOption(new TextOption("Text", "gg"));
        StringOption name = good.addOption(new StringOption("Name", "Lads"));
        SoundOption sound = good.addOption(new SoundOption("Sound"));
        good.addOption(new ActionOption("Do", "Do it"));
        int[] pressed = {0};
        good.addOption(new ActionOption("Press", "Press it")).setAction(() -> pressed[0]++);
        good.setEnabled(true);
        Module broken = new Module("QaSweepBroken", "test") {
            @Override public void onEnable() { throw new IllegalStateException("boom"); }
        };
        ModuleManager manager = ModuleManager.getInstance();
        manager.register(good);
        manager.register(broken);
        try {
            FeatureSweepQa.start("qasweep");
            runToEnd();
        } finally {
            // The manager is a shared singleton: leftover test modules would show up in other tests (ShareCodeTest payloads).
            manager.getModules().removeIf(m -> m == good || m == broken);
        }

        assertEquals(1, FeatureSweepQa.failed(), "only the module whose onEnable throws fails");
        assertTrue(FeatureSweepQa.passed() >= 9, "the good module, its seven swept options and its button pass");
        assertEquals(1, pressed[0], "the button was pressed once");
        assertTrue(good.isEnabledSetting());
        assertTrue(flag.getOwn());
        assertEquals(70.0, size.getOwnValue());
        assertEquals(1, mode.getOwnIndex());
        assertEquals(0x80123456, tint.getOwnColor());
        assertTrue(tint.save().getAsJsonObject().get("useGlobal").getAsBoolean());
        assertEquals("gg", text.getValue());
        assertEquals("Lads", name.get());
        assertFalse(sound.isSet());
        assertFalse(broken.isEnabledSetting());
    }

    @Test void gateRowsPassForEveryRiskyModule() {
        FeatureSweepQa.start("gate");
        runToEnd();
        assertEquals(0, FeatureSweepQa.failed());
        assertTrue(FeatureSweepQa.passed() > 0);
    }
}
