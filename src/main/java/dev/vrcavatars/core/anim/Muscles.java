package dev.vrcavatars.core.anim;

import dev.vrcavatars.core.model.HumanBone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Unity's humanoid "muscles" as rotations around avatar axes (X = avatar's left, Y = up, Z = forward) relative to the T-pose.
 * Ranges are Unity's defaults; {@code rest} is the muscle angle of the T-pose itself.
 */
public final class Muscles {
    public record Muscle(String name, HumanBone bone, int axis, float sign, float min, float max, float rest) {
        public float angle(float v) {
            return (float) Math.toRadians(((v >= 0 ? v * max : -v * min) - rest) * sign);
        }
    }

    public static final List<Muscle> ALL = new ArrayList<>();
    private static final Map<String, Integer> IDS = new HashMap<>();
    private static final int X = 0, Y = 1, Z = 2;

    static {
        torso("Spine", HumanBone.SPINE, " Front-Back", " Left-Right", " Twist Left-Right", 40);
        torso("Chest", HumanBone.CHEST, " Front-Back", " Left-Right", " Twist Left-Right", 40);
        torso("UpperChest", HumanBone.UPPER_CHEST, " Front-Back", " Left-Right", " Twist Left-Right", 20);
        torso("Neck", HumanBone.NECK, " Nod Down-Up", " Tilt Left-Right", " Turn Left-Right", 40);
        torso("Head", HumanBone.HEAD, " Nod Down-Up", " Tilt Left-Right", " Turn Left-Right", 40);
        for (int side = 0; side < 2; side++) {
            String s = side == 0 ? "Left " : "Right ", u = side == 0 ? "Left" : "Right";
            float m = side == 0 ? 1 : -1;
            add(s + "Upper Leg Front-Back", b(u + "UpperLeg"), X, 1, -90, 50, 30);
            add(s + "Upper Leg In-Out", b(u + "UpperLeg"), Z, m, -60, 60, 0);
            add(s + "Upper Leg Twist In-Out", b(u + "UpperLeg"), Y, m, -60, 60, 0);
            add(s + "Lower Leg Stretch", b(u + "LowerLeg"), X, -1, -80, 80, 80);
            add(s + "Lower Leg Twist In-Out", b(u + "LowerLeg"), Y, m, -90, 90, 0);
            add(s + "Foot Up-Down", b(u + "Foot"), X, 1, -50, 50, 0);
            add(s + "Foot Twist In-Out", b(u + "Foot"), Y, m, -30, 30, 0);
            add(s + "Toes Up-Down", b(u + "Toes"), X, 1, -50, 50, 0);
            add(s + "Shoulder Down-Up", b(u + "Shoulder"), Z, m, -15, 30, 0);
            add(s + "Shoulder Front-Back", b(u + "Shoulder"), Y, m, -15, 15, 0);
            add(s + "Arm Down-Up", b(u + "UpperArm"), Z, m, -60, 100, 40);
            add(s + "Arm Front-Back", b(u + "UpperArm"), Y, m, -100, 100, 30);
            add(s + "Arm Twist In-Out", b(u + "UpperArm"), X, -1, -90, 90, 0);
            add(s + "Forearm Stretch", b(u + "LowerArm"), Y, m, -80, 80, 80);
            add(s + "Forearm Twist In-Out", b(u + "LowerArm"), X, -1, -90, 90, 0);
            add(s + "Hand Down-Up", b(u + "Hand"), Z, m, -80, 80, 0);
            add(s + "Hand In-Out", b(u + "Hand"), Y, m, -40, 40, 0);
            String h = u + "Hand.";
            add(h + "Thumb.1 Stretched", b(s + "Thumb Proximal"), Y, -m, -20, 20, 0);
            add(h + "Thumb.Spread", b(s + "Thumb Proximal"), Z, m, -25, 25, 0);
            add(h + "Thumb.2 Stretched", b(s + "Thumb Intermediate"), Y, -m, -40, 35, 20);
            add(h + "Thumb.3 Stretched", b(s + "Thumb Distal"), Y, -m, -40, 35, 20);
            String[] fingers = {"Index", "Middle", "Ring", "Little"};
            float[] spread = {20, 7.5f, 7.5f, 20};
            for (int f = 0; f < 4; f++) {
                add(h + fingers[f] + ".1 Stretched", b(s + fingers[f] + " Proximal"), Z, m, -50, 50, 33);
                add(h + fingers[f] + ".Spread", b(s + fingers[f] + " Proximal"), Y, f < 2 ? -m : m, -spread[f], spread[f], 0);
                add(h + fingers[f] + ".2 Stretched", b(s + fingers[f] + " Intermediate"), Z, m, -45, 45, 29);
                add(h + fingers[f] + ".3 Stretched", b(s + fingers[f] + " Distal"), Z, m, -45, 45, 29);
            }
        }
    }

    private static HumanBone b(String n) {
        return java.util.Objects.requireNonNull(HumanBone.of(n), n);
    }

    private static void torso(String n, HumanBone b, String nod, String tilt, String turn, float r) {
        add(n + nod, b, X, -1, -r, r, 0);
        add(n + tilt, b, Z, 1, -r, r, 0);
        add(n + turn, b, Y, -1, -r, r, 0);
    }

    private static void add(String n, HumanBone b, int axis, float sign, float min, float max, float rest) {
        IDS.put(n, ALL.size());
        ALL.add(new Muscle(n, b, axis, sign, min, max, rest));
    }

    public static int id(String name) {
        return IDS.getOrDefault(name, -1);
    }

    public static boolean finger(HumanBone b) {
        return b.ordinal() >= HumanBone.L_THUMB1.ordinal();
    }

    private Muscles() {
    }
}
