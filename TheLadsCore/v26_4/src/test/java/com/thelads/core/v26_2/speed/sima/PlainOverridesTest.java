package com.thelads.core.v26_2.speed.sima;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PlainOverridesTest {
    static class Base {
        protected int size(String of) {
            return of.length();
        }
    }

    static class Plain extends Base {
        int size(Integer other) {
            return other;
        }
    }

    static class Changed extends Plain {
        @Override
        protected int size(String of) {
            return 0;
        }
    }

    static class BelowChanged extends Changed {
    }

    @Test
    void findsAnOverrideAnywhereBelowTheOwner() {
        assertTrue(PlainOverrides.inherits(Base.class, Base.class, "size", String.class));
        assertTrue(PlainOverrides.inherits(Plain.class, Base.class, "size", String.class));
        assertFalse(PlainOverrides.inherits(Changed.class, Base.class, "size", String.class));
        assertFalse(PlainOverrides.inherits(BelowChanged.class, Base.class, "size", String.class));
    }

    @Test
    void aMissingMethodCountsAsChanged() {
        assertFalse(PlainOverrides.inherits(Plain.class, Base.class, "length", String.class));
    }
}
