package dev.vrcavatars.core.model;

/** Unity humanoid bones; {@code unity} is the name used in the FBX import settings. Parents come before children. */
public enum HumanBone {
    HIPS("Hips", null), SPINE("Spine", HIPS), CHEST("Chest", SPINE), UPPER_CHEST("UpperChest", CHEST), NECK("Neck", UPPER_CHEST), HEAD("Head", NECK),
    JAW("Jaw", HEAD), LEFT_EYE("LeftEye", HEAD), RIGHT_EYE("RightEye", HEAD),
    LEFT_UPPER_LEG("LeftUpperLeg", HIPS), LEFT_LOWER_LEG("LeftLowerLeg", LEFT_UPPER_LEG), LEFT_FOOT("LeftFoot", LEFT_LOWER_LEG), LEFT_TOES("LeftToes", LEFT_FOOT),
    RIGHT_UPPER_LEG("RightUpperLeg", HIPS), RIGHT_LOWER_LEG("RightLowerLeg", RIGHT_UPPER_LEG), RIGHT_FOOT("RightFoot", RIGHT_LOWER_LEG), RIGHT_TOES("RightToes", RIGHT_FOOT),
    LEFT_SHOULDER("LeftShoulder", UPPER_CHEST), LEFT_UPPER_ARM("LeftUpperArm", LEFT_SHOULDER), LEFT_LOWER_ARM("LeftLowerArm", LEFT_UPPER_ARM), LEFT_HAND("LeftHand", LEFT_LOWER_ARM),
    RIGHT_SHOULDER("RightShoulder", UPPER_CHEST), RIGHT_UPPER_ARM("RightUpperArm", RIGHT_SHOULDER), RIGHT_LOWER_ARM("RightLowerArm", RIGHT_UPPER_ARM), RIGHT_HAND("RightHand", RIGHT_LOWER_ARM),
    L_THUMB1("Left Thumb Proximal", LEFT_HAND), L_THUMB2("Left Thumb Intermediate", L_THUMB1), L_THUMB3("Left Thumb Distal", L_THUMB2),
    L_INDEX1("Left Index Proximal", LEFT_HAND), L_INDEX2("Left Index Intermediate", L_INDEX1), L_INDEX3("Left Index Distal", L_INDEX2),
    L_MIDDLE1("Left Middle Proximal", LEFT_HAND), L_MIDDLE2("Left Middle Intermediate", L_MIDDLE1), L_MIDDLE3("Left Middle Distal", L_MIDDLE2),
    L_RING1("Left Ring Proximal", LEFT_HAND), L_RING2("Left Ring Intermediate", L_RING1), L_RING3("Left Ring Distal", L_RING2),
    L_LITTLE1("Left Little Proximal", LEFT_HAND), L_LITTLE2("Left Little Intermediate", L_LITTLE1), L_LITTLE3("Left Little Distal", L_LITTLE2),
    R_THUMB1("Right Thumb Proximal", RIGHT_HAND), R_THUMB2("Right Thumb Intermediate", R_THUMB1), R_THUMB3("Right Thumb Distal", R_THUMB2),
    R_INDEX1("Right Index Proximal", RIGHT_HAND), R_INDEX2("Right Index Intermediate", R_INDEX1), R_INDEX3("Right Index Distal", R_INDEX2),
    R_MIDDLE1("Right Middle Proximal", RIGHT_HAND), R_MIDDLE2("Right Middle Intermediate", R_MIDDLE1), R_MIDDLE3("Right Middle Distal", R_MIDDLE2),
    R_RING1("Right Ring Proximal", RIGHT_HAND), R_RING2("Right Ring Intermediate", R_RING1), R_RING3("Right Ring Distal", R_RING2),
    R_LITTLE1("Right Little Proximal", RIGHT_HAND), R_LITTLE2("Right Little Intermediate", R_LITTLE1), R_LITTLE3("Right Little Distal", R_LITTLE2);

    public static final HumanBone[] ALL = values();
    public final String unity;
    public final HumanBone parent;

    HumanBone(String unity, HumanBone parent) {
        this.unity = unity;
        this.parent = parent;
    }

    public static HumanBone of(String unity) {
        for (HumanBone b : ALL) if (b.unity.equals(unity)) return b;
        return null;
    }
}
