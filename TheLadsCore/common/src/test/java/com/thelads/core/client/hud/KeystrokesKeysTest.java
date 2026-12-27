package com.thelads.core.client.hud;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Every game version answers for the sneak and sprint keys of the keystrokes display (1.21.11 did not). */
class KeystrokesKeysTest {
    @Test
    void everyVersionKnowsSneakAndSprint() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("v1_21_11"))) root = root.getParent();
        assertTrue(root != null, "TheLadsCore folder not found");
        for (String version : List.of("v1_8_9", "v1_20_1", "v1_21_1", "v1_21_11", "v26_3", "v26_4")) {
            List<Path> bridges;
            try (Stream<Path> files = Files.walk(root.resolve(version).resolve("src/main/java"))) {
                bridges = files.filter(f -> f.getFileName().toString().matches("VanillaGameBridge\\d+\\.java")).toList();
            }
            assertTrue(!bridges.isEmpty(), version + " has no game bridge");
            for (Path bridge : bridges) {
                String source = Files.readString(bridge);
                assertTrue(source.contains("\"SNK\"") && source.contains("\"SPR\""), bridge + " misses SNK or SPR");
            }
        }
    }
}
