package com.thelads.core.modules;

import com.google.gson.JsonElement;
import com.thelads.core.client.killbanner.KillBannerStyle;
import com.thelads.core.client.killbanner.KillDetector;
import com.thelads.core.config.ColorOption;
import com.thelads.core.config.DropdownOption;
import com.thelads.core.config.IntTextOption;
import com.thelads.core.config.SliderOption;
import com.thelads.core.config.Module;
import com.thelads.core.config.BoolOption;
import com.thelads.core.config.Option;
import com.thelads.core.config.PackProfile;
import com.thelads.core.config.SoundOption;
import com.thelads.core.config.TextOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Supplier;

public class KillBannerModule extends Module {
    public static final int BASE = 0, REAVER = 1, ROGUE = 2, CUSTOM = 3;
    public static final int RANDOM_OFF = 0, RANDOM_VARIANT = 1, RANDOM_SKIN = 2, RANDOM_CHOSEN = 3, RANDOM_PER_LIFE = 4, RANDOM_PER_LIFE_CHOSEN = 5;

    /** For other mods: the id of the skin every kill uses right now (an item's skin), or null for the player's own choice. */
    public static volatile Supplier<String> overrideSkinId = () -> null;

    private static Pick override() {
        try {
            KillBannerStyle style = KillBannerStyle.byId(overrideSkinId.get());
            return style == null ? null : new Pick(style, 0, style);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String[] createStyleChoices() {
        KillBannerStyle[] styles = KillBannerStyle.listed();
        String[] choices = new String[styles.length + 1];
        choices[0] = "Base";
        choices[1] = "Reaver";
        choices[2] = "Rogue";
        choices[3] = "Custom";
        for (int i = 3; i < styles.length; i++) {
            choices[i + 1] = styles[i].displayName;
        }
        return choices;
    }

    private static String[] createCustomChoices() {
        KillBannerStyle[] styles = KillBannerStyle.listed();
        String[] choices = new String[styles.length];
        choices[0] = "Base";
        choices[1] = "Reaver";
        choices[2] = "Rogue";
        for (int i = 3; i < styles.length; i++) {
            choices[i] = styles[i].displayName;
        }
        return choices;
    }

    /**
     * A skin pick, saved as its index. One past the list's end is a skin that was taken out again (the VALORANT Mobile
     * sets, which were last): it loads as the DEFAULT skin, where DropdownOption would wrap it round to some other one.
     */
    private static final class SkinOption extends DropdownOption {
        SkinOption(String name, int defaultIndex, String[] choices) {
            super(name, defaultIndex, choices);
        }

        @Override
        public void load(JsonElement element) {
            if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()
                    && element.getAsInt() >= getChoices().length) setIndex(BASE);
            else super.load(element);
        }
    }

    public static final int HEADSHOTS_HEAD_HITS = 0, HEADSHOTS_EVERY_KILL = 1;
    public final DropdownOption bannerStyle = new SkinOption("Style", REAVER, createStyleChoices());
    public final DropdownOption reaverVariant = new DropdownOption("Reaver Variant", 1, "Base", "Red", "Black", "White");
    public final DropdownOption rogueVariant = new DropdownOption("Rogue Variant", 0, "Base", "Green", "Red", "Blue");
    /** Custom: the banner of one skin with the sound of another. */
    public final DropdownOption customVisual = new SkinOption("Custom Banner", REAVER, createCustomChoices());
    public final DropdownOption customSound = new SkinOption("Custom Sound", ROGUE, createCustomChoices());
    /** Custom: the player's own uploaded sounds instead of a skin's (a separate switch, so Custom Sound's saved index never moves). */
    public final BoolOption ownSounds = new BoolOption("Your Sounds", false);
    /** Your sounds, one per kill of a streak (aces: Kill 5); an empty slot plays the plain chime. */
    public final SoundOption[] killSounds = new SoundOption[5];
    public final DropdownOption randomize = new DropdownOption("Randomize", RANDOM_OFF, "Off", "Variant", "Skin and variant", "Chosen", "Per life", "Per life (Chosen)");
    /** The Chosen randomizer's pool: "reaver:0,rogue:3,..." (skin id and variant index). */
    public final TextOption randomPool = new TextOption("Random Pool", "reaver:0,reaver:1,reaver:2,reaver:3,rogue:0,rogue:1,rogue:2,rogue:3");
    public final TextOption skinVariants = new TextOption("Skin Variants", "");
    public final BoolOption players = new BoolOption("Players", true);
    public final BoolOption mobs = new BoolOption("Mobs", true);
    public final BoolOption bosses = new BoolOption("Bosses", true);
    /** Off: a player you hit who dies counts only as your kill, not when someone else finished them (KillDetector). */
    public final BoolOption assistBanners = new BoolOption("Assists give banners", false);
    /** Headshots: "Head hits" (an arrow in the head that kills, or the crosshair on the head at the last hit) or every kill. */
    public final DropdownOption headshots = new DropdownOption("Headshots", HEADSHOTS_HEAD_HITS, "Head hits", "Every kill");
    /** The HEADSHOT banner on a headshot kill: the skin's box under the banner (a new name, so it starts on for everyone). */
    public final BoolOption headshotBanner = new BoolOption("Headshot Banner", true);
    /** On a headshot kill: the red mark on the emblem's head and its red strobe as the kill lands. */
    public final BoolOption killMark = new BoolOption("Headshot Mark", true);
    public final ColorOption textColor = new ColorOption("Text Color", false, 0xFFFF0000); // the Base style's label
    public final BoolOption sound = new BoolOption("Sound", true);
    public final SliderOption volume = new SliderOption("Volume", .6, 0, 1, .05);
    public final SliderOption duration = new SliderOption("Duration", 2, 1, 5, .25);
    public final SliderOption size = new SliderOption("Size", 100, 50, 150, 10);
    /** Seconds without a kill before the streak starts again at 1 (1.7.1 and older: a fixed 8 seconds, not a setting). */
    public final IntTextOption streakReset = new IntTextOption("Streak Reset (seconds)", 45, 1, 600);
    /** The streak never runs out: only your death, a new world or leaving the server starts it again. */
    public final BoolOption unlimitedStreak = new BoolOption("Unlimited Streak", false);
    private final Random random = new Random();
    private Pick last;
    private Pick lifePick;
    private KillBannerStyle lastLifeStyle;
    private Pick lastLifePick;
    private long lastKillAt = Long.MIN_VALUE;
    /** A pack's skin (PackProfile): a random one, kept until you die or this long passes without a hit, then another. */
    public static final long PACK_SKIN_IDLE_NANOS = 5 * 60 * 1_000_000_000L;
    private Pick packPick;
    private long packSince;
    private long deadSeen = Long.MIN_VALUE;
    /** death() comes every tick while dead, and again for the death message: calls closer than this are one death. */
    private static final long SAME_DEATH_NANOS = 2_000_000_000L;

    /**
     * What one kill shows and plays: {@code style} null is the Base banner, {@code soundStyle} null the plain chime;
     * {@code ownSounds}: the player's uploaded Kill 1-5 sounds instead.
     */
    public record Pick(KillBannerStyle style, int variant, KillBannerStyle soundStyle, boolean ownSounds) {
        public Pick(KillBannerStyle style, int variant, KillBannerStyle soundStyle) { this(style, variant, soundStyle, false); }
    }

    public KillBannerModule() {
        super("KillBanner", "Valorant kill banners with animations, rings, pips and sounds, the moment you kill a player, mob or boss.");
        addOption(bannerStyle);
        addOption(reaverVariant);
        addOption(rogueVariant);
        addOption(customVisual);
        addOption(customSound);
        addOption(ownSounds);
        addOption(randomize);
        addOption(randomPool);
        addOption(skinVariants);
        addOption(players);
        addOption(mobs);
        addOption(bosses);
        addOption(assistBanners);
        addOption(headshots);
        addOption(headshotBanner);
        addOption(killMark);
        addOption(textColor);
        addOption(sound);
        addOption(volume);
        addOption(duration);
        addOption(size);
        addOption(streakReset);
        addOption(unlimitedStreak);
        for (int i = 0; i < killSounds.length; i++) killSounds[i] = addOption(new SoundOption("Kill " + (i + 1)));
        setEnabled(true);
    }

    /** How long a streak waits for its next kill, in nanoseconds; negative: forever (Unlimited Streak). */
    public long streakWindow() {
        return unlimitedStreak.get() ? -1 : streakReset.get() * 1_000_000_000L;
    }

    /** Options the Kill Banner picker draws itself, so the settings list leaves them out (Text Color: only the old Base label used it). */
    public boolean pickerOption(Option option) {
        return option == bannerStyle || option == reaverVariant || option == rogueVariant || option == customVisual
            || option == customSound || option == randomize || option == randomPool || option == skinVariants
            || option == players || option == mobs || option == bosses || option == textColor
            || option == ownSounds || option instanceof SoundOption;
    }

    public boolean counts(KillDetector.Kind kind) {
        return switch (kind) {
            case PLAYER -> players.get();
            case MOB -> mobs.get();
            case BOSS -> bosses.get();
        };
    }

    public static KillBannerStyle skin(int index) {
        if (index == BASE) return KillBannerStyle.DEFAULT;
        if (index == REAVER) return KillBannerStyle.REAVER;
        if (index == ROGUE) return KillBannerStyle.ROGUE;
        if (index == CUSTOM) return null;
        KillBannerStyle[] all = KillBannerStyle.values();
        int styleIdx = index - 1;
        return styleIdx >= 0 && styleIdx < all.length ? all[styleIdx] : KillBannerStyle.DEFAULT;
    }

    public static KillBannerStyle visualOrSoundSkin(int index) {
        KillBannerStyle[] all = KillBannerStyle.values();
        return index >= 0 && index < all.length ? all[index] : KillBannerStyle.DEFAULT;
    }

    public static int styleIndexOf(KillBannerStyle style) {
        if (style == KillBannerStyle.DEFAULT) return BASE;
        if (style == KillBannerStyle.REAVER) return REAVER;
        if (style == KillBannerStyle.ROGUE) return ROGUE;
        KillBannerStyle[] all = KillBannerStyle.listed();
        for (int i = 3; i < all.length; i++) {
            if (all[i] == style) return i + 1;
        }
        return BASE;
    }

    public DropdownOption variantOf(KillBannerStyle style) {
        return style == KillBannerStyle.ROGUE ? rogueVariant : reaverVariant;
    }

    /** The other skins' variants, read from Skin Variants each time (a reset or a loaded config changes it). */
    private Map<KillBannerStyle, Integer> variants() {
        Map<KillBannerStyle, Integer> variants = new EnumMap<>(KillBannerStyle.class);
        for (String entry : skinVariants.getValue().split(",")) {
            int colon = entry.indexOf(':');
            KillBannerStyle s = colon > 0 ? KillBannerStyle.byId(entry.substring(0, colon)) : null;
            if (s == null) continue;
            try {
                variants.put(s, Math.max(0, Math.min(s.variantNames.length - 1, Integer.parseInt(entry.substring(colon + 1).trim()))));
            } catch (NumberFormatException ignored) {}
        }
        return variants;
    }

    public int getVariant(KillBannerStyle style) {
        if (style == null) return 0;
        if (style == KillBannerStyle.REAVER) return reaverVariant.getIndex();
        if (style == KillBannerStyle.ROGUE) return rogueVariant.getIndex();
        return variants().getOrDefault(style, 0);
    }

    public void setVariant(KillBannerStyle style, int v) {
        if (style == null) return;
        if (style == KillBannerStyle.REAVER) reaverVariant.setIndex(v);
        else if (style == KillBannerStyle.ROGUE) rogueVariant.setIndex(v);
        else {
            Map<KillBannerStyle, Integer> variants = variants();
            variants.put(style, v);
            List<String> list = new ArrayList<>();
            for (Map.Entry<KillBannerStyle, Integer> e : variants.entrySet()) list.add(e.getKey().id + ":" + e.getValue());
            skinVariants.setValue(String.join(",", list));
        }
    }

    /** The pack picks the skin and variant itself: the saved choices are ignored and the menu does not offer them. */
    public boolean packRotates() {
        return PackProfile.active();
    }

    /** You hit something: the pack skin's idle wait starts over. */
    public void hit(long now) {
        if (!packRotates()) return;
        packSkin(now); // a wait that already ran out changes the skin first
        packSince = now;
    }

    Pick packSkin(long now) {
        if (packPick != null && now - packSince < PACK_SKIN_IDLE_NANOS) return packPick;
        List<Pick> pool = new ArrayList<>();
        for (KillBannerStyle style : KillBannerStyle.shown()) {
            if (packPick != null && style == packPick.style()) continue;
            for (int v = 0; v < style.variantNames.length; v++) pool.add(new Pick(style, v, style));
        }
        packPick = pool.get(random.nextInt(pool.size()));
        packSince = now;
        System.out.println("[Lads] pack kill banner skin: " + packPick.style().id + " variant " + packPick.variant());
        return packPick;
    }

    /** The banner as set, without randomizing. */
    public Pick chosen() {
        Pick override = override();
        if (override != null) return override;
        if (packRotates()) return packSkin(System.nanoTime());
        int index = bannerStyle.getIndex();
        KillBannerStyle style = index == CUSTOM ? visualOrSoundSkin(customVisual.getIndex()) : skin(index);
        KillBannerStyle soundStyle = index == CUSTOM ? visualOrSoundSkin(customSound.getIndex()) : style;
        Pick pick = pick(style, getVariant(style), soundStyle);
        return index == CUSTOM && ownSounds.get() ? new Pick(pick.style(), pick.variant(), null, true) : pick;
    }

    /** A pick with a skin folded into another (an older saved choice) resolved to that skin and the matching variant. */
    public static Pick pick(KillBannerStyle style, int variant, KillBannerStyle soundStyle) {
        if (style != null && style.mergedInto() != null) {
            variant += style.variantOffset();
            if (soundStyle == style) soundStyle = style.mergedInto();
            style = style.mergedInto();
        }
        if (soundStyle != null && soundStyle.mergedInto() != null) soundStyle = soundStyle.mergedInto();
        return new Pick(style, variant, soundStyle);
    }

    /** The local player died: ends the current life and its skin pick. */
    public void death() {
        death(System.nanoTime());
    }

    public void death(long now) {
        resetStreak();
        if (!packRotates()) return;
        if (deadSeen == Long.MIN_VALUE || now - deadSeen > SAME_DEATH_NANOS) {
            packSince = now - PACK_SKIN_IDLE_NANOS; // run out: the next line picks another skin
            packSkin(now);
        }
        deadSeen = now;
        packSince = now;
    }

    /** The kill streak reset (death or timer ran out): next kill will pick a new random skin. */
    public void resetStreak() {
        if (lifePick != null) {
            if (lifePick.style() != null) lastLifeStyle = lifePick.style();
            lastLifePick = lifePick;
            lifePick = null;
        }
        lastKillAt = Long.MIN_VALUE;
    }

    public Pick lifePick() {
        return lifePick;
    }

    /** The banner for the next kill: the chosen one, or a random one (never the same twice in a row when there is a choice). */
    public Pick next() {
        return next(System.nanoTime());
    }

    public Pick next(long now) {
        long window = streakWindow();
        if (lastKillAt != Long.MIN_VALUE && window >= 0 && now - lastKillAt > window) {
            resetStreak();
        }
        lastKillAt = now;
        Pick override = override();
        if (override != null) return override;
        if (packRotates()) return packSkin(now);
        int mode = randomize.getIndex();
        if (mode == RANDOM_PER_LIFE) {
            if (lifePick != null) return lifePick;
            List<Pick> pool = new ArrayList<>();
            for (KillBannerStyle style : KillBannerStyle.shown()) {
                for (int v = 0; v < style.variantNames.length; v++) {
                    pool.add(new Pick(style, v, style));
                }
            }
            lifePick = pickForNewLife(pool);
            last = lifePick;
            return lifePick;
        }
        if (mode == RANDOM_PER_LIFE_CHOSEN) {
            if (lifePick != null) {
                if (pool().contains(lifePick.style().id + ":" + lifePick.variant())) {
                    return lifePick;
                }
                lifePick = null;
            }
            List<Pick> pool = new ArrayList<>();
            for (String entry : pool()) {
                int colon = entry.indexOf(':');
                if (colon <= 0) continue;
                KillBannerStyle style = KillBannerStyle.byId(entry.substring(0, colon));
                if (style == null) continue;
                try {
                    pool.add(pick(style, Integer.parseInt(entry.substring(colon + 1)), style));
                } catch (NumberFormatException ignored) {}
            }
            lifePick = pickForNewLife(pool);
            last = lifePick;
            return lifePick;
        }

        lifePick = null;
        Pick chosen = chosen();
        List<Pick> pool = new ArrayList<>();
        switch (mode) {
            case RANDOM_VARIANT -> {
                if (chosen.style() != null) for (int v = 0; v < chosen.style().variantNames.length; v++)
                    pool.add(bannerStyle.getIndex() == CUSTOM ? new Pick(chosen.style(), v, chosen.soundStyle(), chosen.ownSounds())
                        : new Pick(chosen.style(), v, chosen.style()));
            }
            case RANDOM_SKIN -> {
                for (KillBannerStyle style : KillBannerStyle.shown())
                    for (int v = 0; v < style.variantNames.length; v++) pool.add(new Pick(style, v, style));
            }
            case RANDOM_CHOSEN -> {
                for (String entry : pool()) {
                    int colon = entry.indexOf(':');
                    if (colon <= 0) continue;
                    KillBannerStyle style = KillBannerStyle.byId(entry.substring(0, colon));
                    if (style == null) continue;
                    try {
                        pool.add(pick(style, Integer.parseInt(entry.substring(colon + 1)), style));
                    } catch (NumberFormatException ignored) {}
                }
            }
            default -> {}
        }
        if (pool.size() > 1 && last != null) pool.remove(last);
        last = pool.isEmpty() ? chosen : pool.get(random.nextInt(pool.size()));
        return last;
    }

    private Pick pickForNewLife(List<Pick> pool) {
        if (pool.isEmpty()) return chosen();
        List<Pick> candidates = new ArrayList<>(pool);
        if (lastLifeStyle != null) {
            List<Pick> different = new ArrayList<>();
            for (Pick p : candidates) {
                if (p.style() != lastLifeStyle) different.add(p);
            }
            if (!different.isEmpty()) {
                candidates = different;
            } else if (lastLifePick != null && candidates.size() > 1) {
                candidates.remove(lastLifePick);
            }
        } else if (lastLifePick != null && candidates.size() > 1) {
            candidates.remove(lastLifePick);
        }
        Pick pick = candidates.get(random.nextInt(candidates.size()));
        lastLifeStyle = pick.style();
        lastLifePick = pick;
        return pick;
    }

    /** Your sound for the {@code kills}-th kill (1 to 5; aces use Kill 5): its file, or "" for the plain chime. */
    public String killSound(int kills) {
        return killSounds[Math.max(1, Math.min(killSounds.length, kills)) - 1].get();
    }

    public Set<String> pool() {
        Set<String> entries = new LinkedHashSet<>();
        for (String entry : randomPool.getValue().split(",")) if (!entry.isBlank()) entries.add(entry.trim());
        return entries;
    }

    public void togglePool(KillBannerStyle style, int variant) {
        Set<String> entries = pool();
        String key = style.id + ":" + variant;
        if (!entries.remove(key)) entries.add(key);
        randomPool.setValue(String.join(",", entries));
    }
}
