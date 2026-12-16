package com.thelads.core.modules;

import static org.junit.jupiter.api.Assertions.*;

import com.thelads.core.config.ModuleSupport;
import com.thelads.core.config.Option;
import java.util.List;
import org.junit.jupiter.api.Test;

class PerformanceManagerModuleTest {
    /** The page was unreachable while the module was registered as a wrapper around Sodium. */
    @Test void registersItsOwnPageWithOnlyTheOptionsThisVersionActsOn() {
        PerformanceManagerModule module = new PerformanceManagerModule();
        PerformanceManagerModule.register(PerformanceManagerModule.ASYNC_CHAT);
        assertTrue(ModuleSupport.isBuiltIn(PerformanceManagerModule.NAME));
        assertTrue(ModuleSupport.isSettingsOnly(PerformanceManagerModule.NAME));
        assertEquals(List.of("Aggressive Memory Cleaner", "Memory Guard", "Packet Flush Batching", "Connection Tuning", "Async Chat"),
            module.getOptions().stream().filter(o -> !module.hidden(o)).map(Option::getName).toList());
        PerformanceManagerModule.register(PerformanceManagerModule.PARALLAX_FIX);
        assertTrue(module.getOptions().stream().filter(o -> !module.hidden(o)).anyMatch(o -> o.getName().equals(PerformanceManagerModule.PARALLAX_FIX)));
    }
}
