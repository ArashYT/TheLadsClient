package com.thelads.core.client.qa;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.thelads.core.client.ClientTools;
import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.client.util.FileDialogs;
import com.thelads.core.config.ActionOption;
import com.thelads.core.config.BoolOption;
import com.thelads.core.config.ColorOption;
import com.thelads.core.config.DoubleOption;
import com.thelads.core.config.DropdownOption;
import com.thelads.core.config.IntTextOption;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.config.Option;
import com.thelads.core.config.ParticleReductionOption;
import com.thelads.core.config.SliderOption;
import com.thelads.core.config.SoundListOption;
import com.thelads.core.config.SoundOption;
import com.thelads.core.config.StringOption;
import com.thelads.core.config.TextOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * QA only, the same on every version (the probes' "sweep [filter]" script step): every module is turned on, each of its options is
 * changed and read back, then everything is put back as it was, with a few ticks in between so the renderers read the new values.
 * A second phase checks the Anti-Ban gate: every risky module must be blocked on an unknown server and on Hypixel (Fullbright is
 * allowed there by Hypixel's published rules) and free in singleplayer. Singleplayer or menus only: it refuses to start on a server.
 * Filter: "all" or empty = modules and gate, "gate" = gate only, anything else = modules whose name contains it (case-insensitive).
 * Buttons (ActionOption) are pressed: a file dialog answers at once (a QA picture, a temp folder, or cancel), a screen they open is
 * named and closed, and "Lads qa sweep ACTION <row>: <effect>" says what changed (screen, dialog, options, label, clipboard, stopwatch).
 * Skip list: LADS_QA_SWEEP_SKIP or -Dlads.qa.sweepskip, comma separated module names (default DiscordRpc).
 * Lines "Lads qa sweep PASS|FAIL|SKIP|BLOCKED <row>", ending with "Lads qa sweep END: N passed, M failed, S skipped, B blocked".
 */
public final class FeatureSweepQa {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final String PREFIX = "Lads qa sweep ";
    private static final String DEFAULT_SKIP = "DiscordRpc";
    private static final int ENABLE_TICKS = 3, MUTATE_TICKS = 1, MAX_CHOICES = 8;
    private static final String UNKNOWN_SERVER = "unknown-qa.example", HYPIXEL_SERVER = "mc.hypixel.net";

    private static final class Step {
        final String row;
        final int after;
        final Runnable action;

        Step(String row, int after, Runnable action) {
            this.row = row;
            this.after = after;
            this.action = action;
        }
    }

    private static final class Snap {
        final boolean enabled;
        final List<Option> options;
        final List<JsonElement> values = new ArrayList<>();

        Snap(Module module) {
            enabled = module.isEnabledSetting();
            options = new ArrayList<>();
            for (Option option : module.getOptions()) {
                if (mutations(option) == null) continue; // not swept: left alone
                options.add(option);
                JsonElement value = option.save();
                values.add(value == null ? JsonNull.INSTANCE : value.deepCopy());
            }
        }
    }

    private static final Deque<Step> QUEUE = new ArrayDeque<>();
    private static final Map<Module, Snap> SNAPS = new LinkedHashMap<>();
    private static final Set<String> FAILED_ROWS = new HashSet<>();
    private static boolean running, gateSaved, savedOverride;
    private static String savedAddress;
    private static java.nio.file.Path qaPicture, qaFolder;
    /** Each version's probe sets these before a sweep (the button pass): the open screen's class, closing it, the clipboard text. */
    public static volatile Supplier<String> screenName = () -> null, clipboard = () -> null;
    public static volatile Runnable closeScreen = () -> {};
    private static int wait, passed, failed, skipped, blocked;

    private FeatureSweepQa() {}

    public static boolean running() { return running; }

    public static int passed() { return passed; }

    public static int failed() { return failed; }

    /** Begins a sweep; throws when connected to a server that is not this PC, the local network or ours. */
    public static void start(String filter) {
        LadsGameBridge game = LadsGameBridge.get();
        String address = game.getServerAddress();
        if (game.isIngame() && !"Singleplayer".equalsIgnoreCase(address) && !HypixelSafetyManager.isOwnOrLocal(address))
            throw new IllegalStateException("sweep refuses to run connected to " + address + " (singleplayer QA only)");
        if (running) finish();
        QUEUE.clear();
        SNAPS.clear();
        FAILED_ROWS.clear();
        wait = passed = failed = skipped = blocked = 0;
        String f = filter == null ? "" : filter.trim();
        boolean all = f.isEmpty() || f.equalsIgnoreCase("all");
        boolean gateOnly = f.equalsIgnoreCase("gate");
        if (!gateOnly) {
            Set<String> skip = skipList();
            String needle = f.toLowerCase(Locale.ROOT);
            for (Module module : new ArrayList<>(ModuleManager.getInstance().getModules())) {
                String name = module.getName();
                if (!all && !name.toLowerCase(Locale.ROOT).contains(needle)) continue;
                if (skip.contains(name.toLowerCase(Locale.ROOT))) {
                    skipped++;
                    LOGGER.info(PREFIX + "SKIP {}: skip list", name);
                    continue;
                }
                SNAPS.put(module, new Snap(module));
                QUEUE.addLast(new Step(name, 0, () -> beginModule(module)));
            }
        }
        if (all || gateOnly) queueGate();
        running = true;
        LOGGER.info(PREFIX + "BEGIN: filter '{}', {} modules", f, SNAPS.size());
    }

    /** Each client tick; true once the sweep has ended (or none is running). */
    public static boolean tick() {
        if (!running) return true;
        if (wait > 0) { wait--; return false; }
        Step step = QUEUE.pollFirst();
        if (step == null) { finish(); return true; }
        try {
            step.action.run();
        } catch (Throwable t) {
            fail(step.row, String.valueOf(t));
        }
        wait = step.after;
        return false;
    }

    private static Set<String> skipList() {
        String raw = System.getenv("LADS_QA_SWEEP_SKIP");
        if (raw == null) raw = System.getProperty("lads.qa.sweepskip");
        if (raw == null) raw = DEFAULT_SKIP;
        Set<String> names = new HashSet<>();
        for (String name : raw.split(",")) if (!name.trim().isEmpty()) names.add(name.trim().toLowerCase(Locale.ROOT));
        return names;
    }

    private static void finish() {
        running = false;
        QUEUE.clear();
        restoreGate();
        for (Map.Entry<Module, Snap> e : SNAPS.entrySet()) restore(e.getKey(), e.getValue());
        SNAPS.clear();
        LOGGER.info(PREFIX + "END: {} passed, {} failed, {} skipped, {} blocked", passed, failed, skipped, blocked);
    }

    /** Puts the module and every option back to what the sweep found; never throws. */
    private static void restore(Module module, Snap snap) {
        for (int i = 0; i < snap.options.size(); i++) {
            try { snap.options.get(i).load(snap.values.get(i)); } catch (Throwable ignored) {}
        }
        try { module.setEnabled(snap.enabled); } catch (Throwable ignored) {}
    }

    private static void insertFirst(List<Step> steps) {
        for (int i = steps.size() - 1; i >= 0; i--) QUEUE.addFirst(steps.get(i));
    }

    private static void pass(String row) {
        if (FAILED_ROWS.contains(row)) return;
        passed++;
        LOGGER.info(PREFIX + "PASS {}", row);
    }

    private static void fail(String row, String reason) {
        if (FAILED_ROWS.add(row)) failed++;
        LOGGER.error(PREFIX + "FAIL {}: {}", row, reason);
    }

    private static void skip(String row, String why) {
        skipped++;
        LOGGER.info(PREFIX + "SKIP {}: {}", row, why);
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    // ---- modules and options ---------------------------------------------------------------------------------------

    private static void beginModule(Module module) {
        String row = module.getName();
        if (module.isBlockedByServer()) {
            blocked++;
            LOGGER.info(PREFIX + "BLOCKED {}", row);
            return;
        }
        Snap snap = SNAPS.get(module);
        List<Step> steps = new ArrayList<>();
        if (snap.enabled) steps.add(new Step(row, MUTATE_TICKS, () -> module.setEnabled(false)));
        steps.add(new Step(row, ENABLE_TICKS, () -> module.setEnabled(true)));
        steps.add(new Step(row, 0, () -> require(module.isEnabledSetting(), "still off after setEnabled(true)")));
        for (Option option : new ArrayList<>(module.getOptions())) optionSteps(module, option, steps);
        steps.add(new Step(row, MUTATE_TICKS, () -> restore(module, snap)));
        steps.add(new Step(row, 0, () -> {
            require(module.isEnabledSetting() == snap.enabled, "enabled is " + module.isEnabledSetting() + ", was " + snap.enabled);
            pass(row);
        }));
        insertFirst(steps);
    }

    private static void optionSteps(Module module, Option option, List<Step> steps) {
        String row = module.getName() + "/" + option.getName();
        if (option instanceof ActionOption) {
            actionSteps(module, (ActionOption) option, row, steps);
            return;
        }
        List<Runnable> mutations = mutations(option);
        if (mutations == null) {
            steps.add(new Step(row, 0, () -> skip(row, option.getClass().getSimpleName())));
            return;
        }
        if (mutations.isEmpty()) {
            steps.add(new Step(row, 0, () -> skip(row, option.getClass().getSimpleName() + " with nothing to change")));
            return;
        }
        JsonElement[] original = new JsonElement[1];
        steps.add(new Step(row, 0, () -> original[0] = option.save().deepCopy()));
        for (Runnable mutation : mutations) steps.add(new Step(row, MUTATE_TICKS, mutation));
        steps.add(new Step(row, MUTATE_TICKS, () -> {
            require(original[0] != null, "no original value was read");
            option.load(original[0]);
            JsonElement now = option.save();
            require(original[0].equals(now), "after load(original) save() is " + now + ", was " + original[0]);
            pass(row);
        }));
    }

    /** Presses the button, then reports what it did; a screen it opened is closed again. Values it changed are put back by restore. */
    private static void actionSteps(Module module, ActionOption action, String row, List<Step> steps) {
        if (!action.isAvailable()) {
            steps.add(new Step(row, 0, () -> skip(row, "ActionOption with no action on this version")));
            return;
        }
        String[] before = new String[5];
        List<String> asked = new ArrayList<>();
        steps.add(new Step(row, ENABLE_TICKS, () -> {
            before[0] = screenName.get();
            before[1] = values(module);
            before[2] = action.getLabel();
            before[3] = clipboard.get();
            before[4] = ClientTools.STOPWATCH.running() + "/" + ClientTools.STOPWATCH.millis();
            FileDialogs.qaAnswer = (title, folder) -> {
                asked.add(title);
                return folder ? qaFolder() : title.toLowerCase(Locale.ROOT).contains("picture") ? qaPicture() : null;
            };
            try { action.run(); } finally { FileDialogs.qaAnswer = null; }
        }));
        steps.add(new Step(row, MUTATE_TICKS, () -> {
            List<String> effects = new ArrayList<>();
            String screen = screenName.get();
            if (!Objects.equals(screen, before[0])) {
                effects.add("opened " + screen);
                closeScreen.run();
            }
            for (String title : asked) effects.add("file dialog '" + title + "'");
            if (!values(module).equals(before[1])) effects.add("options changed");
            if (!action.getLabel().equals(before[2])) effects.add("label '" + before[2] + "' -> '" + action.getLabel() + "'");
            String clip = clipboard.get();
            if (!Objects.equals(clip, before[3])) effects.add("clipboard '" + clip + "'");
            String watch = ClientTools.STOPWATCH.running() + "/" + ClientTools.STOPWATCH.millis();
            if (!before[4].split("/")[0].equals(watch.split("/")[0]) || Long.parseLong(watch.split("/")[1]) < Long.parseLong(before[4].split("/")[1]))
                effects.add("stopwatch " + before[4] + " -> " + watch);
            LOGGER.info(PREFIX + "ACTION {}: {}", row, effects.isEmpty() ? "ran, nothing outside changed" : String.join(", ", effects));
            pass(row);
        }));
        steps.add(new Step(row, MUTATE_TICKS, () -> require(Objects.equals(screenName.get(), before[0]), "screen " + screenName.get() + " still open")));
    }

    private static String values(Module module) {
        StringBuilder out = new StringBuilder();
        for (Option option : module.getOptions()) {
            JsonElement value = option.save();
            out.append(option.getName()).append('=').append(value).append(';');
        }
        return out.toString();
    }

    private static java.nio.file.Path qaPicture() {
        try {
            if (qaPicture == null || !java.nio.file.Files.isRegularFile(qaPicture)) {
                java.nio.file.Path file = java.nio.file.Files.createTempFile("lads-qa-sweep", ".png");
                java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                for (int i = 0; i < 16; i++) image.setRGB(i, i, 0xFFFF0000);
                javax.imageio.ImageIO.write(image, "png", file.toFile());
                qaPicture = file;
            }
            return qaPicture;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("QA picture: " + e);
        }
    }

    private static java.nio.file.Path qaFolder() {
        try {
            if (qaFolder == null || !java.nio.file.Files.isDirectory(qaFolder)) qaFolder = java.nio.file.Files.createTempDirectory("lads-qa-sweep");
            return qaFolder;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("QA folder: " + e);
        }
    }

    /** Null = this option type is not swept; empty = nothing to change on this one. Each mutation sets the value and checks it reads back. */
    private static List<Runnable> mutations(Option option) {
        List<Runnable> list = new ArrayList<>();
        if (option instanceof BoolOption) { // player actions too: a per-action switch
            BoolOption b = (BoolOption) option;
            list.add(() -> {
                boolean next = !b.getOwn();
                b.set(next);
                require(b.getOwn() == next && b.save().getAsBoolean() == next, "flip to " + next + " did not stick");
            });
        } else if (option instanceof SliderOption) {
            SliderOption s = (SliderOption) option;
            for (double target : new double[] {s.getMax(), s.getMin()}) {
                list.add(() -> {
                    s.setValue(target);
                    double v = s.getOwnValue();
                    require(Math.abs(v - target) <= s.getStep() / 2 + 1e-9, "set " + target + " reads " + v);
                    require(Math.abs(s.save().getAsDouble() - v) < 1e-9, "save() " + s.save() + " is not " + v);
                });
            }
        } else if (option instanceof DropdownOption) {
            DropdownOption d = (DropdownOption) option;
            for (int i = 0; i < Math.min(d.getChoices().length, MAX_CHOICES); i++) {
                int index = i;
                list.add(() -> {
                    d.setIndex(index);
                    // Most dropdowns save the index; some (Panorama Version) save the choice's name so it survives list changes.
                    JsonElement saved = d.save();
                    boolean savedOk = saved.isJsonPrimitive() && (saved.getAsJsonPrimitive().isNumber()
                            ? saved.getAsInt() == index : saved.getAsString().equals(d.getChoices()[index]));
                    require(d.getOwnIndex() == index && savedOk, "choice " + index + " did not stick (save() " + saved + ")");
                });
            }
        } else if (option instanceof ColorOption) {
            ColorOption c = (ColorOption) option;
            list.add(() -> {
                boolean wasGlobal = c.save().getAsJsonObject().get("useGlobal").getAsBoolean();
                int next = c.getOwnColor() ^ 0x00FFFFFF;
                c.setColor(next);
                c.setUseGlobal(!wasGlobal);
                JsonObject saved = c.save().getAsJsonObject();
                require(c.getOwnColor() == next && saved.get("color").getAsInt() == next, "color " + next + " did not stick");
                require(saved.get("useGlobal").getAsBoolean() == !wasGlobal, "useGlobal flip did not stick");
            });
        } else if (option instanceof DoubleOption) {
            DoubleOption d = (DoubleOption) option;
            for (double target : new double[] {d.getMax(), d.getMin()}) {
                list.add(() -> {
                    d.set(target);
                    require(d.get() == target && d.save().getAsJsonObject().get("value").getAsDouble() == target, "set " + target + " reads " + d.get());
                });
            }
        } else if (option instanceof IntTextOption) {
            IntTextOption t = (IntTextOption) option;
            for (int target : new int[] {t.getMax(), t.getMin()}) {
                list.add(() -> {
                    t.setValue(Integer.toString(target));
                    require(t.get() == target && t.save().getAsInt() == target, "set " + target + " reads " + t.get());
                });
            }
        } else if (option instanceof ParticleReductionOption) {
            ParticleReductionOption p = (ParticleReductionOption) option;
            list.add(() -> {
                List<String> ids = p.ids();
                String id = ids.isEmpty() ? "qa_sweep" : ids.get(0);
                int target = p.color ? 0xFF123456 : (p.vanilla == p.min ? p.max : p.min);
                if (target == p.vanilla) return;
                p.set(id, target);
                require(p.value(id) == target, id + " set to " + target + " reads " + p.value(id));
                require(p.save().getAsJsonObject().has(ParticleReductionOption.normalise(id)), "save() lacks " + id);
            });
        } else if (option instanceof TextOption) {
            TextOption t = (TextOption) option;
            list.add(() -> {
                String next = t.getValue() + " qa";
                t.setValue(next);
                require(t.getValue().equals(next) && t.save().getAsString().equals(next), "text " + next + " did not stick");
            });
        } else if (option instanceof StringOption) {
            StringOption s = (StringOption) option;
            list.add(() -> {
                String next = s.get() + " qa";
                s.set(next);
                require(s.get().equals(next) && s.save().getAsJsonObject().get("value").getAsString().equals(next), "string " + next + " did not stick");
            });
        } else if (option instanceof SoundOption) {
            SoundOption s = (SoundOption) option;
            list.add(() -> {
                String next = s.isSet() ? "" : "lads-qa-sweep.ogg"; // a name only; restored before any event could play it
                s.set(next);
                require(s.get().equals(next) && s.save().getAsString().equals(next), "sound " + next + " did not stick");
            });
        } else if (option instanceof SoundListOption) { // Combo Sounds' after-Combo-5 list and the library's favourites
            SoundListOption l = (SoundListOption) option;
            list.add(() -> {
                int size = l.size();
                l.add("lads-qa-sweep.ogg");
                require(l.size() == size + 1 && l.save().getAsJsonArray().size() == size + 1, "added sound did not stick");
            });
        } else if (option instanceof ActionOption) {
            return null; // buttons: pressed by actionSteps
        } else { // any other value (Combo Sounds' sets, crosshair profiles): saved, loaded back, and it must read the same
            list.add(() -> {
                JsonElement value = option.save();
                require(value != null, "save() is null");
                option.load(value.deepCopy());
                require(value.equals(option.save()), "after load(save()) save() is " + option.save() + ", was " + value);
            });
        }
        return list;
    }

    // ---- Anti-Ban gate ----------------------------------------------------------------------------------------------

    private static void queueGate() {
        QUEUE.addLast(new Step("gate", 0, () -> {
            savedOverride = HypixelSafetyManager.qaOverride;
            savedAddress = HypixelSafetyManager.qaAddress;
            gateSaved = true;
            HypixelSafetyManager.qaOverride = false;
        }));
        QUEUE.addLast(new Step("gate", 0, () -> {
            for (Module module : new ArrayList<>(ModuleManager.getInstance().getModules())) {
                String name = module.getName();
                if (HypixelSafetyManager.isRiskyModule(name)) gateRows(name);
            }
        }));
        QUEUE.addLast(new Step("gate", 0, FeatureSweepQa::restoreGate));
    }

    private static void gateRows(String name) {
        gateRow("gate/" + name + "/unknown", name, UNKNOWN_SERVER, false);
        gateRow("gate/" + name + "/hypixel", name, HYPIXEL_SERVER, HypixelSafetyManager.isFullbrightModule(name)); // Hypixel's rules allow Fullbright
        gateRow("gate/" + name + "/sp", name, null, true);
    }

    private static void gateRow(String row, String name, String address, boolean expectFree) {
        try {
            HypixelSafetyManager.qaAddress = address;
            HypixelSafetyManager.Block block = HypixelSafetyManager.blockOf(name);
            if ((block == HypixelSafetyManager.Block.NONE) != expectFree)
                fail(row, "blockOf is " + block + ", expected " + (expectFree ? "NONE" : "a block"));
            else pass(row);
        } catch (Throwable t) {
            fail(row, String.valueOf(t));
        } finally {
            HypixelSafetyManager.qaAddress = savedAddress;
        }
    }

    private static void restoreGate() {
        if (!gateSaved) return;
        gateSaved = false;
        HypixelSafetyManager.qaOverride = savedOverride;
        HypixelSafetyManager.qaAddress = savedAddress;
    }
}
