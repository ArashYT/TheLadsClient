package com.thelads.core.perf;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AntimatterGuardTest {

    private static final class Fake implements AntimatterGuard.Slots {
        final boolean[] on, saved;

        Fake(boolean[] on, boolean[] saved) {
            this.on = on;
            this.saved = saved;
        }

        @Override public boolean get(int i) { return on[i]; }
        @Override public void set(int i, boolean value) { on[i] = value; }
        @Override public boolean saved(int i) { return saved[i]; }
    }

    @Test
    void notAllowedHoldsOnFeaturesOffAndRemembersThem() {
        Fake fake = new Fake(new boolean[] {true, false}, new boolean[] {true, false});
        boolean[] wanted = new boolean[2];
        AntimatterGuard.apply(false, fake, wanted);
        AntimatterGuard.apply(false, fake, wanted); // a second tick keeps what was remembered
        assertArrayEquals(new boolean[] {false, false}, fake.on);
        assertArrayEquals(new boolean[] {true, false}, wanted);
    }

    @Test
    void allowedRestoresOnlyWhatIsStillSavedOn() {
        Fake fake = new Fake(new boolean[] {true, true}, new boolean[] {true, true});
        boolean[] wanted = new boolean[2];
        AntimatterGuard.apply(false, fake, wanted);
        fake.saved[1] = false; // switched off in the mod's settings while held
        AntimatterGuard.apply(true, fake, wanted);
        assertArrayEquals(new boolean[] {true, false}, fake.on);
        assertArrayEquals(new boolean[] {false, false}, wanted);
    }

    @Test
    void aFeatureThePlayerHadOffStaysOff() {
        Fake fake = new Fake(new boolean[] {false}, new boolean[] {true});
        boolean[] wanted = new boolean[1];
        AntimatterGuard.apply(false, fake, wanted);
        AntimatterGuard.apply(true, fake, wanted);
        assertFalse(fake.on[0]);
    }
}
