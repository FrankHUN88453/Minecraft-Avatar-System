package dev.vrcavatars.client.dev;

import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.client.AvatarLibrary;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.client.gui.AvatarScreen;
import dev.vrcavatars.client.gui.RadialEditor;
import dev.vrcavatars.client.gui.RadialScreen;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Development only (left out of the jar): walks through the features and saves screenshots. Enabled with -Dvrcavatars.selftest=true. */
public final class SelfTest {
    private record Step(String name, int ticks, Runnable run, BooleanSupplier until) {
    }

    private final List<Step> steps = new ArrayList<>();
    private final Minecraft mc = Minecraft.getInstance();
    private net.minecraft.world.phys.Vec3 lockedAt;
    private float facing;
    private int at = -1, wait, total;

    public static void start() {
        SelfTest t = new SelfTest();
        t.plan();
        MinecraftForge.EVENT_BUS.addListener(t::tick);
    }

    private void cmd(String c) {
        mc.player.connection.sendCommand(c);
    }

    private void step(String name, int ticks, Runnable r) {
        steps.add(new Step(name, ticks, r, () -> true));
    }

    private void set(String k, float v) {
        VrcClient.set(VrcClient.selected(), k, v);
    }

    private void plan() {
        steps.add(new Step("", 20, () -> { }, () -> mc.screen instanceof TitleScreen && mc.getOverlay() == null));
        steps.add(new Step("", 60, () -> {
            mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(6);
            mc.createWorldOpenFlows().createFreshLevel("selftest" + System.currentTimeMillis(), new LevelSettings("selftest", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1, false, false), r -> r.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
        }, () -> mc.player != null && mc.screen == null));
        steps.add(new Step("menu_first", 40, () -> {
            cmd("time set 6000");
            cmd("gamerule doDaylightCycle false");
            mc.setScreen(new AvatarScreen(null));
            VrcClient.library().sources().forEach(VrcClient.library()::convert);
        }, () -> VrcClient.library().sources().stream().allMatch(s -> s.avatars != null || s.error != null)));
        steps.add(new Step("", 40, () -> {
            for (AvatarLibrary.Source s : VrcClient.library().sources()) VrcAvatars.LOG.info("SELFTEST source {} -> {} {}", s.title(), s.avatars, s.error);
            String want = System.getProperty("vrcavatars.selftest.avatar", "Archer");
            VrcClient.library().sources().stream().filter(s -> s.avatars != null && s.title().contains(want)).findFirst().ifPresent(s -> VrcClient.select(s.avatars.get(0).hash()));
            VrcClient.reset(VrcClient.selected());
            mc.setScreen(null);
        }, () -> VrcClient.mine() != null && VrcClient.mine().avatar != null));
        step("menu", 60, () -> mc.setScreen(new AvatarScreen(null)));
        step("radial", 20, () -> mc.setScreen(new RadialScreen().pinned()));
        step("editor", 20, () -> mc.setScreen(new RadialEditor(null, VrcClient.selected(), VrcClient.myModel())));
        step("editor_item", 10, () -> ((RadialEditor) mc.screen).demo(0));
        step("editor_icon", 10, () -> ((RadialEditor) mc.screen).demo(1));
        step("editor_action", 10, () -> ((RadialEditor) mc.screen).demo(2));
        for (int l : new int[]{0, 7, 12}) step("night_" + l, 30, () -> {
            cmd("time set 18000");
            mc.setScreen(null);
            VrcClient.settings().avatarLight = l;
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        });
        step("", 5, () -> {
            cmd("time set 6000");
            VrcClient.settings().avatarLight = 7;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            cmd("gamemode survival");
        });
        step("inventory_big", 40, () -> {
            set(dev.vrcavatars.core.model.BodyHeight.KEY, 300);
            mc.setScreen(new InventoryScreen(mc.player));
        });
        step("", 1, () -> {
            mc.setScreen(null);
            VrcClient.unset(VrcClient.selected(), dev.vrcavatars.core.model.BodyHeight.KEY);
            cmd("gamemode creative");
        });
        step("inventory", 30, () -> mc.setScreen(new InventoryScreen(mc.player)));
        step("first_person", 30, () -> mc.setScreen(null));
        for (String it : new String[]{"diamond_sword", "stone", "torch", "bow", "diamond_pickaxe", "apple"}) step("fps_" + it, 25, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.setScreen(null);
            cmd("gamerule sendCommandFeedback false");
            cmd("tp @s ~ ~ ~ 0 0");
            cmd("item replace entity @s weapon.mainhand with minecraft:" + it);
            cmd("item replace entity @s weapon.offhand with minecraft:" + (it.equals("bow") ? "shield" : "air"));
        });
        step("fps_swing", 3, () -> mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND));
        for (String it : new String[]{"stone", "bow", "diamond_pickaxe", "torch"}) step("tp_" + it, 25, () -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            cmd("item replace entity @s weapon.mainhand with minecraft:" + it);
        });
        step("", 5, () -> cmd("clear @s"));
        step("hand_down", 15, () -> {
            mc.setScreen(null);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.player.setXRot(60);
        });
        step("hand_up", 15, () -> mc.player.setXRot(-50));
        step("hand_robo", 25, () -> {
            mc.player.setXRot(5);
            set("Robo", 1);
            set("Jacket", 1);
        });
        step("", 5, () -> VrcClient.reset(VrcClient.selected()));
        step("front", 40, () -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            mc.player.setXRot(8);
        });
        step("back", 20, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        step("item", 30, () -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            cmd("item replace entity @s weapon.mainhand with minecraft:diamond_sword");
            cmd("item replace entity @s weapon.offhand with minecraft:shield");
        });
        step("block_out", 25, () -> {
            cmd("item replace entity @s weapon.mainhand with minecraft:oak_planks");
            cmd("item replace entity @s weapon.offhand with minecraft:glass_pane");
        });
        step("block_in", 25, () -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        step("", 5, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
        step("walk", 25, () -> mc.options.keyUp.setDown(true));
        step("sneak", 25, () -> {
            mc.options.keyUp.setDown(false);
            mc.options.keyShift.setDown(true);
        });
        step("armor", 30, () -> {
            mc.options.keyShift.setDown(false);
            for (String s : new String[]{"head minecraft:diamond_helmet", "chest minecraft:diamond_chestplate", "legs minecraft:diamond_leggings", "feet minecraft:diamond_boots"}) cmd("item replace entity @s armor." + s.split(" ")[0] + " with " + s.split(" ")[1]);
            set("armor", 1);
        });
        step("clothes", 40, () -> {
            cmd("clear @s");
            set("armor", 0);
            set("Jacket", 1);
            set("Robo", 1);
            set("TailS", 1);
            set("BodyEMB", 1);
        });
        step("night", 30, () -> cmd("time set 18000"));
        step("pose", 30, () -> {
            cmd("time set 6000");
            set("VRCEmote", 244);
            var a = VrcClient.mine().avatar;
            VrcAvatars.LOG.info("SELFTEST pose values {} speed {} pose {} controls {}", a.values(), mc.player.walkAnimation.speed(), mc.player.getPose(), a.instance.model.controls.stream().filter(c -> c.id.equals("VRCEmote")).map(c -> c.kind + " " + c.options.size()).toList());
        });
        step("settings", 15, () -> {
            var a = new AvatarScreen(null);
            mc.setScreen(a);
            a.demoSettings(0);
        });
        step("shine", 40, () -> {
            set("Jacket", 1);
            set("Necklace", 1);
            set("Metal", 1);
            set("Robo", 1);
            mc.setScreen(new AvatarScreen(null));
        });
        step("shine_hand", 20, () -> {
            for (int i = 0; i < 12; i++) mc.screen.mouseScrolled(mc.screen.width / 2.0, 100, 1);
            mc.screen.mouseClicked(mc.screen.width / 2.0, 100, 1);
            mc.screen.mouseDragged(mc.screen.width / 2.0, 100, 1, 0, -170);
            mc.screen.mouseReleased(mc.screen.width / 2.0, 100, 1);
        });
        step("shine_close", 20, () -> {
            for (int i = 0; i < 10; i++) mc.screen.mouseScrolled(mc.screen.width / 2.0, 100, 1);
            mc.screen.mouseClicked(mc.screen.width / 2.0, 100, 1);
            mc.screen.mouseDragged(mc.screen.width / 2.0, 100, 1, 0, 520);
            mc.screen.mouseReleased(mc.screen.width / 2.0, 100, 1);
        });
        step("ring_early", 0, () -> {
            mc.setScreen(null);
            VrcClient.select(VrcClient.selected());
            net.minecraft.client.KeyMapping.click(VrcClient.RADIAL.getKey());
        });
        step("ring_wait", 60, () -> VrcAvatars.LOG.info("SELFTEST R while loading: shown {}, screen {}", VrcClient.mine().shown, mc.screen));
        step("ring_ready", 0, () -> net.minecraft.client.KeyMapping.click(VrcClient.RADIAL.getKey()));
        step("ring_done", 5, () -> VrcAvatars.LOG.info("SELFTEST R when loaded: shown {}, screen {}", VrcClient.mine().shown, mc.screen == null ? null : mc.screen.getClass().getSimpleName()));
        step("voice_menu", 60, () -> mc.setScreen(new AvatarScreen(null)));
        step("voice_preview", 40, () -> {
            VrcAvatars.LOG.info("SELFTEST microphone {}: broken {} sound arrives {}", VrcClient.settings().microphone, dev.vrcavatars.client.voice.Voice.broken(), dev.vrcavatars.client.voice.Voice.level() > -100);
            aah();
        });
        step("voice_menu_low", 20, () -> {
            VrcAvatars.LOG.info("SELFTEST preview mouth {}", java.util.Arrays.toString(dev.vrcavatars.client.voice.Voice.mouth()));
            dev.vrcavatars.client.voice.Voice.fakeMicrophone = null;
            VrcAvatars.LOG.info("SELFTEST microphones {} broken {} sound arrives {}", dev.vrcavatars.client.voice.Voice.microphones().size(), dev.vrcavatars.client.voice.Voice.broken(), dev.vrcavatars.client.voice.Voice.level() > -100);
            VrcClient.settings().micMuted = true;
            AvatarScreen a = new AvatarScreen(null);
            mc.setScreen(a);
            a.demoSettings(10000);
        });
        step("", 1, () -> {
            VrcClient.settings().micMuted = false;
            mc.setScreen(null);
        });
        step("own_mouth_muted", 40, () -> {
            mc.setScreen(null);
            aah();
            VrcClient.settings().voice = true;
            VrcClient.settings().micMuted = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            cmd("fill 6 -60 12 12 -58 12 vrcavatars:mirror_pane[east=true,west=true]");
            cmd("tp @s 9.5 -60 10.9 0 5");
        });
        step("own_mouth_open", 40, () -> {
            ownMouth("muted");
            net.minecraft.client.KeyMapping.click(dev.vrcavatars.client.voice.Voice.MUTE.getKey());
        });
        step("own_mouth_again", 20, () -> {
            ownMouth("after V");
            net.minecraft.client.KeyMapping.click(dev.vrcavatars.client.voice.Voice.MUTE.getKey());
        });
        step("", 5, () -> {
            ownMouth("after V again");
            dev.vrcavatars.client.voice.Voice.fakeMicrophone = null;
            cmd("fill 6 -60 12 12 -58 12 air");
        });
        step("ride_steered", 40, () -> {
            mc.setScreen(null);
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            cmd("gamerule sendCommandFeedback false");
            cmd("item replace entity @s weapon.mainhand with carrot_on_a_stick");
            cmd("summon pig ~ ~ ~ {Saddle:1b,Tags:[\"ridden\"],Rotation:[90f,0f]}");
            cmd("ride @s mount @e[tag=ridden,limit=1]");
            each = () -> turnTo(0);
        });
        step("ride_steered_turn", 40, () -> {
            log("steered, looking to 0");
            each = () -> turnTo(120);
        });
        step("ride_pinned_0", 10, () -> {
            log("steered, looking to 120");
            each = () -> pin(0, 0);
        });
        step("ride_pinned_45", 10, () -> {
            log("pinned, expect 0");
            each = () -> pin(0, 45);
        });
        step("ride_pinned_90", 10, () -> {
            log("pinned, expect 0");
            each = () -> pin(0, 90);
        });
        step("", 5, () -> {
            log("pinned, expect 22");
            each = () -> { };
            cmd("ride @s dismount");
            cmd("kill @e[tag=ridden]");
            cmd("clear @s");
        });
        if (dev.vrcavatars.client.vr.VrMode.present()) VrSteps.add(this::step, this::cmd);
        step("cam_start", 30, () -> {
            mc.setScreen(null);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            facing = mc.player.getYRot();
            set("VRCEmote", 253);
        });
        step("cam_orbit", 15, () -> {
            VrcAvatars.LOG.info("SELFTEST started: camera {}", mc.options.getCameraType());
            facing = mc.player.getYRot();
            mc.player.turn(900, 100);
        });
        step("cam_walk", 6, () -> {
            VrcAvatars.LOG.info("SELFTEST looked around: avatar turned {}, camera at {}", mc.player.getYRot() - facing, mc.gameRenderer.getMainCamera().getYRot() - facing);
            mc.options.keyUp.setDown(true);
        });
        step("cam_attack", 6, () -> {
            VrcAvatars.LOG.info("SELFTEST walking: camera {}, emote {}, speed {}", mc.options.getCameraType(), VrcClient.values(VrcClient.selected()).get("VRCEmote"), mc.player.walkAnimation.speed());
            mc.options.keyUp.setDown(false);
            set("VRCEmote", 5);
        });
        step("cam_attacked", 6, () -> {
            VrcAvatars.LOG.info("SELFTEST dancing: camera {}", mc.options.getCameraType());
            net.minecraft.client.KeyMapping.click(mc.options.keyAttack.getKey());
        });
        step("cam_locked", 10, () -> {
            VrcAvatars.LOG.info("SELFTEST after attack: camera {}, emote {}", mc.options.getCameraType(), VrcClient.values(VrcClient.selected()).get("VRCEmote"));
            set("VRCEmote", 243);
            set("Go/Stationary", 1);
            lockedAt = mc.player.position();
            mc.options.keyUp.setDown(true);
        });
        step("cam_free", 6, () -> {
            VrcAvatars.LOG.info("SELFTEST locked: camera {}, emote {}, moved {}", mc.options.getCameraType(), VrcClient.values(VrcClient.selected()).get("VRCEmote"), mc.player.position().distanceTo(lockedAt));
            set("Go/Stationary", 0);
        });
        step("", 3, () -> {
            VrcAvatars.LOG.info("SELFTEST unlocked: camera {}, emote {}", mc.options.getCameraType(), VrcClient.values(VrcClient.selected()).get("VRCEmote"));
            mc.options.keyUp.setDown(false);
        });
        step("gogo_dance", 40, () -> {
            VrcAvatars.LOG.info("SELFTEST camera above feet, after {}", mc.gameRenderer.getMainCamera().getPosition().y - mc.player.getY());
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            set("VRCEmote", 5);
        });
        step("gogo_afk", 40, () -> set("VRCEmote", 203));
        step("gogo_height", 30, () -> {
            set("VRCEmote", 200);
            set("Go/Float", 0.6f);
        });
        step("gogo_menu", 15, () -> {
            VrcClient.choose(VrcClient.selected(), VrcClient.myModel(), VrcClient.myModel().controls.stream().filter(c -> c.id.equals("VRCEmote")).findFirst().orElseThrow(), 255);
            var ring = new RadialScreen().pinned();
            mc.setScreen(ring);
            ring.demo("Gogo Loco", 0);
        });
        step("gogo_poses", 15, () -> {
            if (mc.screen instanceof RadialScreen r) r.demo("Pose", 0);
        });
        step("gogo_reopened", 10, () -> {
            String was = mc.screen instanceof RadialScreen r ? r.where() : "?";
            mc.setScreen(null);
            var again = new RadialScreen().pinned();
            mc.setScreen(again);
            VrcAvatars.LOG.info("SELFTEST ring was at {} and reopened at {}", was, again.where());
        });
        step("", 2, () -> mc.setScreen(null));
        MirrorSteps.add(this::step, this::cmd);
        step("", 5, () -> VrcAvatars.LOG.info("SELFTEST done, fps {}", mc.getFps()));
        step("", 1, mc::stop);
        String only = System.getProperty("vrcavatars.selftest.only", "");
        if (!only.isEmpty()) steps.removeIf(s -> !s.name.isEmpty() && !s.name.equals("menu_first") && !List.of(only.split(",")).contains(s.name));
    }

    private void ownMouth(String when) {
        float[] m = dev.vrcavatars.client.voice.Voice.mouth(mc.player.getUUID());
        VrcAvatars.LOG.info("SELFTEST own mouth, {}: muted {}, voice {}, avatar {}", when, VrcClient.settings().micMuted, m == null ? null : m[10], VrcClient.mine().avatar.instance.mouthOpen());
    }

    /** A steady "aah" instead of the microphone. */
    private static void aah() {
        int[] n = {0};
        dev.vrcavatars.client.voice.Voice.fakeMicrophone = () -> {
            short[] f = new short[960];
            for (int i = 0; i < f.length; i++, n[0]++) for (int h = 1; h < 24; h++) {
                double hz = 130 * h, w = Math.exp(-Math.pow((hz - 780) / 160, 2)) + 0.6 * Math.exp(-Math.pow((hz - 1300) / 200, 2)) + 0.02;
                f[i] += (short) (3500 * w * Math.sin(2 * Math.PI * hz * n[0] / 24000));
            }
            return f;
        };
    }

    private Runnable each = () -> { };

    private void turnTo(float yaw) {
        mc.player.setYRot(yaw);
        mc.player.setXRot(0);
    }

    /** Animal and head held at exact directions, whatever the game does with them. */
    private void pin(float animal, float head) {
        turnTo(head);
        mc.player.yHeadRot = mc.player.yHeadRotO = head;
        if (mc.player.getVehicle() instanceof net.minecraft.world.entity.LivingEntity v) v.yBodyRot = v.yBodyRotO = v.yHeadRot = v.yHeadRotO = animal;
    }

    private void log(String what) {
        var v = mc.player.getVehicle() instanceof net.minecraft.world.entity.LivingEntity l ? l : null;
        VrcAvatars.LOG.info("SELFTEST ride {}: animal {}, view {}, head {}, vanilla body {}, avatar body {}, against animal {}", what, v == null ? null : v.yBodyRot, mc.player.getYRot(),
                mc.player.yHeadRot, mc.player.yBodyRot, dev.vrcavatars.client.render.PlayerAvatar.bodyAgainst(mc.player, 0), v == null ? null : dev.vrcavatars.client.render.PlayerAvatar.bodyAgainst(mc.player, v.yBodyRot));
    }

    interface Adder {
        void add(String name, int ticks, Runnable r);
    }

    interface Command {
        void run(String c);
    }

    private void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (total == 0) Aside.move();
        if (++total > 20 * 420) {
            VrcAvatars.LOG.error("SELFTEST timed out in step {}", at);
            mc.stop();
            return;
        }
        if (mc.player != null) each.run();
        if (at >= 0) {
            Step s = steps.get(at);
            if (!s.until.getAsBoolean()) return;
            if (wait-- > 0) return;
            if (!s.name.isEmpty()) {
                VrcAvatars.LOG.info("SELFTEST shot {} fps {}", s.name, mc.getFps());
                Screenshot.grab(mc.gameDirectory, String.format("%02d_%s.png", at, s.name), dev.vrcavatars.client.vr.VrMode.running() ? dev.vrcavatars.client.vr.VrMode.view() : mc.getMainRenderTarget(), c -> { });
            }
        }
        if (++at >= steps.size()) return;
        wait = steps.get(at).ticks;
        steps.get(at).run.run();
    }
}
