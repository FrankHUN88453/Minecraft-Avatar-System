package dev.vrcavatars.client.dev;

import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.client.gui.VrScreen;
import dev.vrcavatars.client.vr.VrMode;
import net.minecraft.client.Minecraft;
import org.joml.Quaternionf;

/** VR without a headset: Vivecraft's stand-in moves simulated controllers. */
final class VrSteps {
    private static double top;

    private static void state(String what) {
        Minecraft mc = Minecraft.getInstance();
        var v = VrMode.pose(mc.player, 1);
        VrcAvatars.LOG.info("SELFTEST vr {}: running {}, slot {}, head {}, left {}, right {}, yaw {} (player {}), height {}, fps {}", what, VrMode.running(), mc.player.getInventory().selected,
                v == null ? null : v.head, v == null ? null : v.left, v == null ? null : v.right, v == null ? null : v.yaw, mc.player.getYRot(), v == null ? null : v.height, mc.getFps());
    }

    static void add(SelfTest.Adder step, SelfTest.Command cmd) {
        Minecraft mc = Minecraft.getInstance();
        step.add("vr_menu", 30, () -> {
            cmd.run("time set 6000");
            cmd.run("gamerule doMobSpawning false");
            cmd.run("gamerule sendCommandFeedback false");
            String[] items = {"diamond_sword", "bow", "oak_planks 64", "torch 32", "iron_pickaxe{Damage:120}", "cooked_beef 12", "vrcavatars:mirror_pane 16", "water_bucket", "compass"};
            for (int i = 0; i < 9; i++) cmd.run("item replace entity @s hotbar." + i + " with " + items[i]);
            mc.player.getInventory().selected = 2;
            mc.setScreen(new VrScreen(null));
        });
        step.add("vr_starting", 100, () -> {
            mc.setScreen(null);
            VrcClient.settings().vrHotbar = VrcClient.settings().vrBody = true;
            cmd.run("fill 6 -60 8 12 -57 8 vrcavatars:mirror_pane[east=true,west=true]");
            cmd.run("tp @s 9.5 -60 10.5 0 0");
            VrMode.simulate();
        });
        step.add("vr_arm", 40, () -> {
            state("started");
            mc.setScreen(null);
            dev.vrcavatars.client.VrcClient.settings().voice = true;
            dev.vrcavatars.client.VrcClient.settings().micMuted = true;
            // left forearm across the chest, right hand raised
            VrMode.simulatedHand(true, 0.02f, 1.38f, -0.34f, new Quaternionf().rotationY((float) Math.toRadians(-75)));
            VrMode.simulatedHand(false, 0.38f, 1.5f, -0.3f, new Quaternionf().rotationX(0.6f));
        });
        // a particle as large as half a block between the eyes and the arm: nothing on the arm may show through it
        step.add("vr_hidden", 10, () -> cmd.run("execute at @s run particle minecraft:block_marker minecraft:stone ~0 ~1.6 ~-0.2 0 0 0 0 1 force"));
        step.add("vr_night_inventory", 60, () -> {
            cmd.run("time set 18000");
            cmd.run("gamemode survival");
            mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
        });
        step.add("vr_night_done", 5, () -> {
            mc.setScreen(null);
            cmd.run("time set 6000");
            cmd.run("gamemode creative");
        });
        step.add("vr_inventory", 60, () -> {
            VrcClient.set(VrcClient.selected(), dev.vrcavatars.core.model.BodyHeight.KEY, 300);
            mc.setScreen(new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), false));
        });
        step.add("vr_inventory_survival", 60, () -> {
            VrcAvatars.LOG.info("SELFTEST vr inventory unrest: world and picture {}", java.util.Arrays.toString(VrcClient.mine().avatar.unrest()));
            cmd.run("gamemode survival");
            mc.setScreen(null);
        });
        step.add("vr_inventory_picture", 60, () -> mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
        step.add("vr_inventory_done", 5, () -> {
            VrcAvatars.LOG.info("SELFTEST vr inventory unrest: world and picture {}", java.util.Arrays.toString(VrcClient.mine().avatar.unrest()));
            mc.setScreen(null);
            cmd.run("gamemode creative");
        });
        step.add("vr_survival", 60, () -> {
            for (String c : new String[]{"difficulty easy", "gamemode survival", "item replace entity @s armor.chest with iron_chestplate", "effect give @s absorption 60 0", "experience add @s 12 levels", "experience add @s 14 points",
                    "effect give @s hunger 2 200", "damage @s 9"}) cmd.run(c);
            VrMode.simulatedHand(true, 0.2f, 1.42f, -0.42f, new Quaternionf().rotationY((float) Math.toRadians(-85)));
        });
        step.add("vr_survival_done", 5, () -> {
            VrcAvatars.LOG.info("SELFTEST vr survival: health {} food {} level {} armour {}", mc.player.getHealth(), mc.player.getFoodData().getFoodLevel(), mc.player.experienceLevel, mc.player.getArmorValue());
            cmd.run("gamemode creative");
        });
        step.add("vr_settings", 30, () -> {
            var a = new dev.vrcavatars.client.gui.AvatarScreen(null);
            mc.setScreen(a);
            a.demoSettings(0);
        });
        step.add("vr_settings_done", 5, () -> mc.setScreen(null));
        step.add("vr_bigger", 50, () -> {
            state("own height " + VrMode.ownHeight());
            VrMode.height(220);
        });
        step.add("vr_right_grip", 20, () -> {
            state("220 cm");
            VrMode.height(150);
            VrMode.simulatedGrip(false);
        });
        step.add("vr_smaller", 40, () -> state("150 cm"));
        step.add("vr_left_grip", 20, () -> {
            state("after right grip");
            VrMode.height(VrMode.ownHeight());
            VrMode.simulatedGrip(true);
        });
        step.add("vr_left_grip2", 20, () -> {
            state("after left grip");
            VrMode.simulatedGrip(true);
        });
        step.add("vr_down", 40, () -> {
            state("after another left grip");
            VrMode.simulatedHand(true, -0.3f, 1.0f, -0.2f, new Quaternionf());
            VrMode.simulatedHand(false, 0.3f, 1.0f, -0.2f, new Quaternionf());
        });
        step.add("vr_crouch", 40, () -> {
            VrMode.height(VrMode.ownHeight());
            cmd.run("fill 0 -60 0 20 -50 20 air");
            cmd.run("fill 6 -60 14 12 -57 14 vrcavatars:mirror_pane[east=true,west=true]");
            cmd.run("fill 6 -60 6 12 -57 6 vrcavatars:mirror_pane[east=true,west=true]");
            cmd.run("fill 5 -60 6 5 -57 14 vrcavatars:mirror_pane[north=true,south=true]");
            cmd.run("fill 13 -60 6 13 -57 14 vrcavatars:mirror_pane[north=true,south=true]");
            net.minecraft.client.KeyMapping.set(mc.options.keyShift.getKey(), true);
        });
        step.add("vr_crouch_up", 40, () -> {
            state("crouch button held, crouching " + mc.player.isCrouching());
            top = mc.player.getY();
            net.minecraft.client.KeyMapping.set(mc.options.keyShift.getKey(), false);
        });
        for (int i = 0; i < 12; i++) step.add("vr_jump_watch", 1, () -> top = Math.max(top, mc.player.getY()));
        step.add("vr_jump_result", 1, () -> VrcAvatars.LOG.info("SELFTEST vr highest after standing up {} (ground -60)", top));
        step.add("vr_chair", 30, () -> {
            state("button released, crouching " + mc.player.isCrouching());
            VrMode.simulatedHead(0.3f, 1.15f, 0.2f);
            VrMode.simulatedHand(true, 0.1f, 0.85f, -0.15f, new Quaternionf());
            VrMode.simulatedHand(false, 0.5f, 0.85f, -0.15f, new Quaternionf());
        });
        step.add("vr_chair_seated", 40, () -> {
            state("sitting on a chair");
            VrMode.simulatedSeated();
        });
        step.add("vr_off", 60, () -> {
            VrcAvatars.LOG.info("SELFTEST vr controllers off: {}, sitting {}", VrMode.withoutControllers(), VrcClient.settings().vrSitting);
            state("after choosing seated");
            VrcClient.settings().vrSitting = false;
            VrMode.sit(false);
        });
        step.add("", 60, () -> VrMode.enable(false));
        step.add("desktop_settings", 30, () -> {
            var a = new dev.vrcavatars.client.gui.AvatarScreen(null);
            mc.setScreen(a);
            a.demoSettings(0);
        });
        step.add("desktop_settings_done", 5, () -> mc.setScreen(null));
        step.add("vr_sit_down", 40, () -> {
            // the headset is put on while sitting, and nothing was set
            VrMode.enable(false);
            VrcClient.settings().vrSitting = false;
        });
        step.add("vr_sit_start", 6, () -> VrMode.enable(true));
        step.add("vr_sit_head", 90, () -> {
            VrMode.simulatedHead(0.3f, 1.15f, 0.2f);
            VrMode.simulatedHand(true, 0.1f, 0.85f, -0.4f, new Quaternionf());
            VrMode.simulatedHand(false, 0.5f, 0.85f, -0.4f, new Quaternionf());
        });
        step.add("vr_off2", 60, () -> {
            state("started on a chair without telling");
            state("arms down");
            VrMode.enable(false);
        });
        step.add("vr_end", 5, () -> state("switched off"));
    }
}
