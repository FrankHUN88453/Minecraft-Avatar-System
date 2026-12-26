package dev.vrcavatars.client.dev;

import dev.vrcavatars.client.VrcClient;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

final class MirrorSteps {
    static void add(SelfTest.Adder step, SelfTest.Command cmd) {
        Minecraft mc = Minecraft.getInstance();
        step.add("mirror_pane", 60, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            cmd.run("time set 6000");
            cmd.run("gamerule doMobSpawning false");
            cmd.run("kill @e[type=!player]");
            cmd.run("fill 0 -60 0 20 -50 20 air");
            cmd.run("fill 4 -60 14 14 -56 14 quartz_block");
            cmd.run("fill 6 -60 12 12 -58 12 vrcavatars:mirror_pane[east=true,west=true]");
            cmd.run("setblock 6 -60 6 oak_log");
            cmd.run("setblock 12 -60 5 water");
            cmd.run("setblock 11 -60 8 chest");
            cmd.run("summon pig 7.5 -60 8.5 {NoAI:1b}");
            cmd.run("tp @s 9.5 -60 8.5 0 5");
        });
        step.add("mirror_angle", 30, () -> cmd.run("tp @s 5.5 -60 9 -50 5"));
        step.add("mirror_third", 30, () -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            cmd.run("tp @s 9.5 -60 9.5 20 10");
        });
        step.add("mirror_rain", 60, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            VrcClient.settings().mirrorParticles = true;
            cmd.run("setblock 8 -60 7 campfire");
            cmd.run("weather rain");
            cmd.run("tp @s 9.5 -60 8.5 0 5");
            VrcClient.settings().mirrorDistance = 64;
        });
        step.add("mirror_rain2", 200, () -> cmd.run("particle minecraft:heart 9.5 -58.5 8.5 1.5 0.8 0.6 0 60 force"));
        step.add("mirror_rain_off", 60, () -> {
            VrcClient.settings().mirrorParticles = false;
            VrcClient.settings().mirrorDistance = 8;
        });
        step.add("mirror_nested", 80, () -> {
            cmd.run("weather clear");
            VrcClient.settings().mirrorParticles = true;
            VrcClient.settings().mirrorDistance = 24;
            VrcClient.settings().mirrorInMirror = true;
            cmd.run("fill 6 -60 5 12 -58 5 vrcavatars:mirror_pane[east=true,west=true]");
            cmd.run("tp @s 8 -60 9.5 -12 3");
        });
        step.add("mirror_nested_angle", 40, () -> cmd.run("tp @s 7 -60 7 -35 5"));
        step.add("mirror_nested_off", 40, () -> {
            dev.vrcavatars.VrcAvatars.LOG.info("SELFTEST nested levels {}", dev.vrcavatars.client.mirror.Reflections.deepest);
            VrcClient.settings().mirrorEndless = true;
            cmd.run("tp @s 9.5 -60 9.5 -4 2");
            dev.vrcavatars.VrcAvatars.LOG.info("SELFTEST fps with nested mirrors {}", mc.getFps());
        });
        step.add("mirror_nested_flat", 30, () -> {
            dev.vrcavatars.VrcAvatars.LOG.info("SELFTEST endless levels {} fps {}", dev.vrcavatars.client.mirror.Reflections.deepest, mc.getFps());
            VrcClient.settings().mirrorEndless = false;
            VrcClient.settings().mirrorInMirror = false;
        });
        step.add("mirror_nested_done", 5, () -> {
            VrcClient.settings().mirrorInMirror = true;
            cmd.run("fill 6 -60 5 12 -58 5 air");
        });
        for (int[] t : new int[][]{{2000, -90}, {12700, 90}, {18000, 90}}) step.add("mirror_sky_" + t[0], 40, () -> {
            cmd.run("time set " + t[0]);
            cmd.run("fill 4 -60 14 14 -56 14 air");
            cmd.run("fill 6 -60 12 12 -58 12 air");
            // across the sun's path, so that mirror and real sky can be compared side by side
            cmd.run("fill 10 -60 8 10 -57 12 vrcavatars:mirror_pane[north=true,south=true]");
            cmd.run(t[1] > 0 ? "tp @s 13.5 -60 11 80 -25" : "tp @s 7.5 -60 11 -80 -25");
        });
        step.add("mirror_uneven", 60, () -> {
            cmd.run("time set 6000");
            cmd.run("fill 0 -60 0 20 -50 20 air");
            cmd.run("fill 4 -60 14 14 -56 14 vrcavatars:mirror_pane[east=true,west=true]");
            cmd.run("fill 2 -60 5 16 -54 5 chiseled_quartz_block");
            cmd.run("tp @s 9.5 -60 11 0 0");
        });
        step.add("mirror_corner", 80, () -> {
            cmd.run("time set 13500");
            cmd.run("fill 0 -60 0 20 -50 20 air");
            cmd.run("fill 4 -60 14 14 -56 14 vrcavatars:mirror_pane[east=true,west=true]");
            cmd.run("fill 4 -60 4 4 -56 13 vrcavatars:mirror_pane[north=true,south=true]");
            cmd.run("tp @s 8 -60 10 45 0");
            dev.vrcavatars.client.mirror.Reflections.blank = 0;
        });
        step.add("mirror_room", 80, () -> {
            dev.vrcavatars.VrcAvatars.LOG.info("SELFTEST corner: blank {} fps {}", dev.vrcavatars.client.mirror.Reflections.blank, mc.getFps());
            cmd.run("fill 14 -60 4 14 -56 13 vrcavatars:mirror_pane[north=true,south=true]");
            dev.vrcavatars.client.mirror.Reflections.blank = 0;
        });
        step.add("mirror_room_endless", 60, () -> {
            dev.vrcavatars.VrcAvatars.LOG.info("SELFTEST three sides: blank {} fps {}", dev.vrcavatars.client.mirror.Reflections.blank, mc.getFps());
            VrcClient.settings().mirrorEndless = true;
            dev.vrcavatars.client.mirror.Reflections.blank = 0;
        });
        step.add("mirror_room_done", 5, () -> {
            dev.vrcavatars.VrcAvatars.LOG.info("SELFTEST three sides, endless: blank {} fps {}", dev.vrcavatars.client.mirror.Reflections.blank, mc.getFps());
            VrcClient.settings().mirrorEndless = false;
            cmd.run("time set 6000");
            cmd.run("fill 0 -60 0 20 -50 20 air");
            cmd.run("fill 4 -60 14 14 -56 14 quartz_block");
        });
        step.add("mirror_wall", 40, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            cmd.run("fill 6 -60 12 12 -58 12 air");
            cmd.run("item replace entity @s weapon.mainhand with vrcavatars:wall_mirror");
            cmd.run("tp @s 9.5 -60 11.5 0 10");
        });
        step.add("mirror_wall_early", 8, () -> {
            var hit = new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(9.5, -58.5, 14), net.minecraft.core.Direction.NORTH, new net.minecraft.core.BlockPos(9, -59, 14), false);
            mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
            cmd.run("item replace entity @s weapon.mainhand with air");
            cmd.run("tp @s 9.5 -60 9.8 0 5");
        });
        step.add("mirror_wall_placed", 40, () -> {
            for (var e : mc.level.entitiesForRendering()) dev.vrcavatars.VrcAvatars.LOG.info("SELFTEST entity {}", e);
        });
        step.add("mirror_break", 4, () -> {
            for (var e : mc.level.entitiesForRendering()) if (e instanceof dev.vrcavatars.mirror.WallMirror) mc.gameMode.attack(mc.player, e);
        });
    }
}
