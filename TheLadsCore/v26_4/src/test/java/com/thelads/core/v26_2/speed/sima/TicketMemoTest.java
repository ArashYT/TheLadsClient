package com.thelads.core.v26_2.speed.sima;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TicketMemoTest {
    @Test
    void emptyKnowsNothing() {
        assertFalse(new TicketMemo().has(0L, 0, 0L));
    }

    @Test
    void onlyTheSameTicketBeforeTheNextRemoval() {
        TicketMemo memo = new TicketMemo();
        memo.added(42L, 33, 7L);
        assertTrue(memo.has(42L, 33, 7L));
        assertFalse(memo.has(42L, 33, 8L));
        assertFalse(memo.has(42L, 34, 7L));
        assertFalse(memo.has(43L, 33, 7L));
    }

    @Test
    void neverClaimsATicketThatWasNotAdded() {
        TicketMemo memo = new TicketMemo();
        for (long chunk = -2000; chunk < 2000; chunk += 2) {
            memo.added(chunk, 33, 1L);
        }
        for (long chunk = -1999; chunk < 2000; chunk += 2) {
            assertFalse(memo.has(chunk, 33, 1L));
        }
    }
}
