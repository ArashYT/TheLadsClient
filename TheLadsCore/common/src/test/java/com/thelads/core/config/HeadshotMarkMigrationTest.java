package com.thelads.core.config;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class HeadshotMarkMigrationTest {
    @Test void theSavedKillMarkChoiceCarriesOver() {
        JsonObject modules = JsonParser.parseString("{\"KillBanner\":{\"options\":{\"Kill Mark\":false}}}").getAsJsonObject();
        ConfigManager.migrateHeadshotMark(modules);
        JsonObject options = modules.getAsJsonObject("KillBanner").getAsJsonObject("options");
        assertFalse(options.get("Headshot Mark").getAsBoolean());
        assertFalse(options.has("Kill Mark"));
    }
}
