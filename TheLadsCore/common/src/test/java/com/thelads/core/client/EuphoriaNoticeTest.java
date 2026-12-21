package com.thelads.core.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EuphoriaNoticeTest {
    @Test
    void onlyAPlayerWithAComplementaryPackSeesTheMessages(@TempDir Path game) throws Exception {
        Path packs = game.resolve("shaderpacks");
        assertFalse(EuphoriaNotice.wanted(packs));
        Files.createDirectories(packs.resolve("_0EuphoriaPatches_ErrorShader"));
        Files.createFile(packs.resolve("BSL_v10.zip"));
        assertFalse(EuphoriaNotice.wanted(packs));
        Files.createFile(packs.resolve("ComplementaryUnbound_r5.4.zip"));
        assertTrue(EuphoriaNotice.wanted(packs));
    }
}
