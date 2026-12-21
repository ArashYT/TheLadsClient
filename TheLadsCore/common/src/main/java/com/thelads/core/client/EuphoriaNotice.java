package com.thelads.core.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Euphoria Patches is an add-on for the Complementary shader packs and comes with the client; the packs do not. Without one it
 * put a red "SHADER NOT FOUND" box over the title screen on every launch. Its on-screen messages are only wanted by a player who
 * has a Complementary pack; its log and the note it leaves in the shader pack list stay for everyone.
 */
public final class EuphoriaNotice {
    private EuphoriaNotice() {
    }

    public static boolean wanted(Path shaderpacks) {
        if (!Files.isDirectory(shaderpacks)) {
            return false;
        }
        try (Stream<Path> files = Files.list(shaderpacks)) {
            return files.anyMatch(file -> file.getFileName().toString().toLowerCase(Locale.ROOT).contains("complementary"));
        } catch (IOException unreadable) {
            return true;
        }
    }
}
