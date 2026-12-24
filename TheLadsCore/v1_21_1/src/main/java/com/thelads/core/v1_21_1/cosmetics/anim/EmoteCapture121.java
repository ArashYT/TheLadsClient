package com.thelads.core.v1_21_1.cosmetics.anim;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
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
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * QA only (LADS_QA_EMOTE=1, with an --mc121 run whose script waits): the emote in the QA world, photographed each client tick to
 * artifacts/verification/emote1911/1.21.1: the wheel, one loop in third person (F5 front) and in first person, the inventory preview,
 * a stop by walking in both views (a frame every tick, 50 ms, across the blend-out), a held sword, and a second (client-side) player
 * dancing and stopping when it moves. Logs which key bindings share the Emotes key. Ends with "Lads emote capture END".
 */
public final class EmoteCapture121 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final TreeMap<Long, List<Runnable>> STEPS = new TreeMap<>();
    private static long startedAt = -1;
    private static int inWorld, passed, failed;
    private static boolean done, stoppedSeen, hudWas;
    private static Path out;
    private static String pendingShot;
    private static RemotePlayer remote;
    private static final List<Float> stopWeights = new ArrayList<>();
    private static long walkAt;
    private static InputConstants.Key qaKey;
    private static boolean chainAll;

    private EmoteCapture121() {}

    /** A key no binding uses (F13..F25), so the Groove key's simulated press reaches only Groove (a shared key goes to one of them). */
    /** QA: what the renderer applied to us in the last drawn frame (weight and the right arm), next to each Floss shot. */
    private static void flossLog(Minecraft mc, String shot) {
        EmotePose pose = EmoteAnim121.posed(mc.player);
        LOGGER.info("Lads emote capture floss-{}: {} weight {} rightArm rx/rz {}/{}", shot, pose == null ? "no pose" : pose.emote.id,
            pose == null ? 0 : pose.weight, pose == null ? 0 : pose.v[Emote.ch(Emote.RIGHT_ARM, Emote.RX)], pose == null ? 0 : pose.v[Emote.ch(Emote.RIGHT_ARM, Emote.RZ)]);
    }

    private static InputConstants.Key freeKey(Minecraft mc) {
        for (int code = GLFW.GLFW_KEY_F13; code <= GLFW.GLFW_KEY_F25; code++) {
            InputConstants.Key key = InputConstants.Type.KEYSYM.getOrCreate(code);
            boolean used = false;
            for (KeyMapping mapping : mc.options.keyMappings) used |= mapping.saveString().equals(key.getName());
            if (!used) return key;
        }
        return InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F25);
    }

    static void register() {
        if (System.getenv("LADS_QA_EMOTE") != null) ClientTickEvents.END_CLIENT_TICK.register(EmoteCapture121::tick);
    }

    private static void tick(Minecraft mc) {
        if (done || mc.player == null || mc.getSingleplayerServer() == null) return;
        if (startedAt < 0) {
            if (mc.screen != null || ++inWorld < 100) return; // after the QA world's own capture
            out = FabricLoader.getInstance().getGameDir().toAbsolutePath().getParent().resolve("emote1911").resolve("1.21.1");
            if (("body".equalsIgnoreCase(System.getenv("LADS_QA_EMOTE")) || System.getenv("LADS_QA_EMOTE_BODY") != null)) out = out.resolve("body");
            startedAt = System.currentTimeMillis();
            LOGGER.info("Lads emote capture BEGIN: {}", out);
            boolean all = "all".equalsIgnoreCase(System.getenv("LADS_QA_EMOTE"));
            chainAll = !all && System.getenv("LADS_QA_EMOTE_ALL") != null; // LADS_QA_EMOTE=1 with LADS_QA_EMOTE_ALL=1: the full plan, then planAll
            if (all) planAll(mc, 0); else if (("body".equalsIgnoreCase(System.getenv("LADS_QA_EMOTE")) || System.getenv("LADS_QA_EMOTE_BODY") != null)) planBody(mc, FabricLoader.getInstance().getGameDir()); else plan(mc);
        }
        long now = System.currentTimeMillis() - startedAt;
        while (!STEPS.isEmpty() && STEPS.firstKey() <= now) for (Runnable step : STEPS.pollFirstEntry().getValue()) step.run();
        if (walkAt > 0) {
            Emotes.Playing p = Emotes.get(mc.player.getUUID());
            if (p != null && p.stopping()) stoppedSeen = true;
        }
        String name = pendingShot;
        if (name == null) return;
        pendingShot = null;
        if (name.startsWith("stop")) {
            EmotePose pose = EmoteAnimator.pose(mc.player.getUUID(), false, 0, 0, 0);
            float weight = pose == null ? 0 : pose.weight;
            stopWeights.add(weight);
            LOGGER.info("Lads emote capture frame {}: {} ms after the walk key, weight {}", name, System.currentTimeMillis() - walkAt, String.format(Locale.ROOT, "%.3f", weight));
        }
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            Files.createDirectories(out);
            image.writeToFile(out.resolve(name + ".png"));
        } catch (Exception failure) {
            LOGGER.error("Lads emote capture {} failed", name, failure);
        }
    }

    private static void at(long ms, Runnable step) { STEPS.computeIfAbsent(ms, k -> new ArrayList<>()).add(step); }
    private static void shot(long ms, String name) { at(ms, () -> pendingShot = name); }

    private static void plan(Minecraft mc) {
        UUID self = mc.player.getUUID();
        Emote groove = EmoteLibrary.get(EmoteLibrary.GROOVE);
        at(0, () -> {
            command("time set noon"); command("weather clear"); command("clear @p"); command("effect clear @p");
            command("tp @p ~40 ~ ~");
            keyConflicts(mc);
            mc.gui.getChat().clearMessages(false);
        });
        at(1500, () -> {
            mc.player.setYRot(180); mc.player.setYHeadRot(180); mc.player.setYBodyRot(180); mc.player.setXRot(0);
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        });
        at(2500, () -> {
            mc.setScreen(new EmoteWheelScreen121());
            EmoteWheelScreen121.qaPointer = new int[]{mc.getWindow().getGuiScaledWidth() / 2, mc.getWindow().getGuiScaledHeight() / 2 - EmoteWheel.OUTER + 20};
        });
        shot(2900, "wheel");
        at(3100, () -> {
            if (mc.screen instanceof EmoteWheelScreen121 wheel) wheel.keyReleased(EmoteAnim121.KEY.getDefaultKey().getValue(), 0, 0);
            EmoteWheelScreen121.qaPointer = null;
            mc.options.hideGui = true;
            Emotes.Playing playing = Emotes.get(self);
            check(playing != null && EmoteLibrary.GROOVE.equals(playing.id()) && mc.screen == null, "releasing the key over Groove closes the wheel and plays it");
        });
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
        at(inv, () -> { mc.options.hideGui = false; mc.setScreen(new InventoryScreen(mc.player)); });
        shot(inv + 400, "inventory");
        at(inv + 600, () -> mc.setScreen(null));
        long fp = inv + 900;
        at(fp, () -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        for (int i = 0; i < 16; i++) shot(fp + 400 + Math.round(i * groove.periodMs / 16), String.format(Locale.ROOT, "fp-%02d", i));
        long fpDown = fp + 400 + (long) groove.periodMs + 100;
        at(fpDown, () -> mc.player.setXRot(25));
        for (int i = 0; i < 8; i++) shot(fpDown + 200 + Math.round(i * groove.periodMs / 8), String.format(Locale.ROOT, "fpdown-%02d", i));
        long stop3p = fpDown + 200 + (long) groove.periodMs + 300;
        at(stop3p - 400, () -> { mc.player.setXRot(0); mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); mc.options.hideGui = true; });
        walk(mc, self, stop3p, "stop3p");
        long stopFp = stop3p + 2500;
        at(stopFp - 1500, () -> { mc.options.setCameraType(CameraType.FIRST_PERSON); mc.options.hideGui = false; Emotes.playLocal(self, EmoteLibrary.GROOVE); });
        walk(mc, self, stopFp, "stopfp");
        long sword = stopFp + 2500;
        at(sword, () -> { command("give @p minecraft:iron_sword"); mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); mc.options.hideGui = true; });
        at(sword + 300, () -> Emotes.playLocal(self, EmoteLibrary.GROOVE));
        shot(sword + 300 + 1100, "3p-sword-a");
        shot(sword + 300 + 1100 + Math.round(groove.periodMs / 4), "3p-sword-b");
        // First person with the held items: each moves with its dancing hand, as in third person.
        at(sword + 2000, () -> { command("item replace entity @p weapon.offhand with minecraft:shield"); mc.options.setCameraType(CameraType.FIRST_PERSON); mc.options.hideGui = false; });
        for (int i = 0; i < 4; i++) shot(sword + 2400 + Math.round(i * groove.periodMs / 4), "fp-items-" + i);
        at(sword + 2400 + (long) groove.periodMs, () -> Emotes.stopLocal(self));
        long other = sword + 2400 + (long) groove.periodMs + 600;
        at(other, () -> {
            command("clear @p");
            remote = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), "LadsDancer"));
            double yaw = Math.toRadians(mc.player.getYRot());
            remote.moveTo(mc.player.getX() - Math.cos(yaw) * 1.6, mc.player.getY(), mc.player.getZ() - Math.sin(yaw) * 1.6, mc.player.getYRot(), 0);
            remote.setYHeadRot(mc.player.getYRot()); remote.setYBodyRot(mc.player.getYRot());
            mc.level.addEntity(remote);
            Emotes.onRemote(remote.getUUID(), EmoteLibrary.GROOVE, 700);
            Emotes.playLocal(self, EmoteLibrary.GROOVE);
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); mc.options.hideGui = true;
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
        at(other + 2800, () -> remote.moveTo(remote.getX() + 1, remote.getY(), remote.getZ(), remote.getYRot(), 0));
        at(other + 2900, () -> {
            Emotes.Playing p = Emotes.get(remote.getUUID());
            check(p == null || p.stopping(), "another player who moves blends its emote out here before any network stop");
        });
        shot(other + 3000, "remote-moved");
        at(other + 3600, () -> {
            check(Emotes.get(remote.getUUID()) == null, "its blend-out finished and it left Emotes");
            mc.level.removeEntity(remote.getId(), Entity.RemovalReason.DISCARDED);
            Emotes.stopLocal(self);
        });
        long qaMore = other + 4200;
        at(qaMore, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.hideGui = false;
            mc.setScreen(new CosmeticsScreen121(null));
        });
        shot(qaMore + 400, "cosmetics-screen");
        at(qaMore + 800, () -> mc.setScreen(new PauseScreen(true)));
        shot(qaMore + 1200, "pause-menu");
        // The emote-key test plays Floss (its own key), photographed from the front over one loop.
        at(qaMore + 1600, () -> {
            mc.setScreen(null);
            mc.player.setXRot(0); mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); mc.options.hideGui = true;
            KeyMapping grooveKey = EmoteAnim121.EMOTE_KEYS.get(EmoteLibrary.FLOSS);
            if (grooveKey != null) {
                InputConstants.Key tempKey = qaKey = freeKey(mc);
                mc.options.setKey(grooveKey, tempKey);
                KeyMapping.resetMapping();
                KeyMapping.click(tempKey);
            }
        });
        at(qaMore + 1800, () -> {
            Emotes.Playing playing = Emotes.get(self);
            check(playing != null && EmoteLibrary.FLOSS.equals(playing.id()) && !playing.stopping(), "Floss emote key press starts floss");
        });
        shot(qaMore + 2150, "floss-a"); // whole beats after the start: the swing's ends, not its middle
        at(qaMore + 2150 + 50, () -> flossLog(mc, "a"));
        shot(qaMore + 2650, "floss-b");
        at(qaMore + 2650 + 50, () -> flossLog(mc, "b"));
        shot(qaMore + 3150, "floss-c");
        at(qaMore + 3150 + 50, () -> flossLog(mc, "c"));
        at(qaMore + 3250, () -> KeyMapping.click(qaKey));
        at(qaMore + 3400, () -> {
            Emotes.Playing stopping = Emotes.get(self);
            check(stopping != null && EmoteLibrary.FLOSS.equals(stopping.id()) && stopping.stopping(), "Floss emote key press again stops floss");
            mc.options.setCameraType(CameraType.FIRST_PERSON); mc.options.hideGui = false;
            KeyMapping grooveKey = EmoteAnim121.EMOTE_KEYS.get(EmoteLibrary.FLOSS);
            if (grooveKey != null) {
                mc.options.setKey(grooveKey, InputConstants.UNKNOWN);
                KeyMapping.resetMapping();
            }
            Emotes.stopLocal(self);
            mc.setScreen(null);
        });
        at(qaMore + 3700, () -> {
            mc.setScreen(null);
            if (chainAll) { planAll(mc, qaMore + 3800); return; }
            done = true;
            LOGGER.info("Lads emote capture END: {} passed, {} failed; frames in {}", passed, failed, out);
        });
    }

    /**
     * LADS_QA_EMOTE=all (or LADS_QA_EMOTE=1 with LADS_QA_EMOTE_ALL=1, after the full plan), shots named all-*: each wearable equipped on the
     * local player and photographed (capes from behind, hats and glasses from the front), then each emote started by its own key (a free
     * key bound for the press), photographed twice in its loop with the pose logged, and stopped by the key again.
     */
    private static void planAll(Minecraft mc, long base) {
        UUID self = mc.player.getUUID();
        com.thelads.core.client.cosmetics.wearables.CosmeticsManager manager = com.thelads.core.client.cosmetics.wearables.CosmeticsManager.get();
        boolean[] hudWas = new boolean[1];
        at(base, () -> {
            command("time set noon"); command("weather clear");
            mc.player.setYRot(180); mc.player.setYHeadRot(180); mc.player.setYBodyRot(180); mc.player.setXRot(0);
            hudWas[0] = mc.options.hideGui;
            mc.options.hideGui = true;
        });
        long t = base + 800;
        for (com.thelads.core.client.cosmetics.wearables.CosmeticItem item : com.thelads.core.client.cosmetics.wearables.CosmeticLibrary.allItems()) {
            if (item.slot() == com.thelads.core.client.cosmetics.wearables.CosmeticSlot.EMOTE) continue;
            String tag = item.id().replace(':', '-');
            at(t, () -> {
                mc.options.setCameraType(item.slot() == com.thelads.core.client.cosmetics.wearables.CosmeticSlot.CAPE ? CameraType.THIRD_PERSON_BACK : CameraType.THIRD_PERSON_FRONT);
                manager.setLocalEquipped(item.slot(), item.id());
            });
            at(t + 700, () -> check(item.id().equals(manager.getEquipped(self, item.slot())) && manager.shouldRender(self, item.slot()), item.id() + " equipped and rendering on the local player"));
            shot(t + 710, "all-wear-" + tag);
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
                KeyMapping key = EmoteAnim121.EMOTE_KEYS.get(id);
                check(key != null, e.name + " has its own key mapping");
                if (key != null) {
                    InputConstants.Key temp = qaKey = freeKey(mc);
                    mc.options.setKey(key, temp);
                    KeyMapping.resetMapping();
                    KeyMapping.click(temp);
                } else Emotes.playLocal(self, id);
            });
            at(start + 400, () -> {
                Emotes.Playing p = Emotes.get(self);
                check(p != null && id.equals(p.id()) && !p.stopping(), e.name + " starts from its key");
            });
            long a = start + 700 + Math.round(e.periodMs * 0.25), b = start + 700 + Math.round(e.periodMs * (EmoteLibrary.CLAP.equals(id) || EmoteLibrary.CHEER.equals(id) ? 0.875 : 0.75)); // Clap and Cheer: 25% and 75% are both on a beat (near-identical pose), so b is a half-beat later
            at(a, () -> { EmotePose pose = EmoteAnimator.pose(self, false, 0, 0, 0); snap[0] = com.thelads.core.client.cosmetics.anim.EmoteQaLog.snapshot(pose); LOGGER.info("Lads emote capture pose {} a: {}", id, com.thelads.core.client.cosmetics.anim.EmoteQaLog.line(pose)); });
            shot(a + 5, "all-emote-" + tag + "-a");
            at(b, () -> { EmotePose pose = EmoteAnimator.pose(self, false, 0, 0, 0); snap[1] = com.thelads.core.client.cosmetics.anim.EmoteQaLog.snapshot(pose); LOGGER.info("Lads emote capture pose {} b: {}", id, com.thelads.core.client.cosmetics.anim.EmoteQaLog.line(pose)); });
            shot(b + 5, "all-emote-" + tag + "-b");
            at(b + 100, () -> {
                double moved = com.thelads.core.client.cosmetics.anim.EmoteQaLog.distance(snap[0], snap[1]);
                check(snap[0] != null && snap[1] != null && moved > 0.05, e.name + " animates: the pose moved " + String.format(Locale.ROOT, "%.2f", moved) + " rad between 25% and 75% of its loop");
                if (EmoteAnim121.EMOTE_KEYS.get(id) != null) KeyMapping.click(qaKey); else Emotes.stopLocal(self);
            });
            at(b + 200, () -> { Emotes.Playing p = Emotes.get(self); check(p == null || p.stopping(), e.name + " its key again stops it"); });
            at(b + 700, () -> {
                check(Emotes.get(self) == null, e.name + " blended out and left Emotes");
                KeyMapping key = EmoteAnim121.EMOTE_KEYS.get(id);
                if (key != null) { mc.options.setKey(key, InputConstants.UNKNOWN); KeyMapping.resetMapping(); }
            });
            t = b + 900;
        }
        at(t, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.hideGui = hudWas[0];
            done = true;
            LOGGER.info("Lads emote capture END: {} passed, {} failed; frames in {}", passed, failed, out);
        });
    }

    private static void qaSkin(Path game) {
        try {
            Path png = game.resolve(".lads-qa-emote-skin.png");
            Files.write(png, com.thelads.core.client.QaSkin.png());
            com.thelads.core.v1_21_1.feature.LocalSkins121.load(png.toString(), false, false);
        } catch (Exception failure) { LOGGER.warn("Lads emote capture: no QA skin", failure); }
    }

    /** A cosmetic cape on the local player: a local skin keeps the account's cape, so only the cosmetic path shows one in an offline run. */
    private static void qaCape(Minecraft mc) {
        wear(com.thelads.core.client.cosmetics.wearables.CosmeticSlot.CAPE, "lads:cape_fire");
        // 1.21.1 never draws cosmetic capes (no PlayerInfo hook), so the shots get WorldQa121's test cape in the skin itself
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("theladscore", "qa/emote_cape");
        var image = new com.mojang.blaze3d.platform.NativeImage(64, 32, true);
        for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) {
            int argb = com.thelads.core.client.WavyCape.qaPixel(x, y); // NativeImage wants ABGR
            image.setPixelRGBA(x, y, argb & 0xFF00FF00 | (argb & 0xFF) << 16 | argb >> 16 & 0xFF);
        }
        mc.getTextureManager().register(id, new net.minecraft.client.renderer.texture.DynamicTexture(image));
        var own = info.getSkin();
        var caped = new net.minecraft.client.resources.PlayerSkin(own.texture(), own.textureUrl(), id, own.elytraTexture(), own.model(), own.secure());
        ((com.thelads.core.v1_21_1.world.mixin.PlayerInfoTexturesAccessor) info).lads$setSkinLookup(() -> caped);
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
        at(after + 2100, () -> mc.setScreen(new CosmeticsScreen121(null)));
        shot(after + 2500, "cosmetics-screen");
        at(after + 2800, () -> {
            mc.setScreen(null);
            Emotes.stopLocal(self);
            cosmetics().firstPersonBody.set(optionWas);
            com.thelads.core.v1_21_1.feature.LocalSkins121.reset();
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

    private static void hud(Minecraft mc, boolean hidden) { mc.options.hideGui = hidden; }

    private static void walk(Minecraft mc, UUID self, long at, String name) {
        at(at - 1, () -> { stopWeights.clear(); stoppedSeen = false; });
        at(at, () -> { mc.options.keyUp.setDown(true); walkAt = System.currentTimeMillis(); });
        for (int i = 0; i < 12; i++) shot(at + 10 + i * 50L, String.format(Locale.ROOT, "%s-%02d", name, i));
        at(at + 700, () -> {
            mc.options.keyUp.setDown(false);
            boolean smooth = stopWeights.size() >= 5;
            float biggest = 0;
            for (int i = 1; i < stopWeights.size(); i++) {
                float step = stopWeights.get(i - 1) - stopWeights.get(i);
                if (step < -1e-4f) smooth = false;
                biggest = Math.max(biggest, step);
            }
            check(stoppedSeen, name + ": walking stopped the emote");
            check(smooth && biggest < 0.45f && Emotes.get(self) == null, name + ": the pose blended out over frames, no cut (weights " + stopWeights
                + ", largest step " + biggest + "), and the emote left Emotes");
        });
    }

    private static com.thelads.core.modules.CosmeticsModule cosmetics() {
        return (com.thelads.core.modules.CosmeticsModule) com.thelads.core.config.ModuleManager.getInstance().getModule("Cosmetics");
    }

    private static void command(String command) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    private static void keyConflicts(Minecraft mc) {
        String key = EmoteAnim121.KEY.saveString();
        StringBuilder same = new StringBuilder();
        boolean clash = false;
        java.util.Set<String> used = new java.util.TreeSet<>();
        for (KeyMapping mapping : mc.options.keyMappings) {
            used.add(mapping.saveString());
            if (mapping != EmoteAnim121.KEY && mapping.saveString().equals(key)) same.append(mapping.getName()).append(' ');
            if (com.thelads.core.client.cosmetics.anim.EmoteKeys.GIVE_WAY.contains(mapping.getName()) && mapping.same(EmoteAnim121.KEY)) clash = true;
        }
        StringBuilder free = new StringBuilder();
        check(!clash, "no other mod's key shares B with Emotes any more (Xaero's New Waypoint and ReplayMod's Player Overview gave way once)");
        for (char c = 'a'; c <= 'z'; c++) if (!used.contains("key.keyboard." + c)) free.append(c);
        LOGGER.info("Lads emote capture keys: Emotes = {}; also bound there: [{}]; free letters: {}", key, same.toString().trim(), free);
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++; else failed++;
        LOGGER.info("Lads emote capture {}: {}", ok ? "PASS" : "FAIL", what);
    }
}
