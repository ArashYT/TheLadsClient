package com.thelads.core.perf.speed;

import com.thelads.core.config.BoolOption;
import com.thelads.core.config.LabelOption;
import com.thelads.core.config.Option;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** "Lads Speed" as a whole: the master switch, its section in Performance and what the class cache has to know about it. */
public final class Speed {
    /** Option names in Performance. {@link #OPTION} is the master switch. */
    public static final String OPTION = "Lads Speed", NETWORK_OPTION = "Lads Speed network tweaks";
    /** {@code -Dlads.speed=false} turns everything off, {@code -Dlads.speed.<id>=true|false} one method. */
    public static final String PROPERTY = "lads.speed";
    static final String CREDIT = "Speed methods by vancevoj (Antimatter), rebuilt for Lads Client with permission.";
    static final String STANDS_DOWN = "Antimatter is installed: it runs its own versions, Lads Speed is off.";

    private Speed() {}

    /** The real Antimatter is installed: it runs its own versions and every Lads Speed method is off. */
    public static boolean antimatterPresent() { return SpeedFeature.antimatter(); }

    /** The Performance options, in page order. Every game version has them, so a save from any of them keeps the values. */
    public static List<Option> options() {
        List<Option> options = new ArrayList<>();
        options.add(new LabelOption("Lads Speed methods", () -> OPTION, true));
        options.add(new LabelOption("Lads Speed credit", () -> antimatterPresent() ? STANDS_DOWN : CREDIT, false));
        options.add(new SpeedOption(OPTION, true, "All speed methods below. Applies fully after a restart.", SpeedFeature::setMaster));
        options.add(new SpeedOption(NETWORK_OPTION, true,
            "Methods that change when the game sends something. Only on where the server's rules are known to allow it.", v -> SpeedGate.enabled = v));
        for (Map.Entry<String, String> group : SpeedFeature.GROUPS.entrySet()) {
            options.add(new LabelOption("Lads Speed: " + group.getValue(), group::getValue, true));
            for (SpeedFeature f : SpeedFeature.values()) {
                if (f.group.equals(group.getKey())) options.add(new SpeedOption(f.title, f.defaultOn, tooltip(f), f::setUser));
            }
        }
        return options;
    }

    private static String tooltip(SpeedFeature f) {
        return f.description + (f.network ? " Needs \"" + NETWORK_OPTION + "\"." : "") + " Applies after a restart. (" + f.id + ")";
    }

    /** Whether {@code option} is one of {@link #options()} and not shown: {@code supported} false (another game version), or Antimatter runs its own. */
    public static boolean hidden(Option option, boolean supported) {
        if (option instanceof SpeedOption) return !supported || antimatterPresent();
        return option instanceof LabelOption label && label.getName().startsWith(OPTION)
            && (!supported || antimatterPresent() && label.getName().startsWith(OPTION + ":"));
    }

    /**
     * The saved switches that decide which mixins apply, as one line for the class cache's gate file: ids that differ from their
     * default ("-ui.snappy,+mem.lazyModels"), "off" for the master switch, empty for the defaults.
     */
    public static String gateLine(Map<String, Boolean> saved) {
        if (!saved.getOrDefault(OPTION, true)) return "off";
        StringBuilder line = new StringBuilder();
        for (SpeedFeature f : SpeedFeature.values()) {
            boolean value = saved.getOrDefault(f.title, f.defaultOn);
            if (value != f.defaultOn) line.append(line.length() == 0 ? "" : ",").append(value ? '+' : '-').append(f.id);
        }
        return line.toString();
    }

    /** A switch no server may touch. Its value reaches {@code sink} on every change and load, not before: the saved one is read earlier. */
    public static final class SpeedOption extends BoolOption {
        private final String tooltip;
        private final java.util.function.Consumer<Boolean> sink;

        SpeedOption(String name, boolean def, String tooltip, java.util.function.Consumer<Boolean> sink) {
            super(name, def);
            this.tooltip = tooltip;
            this.sink = sink;
        }

        public String tooltip() { return tooltip; }

        @Override public void set(boolean value) { super.set(value); sink.accept(getOwn()); }
        @Override public void toggle() { super.toggle(); sink.accept(getOwn()); }
        @Override public void reset() { super.reset(); sink.accept(getOwn()); }
        @Override public void load(com.google.gson.JsonElement element) { super.load(element); sink.accept(getOwn()); }
        @Override public com.thelads.core.client.ladsapi.ServerControl serverControl() { return com.thelads.core.client.ladsapi.ServerControl.NEVER; }
    }
}
