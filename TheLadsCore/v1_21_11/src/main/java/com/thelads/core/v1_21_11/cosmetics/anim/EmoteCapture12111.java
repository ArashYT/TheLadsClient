package com.thelads.core.v1_21_11.cosmetics.anim;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.thelads.core.client.cosmetics.Emotes;
import com.thelads.core.client.cosmetics.anim.Emote;
import com.thelads.core.client.cosmetics.anim.EmoteAnimator;
import com.thelads.core.client.cosmetics.anim.EmoteLibrary;
import com.thelads.core.client.cosmetics.anim.EmotePose;
import com.thelads.core.client.cosmetics.anim.EmoteWheel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * QA only (LADS_QA_EMOTE=1): the emote in the QA world, photographed to artifacts/verification/emote1911/26.3: the wheel, one loop in
 * third person (F5 front) and in first person, the inventory preview, a stop by walking in both views (a frame every ~50 ms across the
 * blend-out), a held sword, and a second (client-side) player dancing and stopping when it moves. Logs which key bindings share the
 * Emotes key. Ends with "Lads emote capture END: N passed, M failed".
 */
public final class EmoteCapture12111 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final TreeMap<Long, List<Runnable>> STEPS = new TreeMap<>();
    private static long startedAt = -1;
    private static boolean done;
    private static int passed, failed;
    private static Path out;
    private static final java.util.ArrayDeque<String> shots = new java.util.ArrayDeque<>();
    private static String burst;
    private static int burstFrame;
    private static boolean hudWas;
    private static RemotePlayer remote;
    private static final List<Float> stopWeights = new ArrayList<>();
    private static final List<Long> stopTimes = new ArrayList<>();
    private static long walkAt;
    private static boolean stoppedSeen;
    // planSolo: its emote once it plays, the other two players, the last frame's time into the emote and how many were photographed
    private static Emote solo;
    private static RemotePlayer[] soloOthers;
    private static double soloShot;
    private static int soloFrames;
    private static boolean chainAll;

    private EmoteCapture12111() {}

    public static boolean busy() { return startedAt >= 0 && !done; }

    public static void tick(Path game, boolean ready) {
        if (done || startedAt >= 0 || !ready || System.getenv("LADS_QA_EMOTE") == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        out = game.getParent().resolve("emote1911").resolve("1.21.11");
        startedAt = System.currentTimeMillis();
        String env = System.getenv("LADS_QA_EMOTE");
        Emote solo = EmoteLibrary.get(env); // an emote id instead of 1: that emote alone (planSolo)
        boolean all = "all".equalsIgnoreCase(env); // every wearable and every emote from its own key (planAll)
        chainAll = !all && System.getenv("LADS_QA_EMOTE_ALL") != null; // LADS_QA_EMOTE=1 with LADS_QA_EMOTE_ALL=1: the full plan, then planAll
        if (solo != null) out = out.resolve(solo.id.replace(':', '-'));
        LOGGER.info("Lads emote capture BEGIN: {}", out);
        if (all) planAll(mc, 0); else if (solo != null) planSolo(mc, solo); else if (("body".equalsIgnoreCase(env) || System.getenv("LADS_QA_EMOTE_BODY") != null)) planBody(mc, game); else plan(mc, game);
        com.thelads.core.client.qa.QaProgress.begin("emotes", STEPS.values().stream().mapToInt(List::size).sum()); // one bar step per scheduled action
    }

    private static void at(long ms, Runnable step) { STEPS.computeIfAbsent(ms, k -> new ArrayList<>()).add(step); }
    private static void shot(long ms, String name) { at(ms, () -> shots.add(name)); }

    private static void plan(Minecraft mc, Path game) {
        UUID self = mc.player.getUUID();
        Emote groove = EmoteLibrary.get(EmoteLibrary.GROOVE);
        at(0, () -> {
            command("time set noon"); command("weather clear"); command("clear @p"); command("effect clear @p");
            command("tp @p ~40 ~ ~");
            keyConflicts(mc);
            mc.gui.getChat().clearMessages(false);
            hudWas = mc.options.hideGui;
            // The checkerboard QA skin (3D Skin Layers draws its outer layer as cubes, they must follow the dance) and a test cape.
            try {
                Path png = game.resolve(".lads-qa-emote-skin.png");
                Files.write(png, com.thelads.core.client.QaSkin.png());
                com.thelads.core.v1_21_11.feature.LocalSkins.load(png.toString(), false, false);
            } catch (Exception failure) { LOGGER.warn("Lads emote capture: no QA skin", failure); }
        });
        at(1200, () -> {
            try {
                var image = new com.mojang.blaze3d.platform.NativeImage(64, 32, true);
                for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) image.setPixel(x, y, com.thelads.core.client.WavyCape.qaPixel(x, y));
                var cape = net.minecraft.resources.Identifier.fromNamespaceAndPath("theladscore", "qa_emote_cape");
                mc.getTextureManager().register(cape, new net.minecraft.client.renderer.texture.DynamicTexture(() -> "Lads QA cape", image));
                var selected = com.thelads.core.v1_21_11.feature.LocalSkins.class.getDeclaredField("selected");
                selected.setAccessible(true);
                var skin = mc.player.getSkin();
                selected.set(null, new net.minecraft.world.entity.player.PlayerSkin(skin.body(), new net.minecraft.core.ClientAsset.ResourceTexture(cape, cape), null, skin.model(), false));
            } catch (Exception failure) { LOGGER.warn("Lads emote capture: no test cape", failure); }
        });
        at(1500, () -> {
            mc.player.setYRot(180); mc.player.setYHeadRot(180); mc.player.setYBodyRot(180); mc.player.setXRot(0);
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        });
        // The wheel: open with the pointer on Groove (the top slot), photographed, then the key released over it.
        at(2500, () -> {
            mc.setScreen(new EmoteWheelScreen12111());
            EmoteWheelScreen12111.qaPointer = new int[]{mc.getWindow().getGuiScaledWidth() / 2, mc.getWindow().getGuiScaledHeight() / 2 - EmoteWheel.OUTER + 20};
        });
        shot(2900, "wheel");
        at(3100, () -> {
            if (mc.screen instanceof EmoteWheelScreen12111 wheel) wheel.keyReleased(new KeyEvent(EmoteAnim12111.KEY.getDefaultKey().getValue(), 0, 0));
            EmoteWheelScreen12111.qaPointer = null;
            hud(mc, true);
            Emotes.Playing playing = Emotes.get(self);
            check(playing != null && EmoteLibrary.GROOVE.equals(playing.id()) && mc.screen == null, "releasing the key over Groove closes the wheel and plays it");
        });
        // One loop in third person, 16 frames, after the blend-in.
        long loop = 3100 + 400;
        for (int i = 0; i < 16; i++) shot(loop + Math.round(i * groove.periodMs / 16), String.format(Locale.ROOT, "3p-%02d", i));
        at(loop + 1000, () -> {
            EmotePose pose = EmoteAnimator.pose(self, false, 0, 0, 0);
            check(pose != null && pose.weight == 1, "blended fully in after 200 ms (weight " + (pose == null ? "none" : pose.weight) + ")");
        });
        long back = loop + (long) groove.periodMs + 100;
        at(back, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        shot(back + 300, "3p-back-a");
        shot(back + 300 + Math.round(groove.periodMs / 4), "3p-back-b");
        long inv = back + 1000;
        at(inv, () -> { hud(mc, false); mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); });
        shot(inv + 400, "inventory");
        at(inv + 600, () -> mc.setScreen(null));
        // First person: one loop looking ahead, half a loop looking 25 degrees down.
        long fp = inv + 900;
        at(fp, () -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        for (int i = 0; i < 16; i++) shot(fp + 400 + Math.round(i * groove.periodMs / 16), String.format(Locale.ROOT, "fp-%02d", i));
        long fpDown = fp + 400 + (long) groove.periodMs + 100;
        at(fpDown, () -> mc.player.setXRot(25));
        for (int i = 0; i < 8; i++) shot(fpDown + 200 + Math.round(i * groove.periodMs / 8), String.format(Locale.ROOT, "fpdown-%02d", i));
        // Walking mid-dance in third person: a frame every 50 ms across the blend-out.
        long stop3p = fpDown + 200 + (long) groove.periodMs + 300;
        at(stop3p - 400, () -> { mc.player.setXRot(0); mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); hud(mc, true); });
        walk(mc, self, stop3p, "stop3p");
        // The same in first person: the arms go down, the hand comes back up.
        long stopFp = stop3p + 2500;
        at(stopFp - 1500, () -> { mc.options.setCameraType(CameraType.FIRST_PERSON); hud(mc, false); Emotes.playLocal(self, EmoteLibrary.GROOVE); });
        walk(mc, self, stopFp, "stopfp");
        // A sword in hand moves with the arm.
        long sword = stopFp + 2500;
        at(sword, () -> { command("give @p minecraft:iron_sword"); mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); hud(mc, true); });
        at(sword + 300, () -> Emotes.playLocal(self, EmoteLibrary.GROOVE));
        shot(sword + 300 + 1100, "3p-sword-a");
        shot(sword + 300 + 1100 + Math.round(groove.periodMs / 4), "3p-sword-b");
        // First person with the held items: each moves with its dancing hand, as in third person.
        at(sword + 2000, () -> { command("item replace entity @p weapon.offhand with minecraft:shield"); mc.options.setCameraType(CameraType.FIRST_PERSON); hud(mc, false); });
        for (int i = 0; i < 4; i++) shot(sword + 2400 + Math.round(i * groove.periodMs / 4), "fp-items-" + i);
        at(sword + 2400 + (long) groove.periodMs, () -> Emotes.stopLocal(self));
        // Another player (client-side) dancing next to us, then moving: it stops here without a network message.
        long other = sword + 2400 + (long) groove.periodMs + 600;
        at(other, () -> {
            command("clear @p");
            remote = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), "LadsDancer"));
            remote.setId(-1911);
            double yaw = Math.toRadians(mc.player.getYRot());
            remote.snapTo(mc.player.getX() - Math.cos(yaw) * 1.6, mc.player.getY(), mc.player.getZ() - Math.sin(yaw) * 1.6, mc.player.getYRot(), 0);
            remote.setYHeadRot(mc.player.getYRot()); remote.setYBodyRot(mc.player.getYRot());
            mc.level.addEntity(remote);
            Emotes.onRemote(remote.getUUID(), EmoteLibrary.GROOVE, 700);
            Emotes.playLocal(self, EmoteLibrary.GROOVE);
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); hud(mc, true);
        });
        shot(other + 1200, "remote-a");
        shot(other + 1200 + Math.round(groove.periodMs / 4), "remote-b");
        // Cosmetics "Show other players' emotes" off: the other player stands at once, we keep dancing.
        at(other + 2000, () -> cosmetics().showOthers.set(false));
        shot(other + 2300, "remote-hidden");
        at(other + 2400, () -> {
            check(EmoteAnimator.pose(remote.getUUID(), true, remote.getX(), remote.getY(), remote.getZ()) == null
                && EmoteAnimator.pose(self, false, 0, 0, 0) != null, "\"Show other players' emotes\" off: the other player is not posed, we still dance");
            cosmetics().showOthers.set(true);
        });
        at(other + 2800, () -> remote.snapTo(remote.getX() + 1, remote.getY(), remote.getZ(), remote.getYRot(), 0));
        at(other + 2900, () -> {
            Emotes.Playing p = Emotes.get(remote.getUUID());
            check(p == null || p.stopping(), "another player who moves blends its emote out here before any network stop");
        });
        shot(other + 3000, "remote-moved");
        at(other + 3600, () -> {
            check(Emotes.get(remote.getUUID()) == null, "its blend-out finished and it left Emotes");
            remote.discard();
            Emotes.stopLocal(self);
        });
        // Cosmetics host screen (a) and pause menu (b), Groove key simulate (c), close screens (d)
        long cos = other + 4200;
        at(cos, () -> {
            hud(mc, false);
            mc.setScreen(new CosmeticsScreen12111(null));
        });
        shot(cos + 300, "cosmetics-screen");
        at(cos + 600, () -> mc.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true) {})); // a subclass: the QA world closes a plain PauseScreen
        shot(cos + 900, "pause-menu");
        at(cos + 1200, () -> mc.setScreen(null));
        // The emote-key test plays Floss (its own key), photographed from the front over one loop.
        at(cos + 1400, () -> {
            mc.player.setXRot(0); mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); hud(mc, false);
            KeyMapping flossKey = EmoteAnim12111.key(EmoteLibrary.FLOSS);
            if (flossKey != null) flossKey.clickCount++;
        });
        at(cos + 1800, () -> {
            Emotes.Playing p = Emotes.get(self);
            check(p != null && EmoteLibrary.FLOSS.equals(p.id()) && !p.stopping(), "floss key starts floss");
        });
        shot(cos + 1950, "floss-a"); // whole beats after the start: the swing's ends, not its middle
        shot(cos + 2450, "floss-b");
        shot(cos + 2950, "floss-c");
        at(cos + 3050, () -> {
            KeyMapping flossKey = EmoteAnim12111.key(EmoteLibrary.FLOSS);
            if (flossKey != null) flossKey.clickCount++;
        });
        at(cos + 3150, () -> { // before the 280 ms blend-out removes it
            Emotes.Playing p = Emotes.get(self);
            check(p != null && EmoteLibrary.FLOSS.equals(p.id()) && p.stopping(), "floss key again stops floss");
            mc.setScreen(null);
        });
        at(cos + 3600, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            hud(mc, hudWas);
            com.thelads.core.v1_21_11.feature.LocalSkins.reset();
            if (chainAll) { planAll(mc, cos + 3700); return; }
            done = true;
            com.thelads.core.client.qa.QaProgress.done();
            LOGGER.info("Lads emote capture END: {} passed, {} failed; frames in {}", passed, failed, out);
        });
    }

    /**
     * LADS_QA_EMOTE=all (or LADS_QA_EMOTE=1 with LADS_QA_EMOTE_ALL=1, after the full plan), shots in all/: each wearable equipped on the local player and photographed (capes
     * from behind, hats and glasses from the front), then each emote started by its own key, photographed twice in its loop with the pose
     * logged, and stopped by the key again.
     */
    private static void planAll(Minecraft mc, long base) {
        UUID self = mc.player.getUUID();
        com.thelads.core.client.cosmetics.wearables.CosmeticsManager manager = com.thelads.core.client.cosmetics.wearables.CosmeticsManager.get();
        at(base, () -> {
            command("time set noon"); command("weather clear");
            mc.player.setYRot(180); mc.player.setYHeadRot(180); mc.player.setYBodyRot(180); mc.player.setXRot(0);
            hudWas = mc.options.hideGui;
            hud(mc, true);
        });
        long t = base + 800;
        for (com.thelads.core.client.cosmetics.wearables.CosmeticItem item : com.thelads.core.client.cosmetics.wearables.CosmeticLibrary.allItems()) {
            if (item.slot() == com.thelads.core.client.cosmetics.wearables.CosmeticSlot.EMOTE) continue;
            String tag = item.id().replace(':', '-');
            at(t, () -> {
                mc.options.setCameraType(item.slot() == com.thelads.core.client.cosmetics.wearables.CosmeticSlot.CAPE ? CameraType.THIRD_PERSON_BACK : CameraType.THIRD_PERSON_FRONT);
                manager.setLocalEquipped(item.slot(), item.id());
            });
            at(t + 700, () -> {
                check(item.id().equals(manager.getEquipped(self, item.slot())) && manager.shouldRender(self, item.slot()), item.id() + " equipped and rendering on the local player");
                shots.add("all-wear-" + tag);
            });
            at(t + 1000, () -> manager.setLocalEquipped(item.slot(), null));
            at(t + 1200, () -> check(manager.getEquipped(self, item.slot()) == null, item.id() + " unequipped"));
            t += 1400;
        }
        for (String id : EmoteLibrary.ids()) {
            Emote e = EmoteLibrary.get(id);
            String tag = id.replace(':', '-');
            float[][] snap = new float[2][];
            long start = t;
            at(start, () -> {
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                KeyMapping key = EmoteAnim12111.key(id);
                check(key != null, e.name + " has its own key " + (key == null ? "-" : key.saveString()));
                if (key != null) key.clickCount++; else Emotes.playLocal(self, id);
            });
            at(start + 400, () -> {
                Emotes.Playing p = Emotes.get(self);
                check(p != null && id.equals(p.id()) && !p.stopping(), e.name + " starts from its key");
            });
            long a = start + 700 + Math.round(e.periodMs * 0.25), b = start + 700 + Math.round(e.periodMs * (EmoteLibrary.CLAP.equals(id) || EmoteLibrary.CHEER.equals(id) ? 0.875 : 0.75)); // Clap and Cheer: 25% and 75% are both on a beat (near-identical pose), so b is a half-beat later
            at(a, () -> { EmotePose pose = EmoteAnimator.pose(self, false, 0, 0, 0); snap[0] = com.thelads.core.client.cosmetics.anim.EmoteQaLog.snapshot(pose); LOGGER.info("Lads emote capture pose {} a: {}", id, com.thelads.core.client.cosmetics.anim.EmoteQaLog.line(pose)); shots.add("all-emote-" + tag + "-a"); });
            at(b, () -> { EmotePose pose = EmoteAnimator.pose(self, false, 0, 0, 0); snap[1] = com.thelads.core.client.cosmetics.anim.EmoteQaLog.snapshot(pose); LOGGER.info("Lads emote capture pose {} b: {}", id, com.thelads.core.client.cosmetics.anim.EmoteQaLog.line(pose)); shots.add("all-emote-" + tag + "-b"); });
            at(b + 100, () -> {
                double moved = com.thelads.core.client.cosmetics.anim.EmoteQaLog.distance(snap[0], snap[1]);
                check(snap[0] != null && snap[1] != null && moved > 0.05, e.name + " animates: the pose moved " + String.format(Locale.ROOT, "%.2f", moved) + " rad between 25% and 75% of its loop");
                KeyMapping key = EmoteAnim12111.key(id);
                if (key != null) key.clickCount++; else Emotes.stopLocal(self);
            });
            at(b + 200, () -> { Emotes.Playing p = Emotes.get(self); check(p == null || p.stopping(), e.name + " its key again stops it"); });
            at(b + 700, () -> check(Emotes.get(self) == null, e.name + " blended out and left Emotes"));
            t = b + 900;
        }
        at(t, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            hud(mc, hudWas);
            done = true;
            com.thelads.core.client.qa.QaProgress.done();
            LOGGER.info("Lads emote capture END: {} passed, {} failed; frames in {}", passed, failed, out);
        });
    }

    /**
     * LADS_QA_EMOTE=&lt;emote id&gt; (lads:twerk): that emote alone, one loop in 64 frames from behind (F5 back) after a first loop, with
     * two client-side players in step beside us: the left one seen from its side, the right one from the back three-quarter.
     */
    private static void planSolo(Minecraft mc, Emote emote) {
        UUID self = mc.player.getUUID();
        RemotePlayer[] others = new RemotePlayer[2];
        at(0, () -> {
            command("time set noon"); command("weather clear"); command("clear @p"); command("effect clear @p");
            command("tp @p ~40 ~ ~");
            mc.gui.getChat().clearMessages(false);
            hudWas = mc.options.hideGui;
        });
        at(1500, () -> {
            mc.player.setYRot(180); mc.player.setYHeadRot(180); mc.player.setYBodyRot(180); mc.player.setXRot(0);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            hud(mc, true);
            double yaw = Math.toRadians(mc.player.getYRot());
            float[] turn = {90, -40};
            for (int i = 0; i < 2; i++) {
                RemotePlayer other = others[i] = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), "LadsDancer" + i));
                other.setId(-1911 - i);
                double right = i == 0 ? -1.8 : 1.8;
                other.snapTo(mc.player.getX() - Math.cos(yaw) * right, mc.player.getY(), mc.player.getZ() - Math.sin(yaw) * right, mc.player.getYRot() + turn[i], 0);
                other.setYHeadRot(other.getYRot()); other.setYBodyRot(other.getYRot());
                mc.level.addEntity(other);
            }
        });
        at(2500, () -> {
            Emotes.playLocal(self, emote.id);
            for (RemotePlayer other : others) Emotes.onRemote(other.getUUID(), emote.id, 0);
            soloOthers = others;
            solo = emote; // soloFrame takes over: it goes by the emote's own clock, so a stutter here cannot shift the frames
        });
    }

    /** planSolo, each completed frame: the second loop photographed (every 40 ms at most, named by its ms into the loop), then the end. */
    private static void soloFrame(Minecraft mc, RenderTarget target) {
        UUID self = mc.player.getUUID();
        Emotes.Playing playing = Emotes.get(self);
        EmotePose pose = EmoteAnimator.pose(self, false, 0, 0, 0);
        double t = playing == null || pose == null ? Double.MAX_VALUE : EmoteAnimator.now() - playing.startMs();
        if (t < solo.periodMs) return;
        if (t < 2 * solo.periodMs) {
            if (t - soloShot < 40) return;
            soloShot = t;
            if (soloFrames++ == 0) {
                check(solo.id.equals(playing.id()) && pose.weight == 1, solo.name + " plays, blended fully in (weight " + pose.weight + ")");
                boolean posed = true;
                for (RemotePlayer other : soloOthers) posed &= EmoteAnimator.pose(other.getUUID(), true, other.getX(), other.getY(), other.getZ()) != null;
                check(posed, "both other players are posed with " + solo.name);
            }
            String name = String.format(Locale.ROOT, "3p-back-%04d", Math.round(t - solo.periodMs));
            LOGGER.info(String.format(Locale.ROOT, "Lads emote capture frame %s: body rx %.1f, legs rx %.1f / %.1f, legs rz %.1f / %.1f, head ry %.1f (degrees)", name,
                deg(pose, Emote.BODY, Emote.RX), deg(pose, Emote.RIGHT_LEG, Emote.RX), deg(pose, Emote.LEFT_LEG, Emote.RX),
                deg(pose, Emote.RIGHT_LEG, Emote.RZ), deg(pose, Emote.LEFT_LEG, Emote.RZ), deg(pose, Emote.HEAD, Emote.RY)));
            save(target, name);
            return;
        }
        check(playing != null && !playing.stopping() && soloFrames >= 20, solo.name + " still plays after two loops; " + soloFrames + " frames of the second loop photographed");
        for (RemotePlayer other : soloOthers) { Emotes.onRemote(other.getUUID(), null, 0); other.discard(); }
        Emotes.stopLocal(self);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        hud(mc, hudWas);
        solo = null;
        done = true;
        com.thelads.core.client.qa.QaProgress.done();
        LOGGER.info("Lads emote capture END: {} passed, {} failed; frames in {}", passed, failed, out);
    }

    private static double deg(EmotePose pose, int part, int axis) { return Math.toDegrees(pose.v[Emote.ch(part, axis)]); }

    private static void qaSkin(Path game) {
        try {
            Path png = game.resolve(".lads-qa-emote-skin.png");
            Files.write(png, com.thelads.core.client.QaSkin.png());
            com.thelads.core.v1_21_11.feature.LocalSkins.load(png.toString(), false, false);
        } catch (Exception failure) { LOGGER.warn("Lads emote capture: no QA skin", failure); }
    }

    /** A cosmetic cape on the local player: a local skin keeps the account's cape, so only the cosmetic path shows one in an offline run. */
    private static void qaCape(Minecraft mc) {
        wear(com.thelads.core.client.cosmetics.wearables.CosmeticSlot.CAPE, "lads:cape_fire");
    }

    private static void wear(com.thelads.core.client.cosmetics.wearables.CosmeticSlot slot, String id) {
        com.thelads.core.client.cosmetics.wearables.CosmeticsManager.get().setLocalEquipped(slot, id);
    }

    /**
     * LADS_QA_EMOTE=body (or =1 with LADS_QA_EMOTE_BODY=1, for the harness): the cape in twerk and bow from behind and from the side (vanilla, then Wavy Capes), then first person with
     * "First-person body while emoting" on and off, with armour and held items, and after the emote.
     */
    private static void planBody(Minecraft mc, Path game) {
        UUID self = mc.player.getUUID();
        com.thelads.core.config.Module wavy = com.thelads.core.config.ModuleManager.getInstance().getModule(com.thelads.core.modules.WavyCapesModule.NAME);
        boolean wavyWas = wavy.isEnabled(), optionWas = cosmetics().firstPersonBody.get();
        at(0, () -> {
            command("time set noon"); command("weather clear"); command("clear @p"); command("effect clear @p");
            command("tp @p ~40 ~ ~");
            hudWas = mc.options.hideGui;
            qaSkin(game);
        });
        at(1200, () -> qaCape(mc));
        long t = 2000;
        for (boolean wave : new boolean[]{false, true}) {
            String cape = wave ? "wavy" : "vanilla";
            for (String id : new String[]{"lads:twerk", EmoteLibrary.get("lads:bow").id}) {
                Emote e = EmoteLibrary.get(id);
                String tag = "cape-" + cape + "-" + id.substring(5);
                at(t, () -> {
                    wavy.setEnabled(wave);
                    face(mc, 180, 0);
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    hud(mc, true);
                    mc.gui.getChat().clearMessages(false);
                    Emotes.playLocal(self, id);
                });
                long loop = t + 700;
                for (int i = 0; i < 6; i++) shot(loop + Math.round(i * e.periodMs / 6), tag + "-back-" + i);
                long turn = loop + (long) e.periodMs + 100;
                // Seen from the side: Freelook's camera, turned a quarter. It keeps the player as camera entity, so he is still drawn.
                // Set by field: a QA window without focus has its Freelook keys released every tick.
                at(turn, () -> freelook(true, 270, 8));
                for (int i = 0; i < 6; i++) shot(turn + 300 + Math.round(i * e.periodMs / 6), tag + "-side-" + i);
                long end = turn + 300 + (long) e.periodMs + 100;
                at(end, () -> { freelook(false, 0, 0); Emotes.stopLocal(self); });
                t = end + 500;
            }
        }
        at(t, () -> wavy.setEnabled(wavyWas));
        for (boolean on : new boolean[]{true, false}) {
            for (String id : new String[]{"lads:twerk", EmoteLibrary.GROOVE, "lads:bow"}) t = firstPerson(mc, self, t + 100, on, id, "fp-" + (on ? "on" : "off") + "-" + id.substring(5));
        }
        // Armour, held items and a hat: all but what is on the head shows.
        at(t, () -> {
            cosmetics().firstPersonBody.set(true);
            wear(com.thelads.core.client.cosmetics.wearables.CosmeticSlot.HAT, "lads:hat_top");
            command("item replace entity @p armor.head with minecraft:diamond_helmet");
            command("item replace entity @p armor.chest with minecraft:iron_chestplate");
            command("item replace entity @p armor.legs with minecraft:golden_leggings");
            command("item replace entity @p armor.feet with minecraft:diamond_boots");
            command("item replace entity @p weapon.mainhand with minecraft:iron_sword");
            command("item replace entity @p weapon.offhand with minecraft:shield");
        });
        t = firstPerson(mc, self, t + 500, true, "lads:twerk", "fp-armor-twerk");
        t = firstPerson(mc, self, t + 100, true, EmoteLibrary.GROOVE, "fp-armor-groove");
        long after = t + 800;
        shot(after, "fp-after-stop"); // the vanilla hand and items are back
        at(after + 300, () -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            hud(mc, true);
            Emotes.playLocal(self, "lads:twerk");
        });
        shot(after + 1100, "3p-front-armor-twerk");
        at(after + 1400, () -> { mc.options.setCameraType(CameraType.FIRST_PERSON); hud(mc, false); mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); });
        shot(after + 1800, "inventory-twerk");
        at(after + 2100, () -> mc.setScreen(new CosmeticsScreen12111(null)));
        shot(after + 2500, "cosmetics-screen");
        at(after + 2800, () -> {
            mc.setScreen(null);
            Emotes.stopLocal(self);
            cosmetics().firstPersonBody.set(optionWas);
            com.thelads.core.v1_21_11.feature.LocalSkins.reset();
            command("clear @p");
            hud(mc, hudWas);
            done = true;
            com.thelads.core.client.qa.QaProgress.done();
            LOGGER.info("Lads emote capture END: {} passed, {} failed; frames in {}", passed, failed, out);
        });
    }

    /** First person during {@code id}: straight ahead and looking 45, 65 and 80 degrees down, three frames each. Returns the next free time. */
    private static long firstPerson(Minecraft mc, UUID self, long start, boolean on, String id, String tag) {
        Emote e = EmoteLibrary.get(id);
        at(start, () -> {
            cosmetics().firstPersonBody.set(on);
            mc.setCameraEntity(mc.player);
            face(mc, 180, 0);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            hud(mc, false);
            mc.gui.getChat().clearMessages(false);
            Emotes.playLocal(self, id);
        });
        long t = start + 700;
        for (int pitch : new int[]{0, 45, 65, 80}) {
            at(t, () -> { mc.player.setXRot(pitch); mc.gui.getChat().clearMessages(false); });
            for (int i = 0; i < 3; i++) shot(t + 150 + Math.round(i * e.periodMs / 3), tag + "-" + pitch + "-" + i);
            t += 250 + (long) e.periodMs;
        }
        at(t, () -> { check(Emotes.get(self) != null, tag + ": the emote played through the first-person shots"); Emotes.stopLocal(self); mc.player.setXRot(0); });
        return t + 500;
    }

    private static void freelook(boolean on, float yaw, float pitch) {
        try {
            var look = com.thelads.core.modules.FreelookModule.get();
            for (var value : java.util.Map.of("detached", (Object) on, "yaw", yaw, "pitch", pitch).entrySet()) {
                var field = look.getClass().getDeclaredField(value.getKey());
                field.setAccessible(true);
                field.set(look, value.getValue());
            }
        } catch (Exception failure) { LOGGER.warn("Lads emote capture: no side view", failure); }
    }

    private static void face(Minecraft mc, float yaw, float pitch) {
        mc.player.setYRot(yaw); mc.player.setYHeadRot(yaw); mc.player.setYBodyRot(yaw); mc.player.setXRot(pitch);
    }

    /** Walk forward at {@code at}: the emote must blend out; every frame for 600 ms is photographed with its weight logged. */
    private static void walk(Minecraft mc, UUID self, long at, String name) {
        at(at - 1, () -> { stopWeights.clear(); stopTimes.clear(); stoppedSeen = false; });
        at(at, () -> { mc.options.keyUp.setDown(true); walkAt = System.currentTimeMillis(); burst = name; burstFrame = 0; });
        at(at + 600, () -> burst = null);
        at(at + 700, () -> {
            mc.options.keyUp.setDown(false);
            boolean smooth = stopWeights.size() >= 5;
            float biggest = 0;
            for (int i = 1; i < stopWeights.size(); i++) {
                float step = stopWeights.get(i - 1) - stopWeights.get(i);
                // The eased blend falls at most 1.5 / BLEND_OUT_MS per ms: more than the frame's own time allows is a cut, however slow the frames.
                float frameMs = (stopTimes.get(i) - stopTimes.get(i - 1)) / 1e6f;
                if (step < -1e-4f || step > 0.15f + 1.5f * frameMs / EmoteAnimator.BLEND_OUT_MS) smooth = false;
                biggest = Math.max(biggest, step);
            }
            check(stoppedSeen, name + ": walking stopped the emote");
            check(smooth && biggest < 0.75f && Emotes.get(self) == null, name + ": the pose blended out over " + stopWeights.size()
                + " frames, no cut (largest step between frames " + biggest + "), and the emote left Emotes");
        });
    }

    private static com.thelads.core.modules.CosmeticsModule cosmetics() {
        return (com.thelads.core.modules.CosmeticsModule) com.thelads.core.config.ModuleManager.getInstance().getModule("Cosmetics");
    }

    /** The HUD hidden (F1) for clean third-person frames. */
    private static void hud(Minecraft mc, boolean hidden) { if (mc.options.hideGui != hidden) mc.options.hideGui = !mc.options.hideGui; }

    private static void command(String command) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    private static void keyConflicts(Minecraft mc) {
        String key = EmoteAnim12111.KEY.saveString();
        StringBuilder same = new StringBuilder();
        boolean clash = false;
        java.util.Set<String> used = new java.util.TreeSet<>();
        for (KeyMapping mapping : mc.options.keyMappings) {
            used.add(mapping.saveString());
            if (mapping != EmoteAnim12111.KEY && mapping.saveString().equals(key)) same.append(mapping.getName()).append(' ');
            if (com.thelads.core.client.cosmetics.anim.EmoteKeys.GIVE_WAY.contains(mapping.getName()) && mapping.same(EmoteAnim12111.KEY)) clash = true;
        }
        StringBuilder free = new StringBuilder();
        check(!clash, "no other mod's key shares B with Emotes any more (Xaero's New Waypoint gave way once)");
        for (char c = 'a'; c <= 'z'; c++) if (!used.contains("key.keyboard." + c)) free.append(c);
        LOGGER.info("Lads emote capture keys: Emotes = {}; also bound there: [{}]; free letters: {}", key, same.toString().trim(), free);
    }

    private static void check(boolean ok, String what) {
        com.thelads.core.client.qa.QaProgress.label(what);
        if (!ok) com.thelads.core.client.qa.QaProgress.result(com.thelads.core.client.qa.QaProgress.Result.FAIL);
        if (ok) passed++; else failed++;
        LOGGER.info("Lads emote capture {}: {}", ok ? "PASS" : "FAIL", what);
    }

    /** Each completed frame (NativeWorldVerification.renderedFrame): due steps, then a requested screenshot (or every frame of a burst). */
    public static void frame(RenderTarget target, Path game) {
        if (!busy()) return;
        long now = System.currentTimeMillis() - startedAt;
        while (!STEPS.isEmpty() && STEPS.firstKey() <= now) {
            long due = STEPS.firstKey();
            for (Runnable step : STEPS.pollFirstEntry().getValue()) {
                com.thelads.core.client.qa.QaProgress.step(String.format(Locale.ROOT, "t+%.1fs", due / 1000.0));
                step.run();
            }
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (solo != null) { soloFrame(mc, target); return; }
        Emotes.Playing playing = Emotes.get(mc.player.getUUID());
        if (walkAt > 0 && playing != null && playing.stopping()) stoppedSeen = true;
        String name;
        if (burst != null) {
            name = String.format(Locale.ROOT, "%s-%02d", burst, burstFrame++);
            EmotePose pose = EmoteAnimator.pose(mc.player.getUUID(), false, 0, 0, 0);
            float weight = pose == null ? 0 : pose.weight;
            stopWeights.add(weight);
            stopTimes.add(System.nanoTime());
            LOGGER.info("Lads emote capture frame {}: {} ms after the walk key, weight {}", name, System.currentTimeMillis() - walkAt, String.format(Locale.ROOT, "%.3f", weight));
        } else if ((name = shots.poll()) == null) return;
        save(target, name);
    }

    private static void save(RenderTarget target, String name) {
        Path file = out.resolve(name + ".png");
        net.minecraft.client.Screenshot.takeScreenshot(target, image -> {
            try (image) {
                Files.createDirectories(file.getParent());
                image.writeToFile(file);
            } catch (Exception failure) {
                LOGGER.error("Lads emote capture {} failed", name, failure);
            }
        });
    }
}
