package dev.vrcavatars.net;

import net.minecraftforge.common.ForgeConfigSpec;

/** Limits a server owner can set, in the world's serverconfig folder. */
public final class ServerConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED, VOICE;
    public static final ForgeConfigSpec.IntValue MAX_MIB, UPLOAD_KIB, DOWNLOAD_KIB, STORAGE_MIB, VOICE_DISTANCE;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        ENABLED = b.comment("Let players see each other's avatars").define("enabled", true);
        MAX_MIB = b.comment("Largest avatar in MiB").defineInRange("maxAvatarMiB", 24, 1, 64);
        UPLOAD_KIB = b.comment("Upload speed per player in KiB per second").defineInRange("uploadKiBps", 1024, 64, 65536);
        DOWNLOAD_KIB = b.comment("Download speed per player in KiB per second").defineInRange("downloadKiBps", 2048, 64, 65536);
        STORAGE_MIB = b.comment("Disk space for stored avatars in MiB; the ones unused for longest are deleted first").defineInRange("storageMiB", 1024, 32, 1 << 20);
        VOICE = b.comment("Let players nearby talk to each other").define("voiceChat", true);
        VOICE_DISTANCE = b.comment("How far voices carry, in blocks").defineInRange("voiceDistance", 32, 4, 128);
        SPEC = b.build();
    }

    public static int maxBytes() {
        return (MAX_MIB.get() << 20) + 64;
    }

    private ServerConfig() {
    }
}
