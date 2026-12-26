package dev.vrcavatars.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What the player chose; kept in config/vrcavatars/settings.json. */
public final class ClientSettings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Id of the avatar in use, or empty. */
    public String selected = "";
    /** Values per avatar id. */
    public Map<String, Map<String, Float>> values = new HashMap<>();
    /** Edited radial menus per avatar id; missing means the avatar's own menu. */
    public Map<String, RadialMenu> menus = new HashMap<>();
    /** Where the radial menu was left, per avatar id: positions of the submenus, and last the page. */
    public Map<String, List<Integer>> places = new HashMap<>();
    /** Sending the converted avatar to servers is opt-in. */
    public boolean share = false;
    public boolean showOthers = true;
    public Set<String> hidden = new HashSet<>();
    public boolean firstPersonArms = true;
    /** How strongly hair, ears and tails swing when players move; 1 is normal. */
    public float physics = 1;
    /** Light level 0..15 that avatars have at least. */
    public float avatarLight = 7;

    /** The microphone starts muted, so that nobody is overheard before they know about it. */
    public boolean voice = true, micMuted = true;
    /** Name of the microphone as the sound driver gives it; empty for the system's default. */
    public String microphone = "";
    public float micGain = 1, voiceVolume = 1;
    /** Loudness in decibels from which sound counts as speech. */
    public float micThreshold = -40;
    /** Volume per player id. */
    public Map<String, Float> voiceVolumes = new HashMap<>();

    /** In VR: hotbar on the left arm, and one's own body seen from inside. */
    public boolean vrHotbar = true, vrBody = true;
    /** Sitting on a chair; and whether the controllers stay on even if Vivecraft is set to its seated mode. */
    public boolean vrSitting, vrControllers = true;
    /** The left trigger places and uses instead of teleporting; read when VR starts. */
    public boolean vrTrigger = true;
    public float vrHotbarSize = 1;
    /** Height in VR in centimetres per avatar id, where it differs from the avatar's own; and how large held things are at 180 cm. */
    public Map<String, Integer> vrHeights = new HashMap<>();
    public float vrItemSize = 0.6f;

    public boolean mirrorParticles = true, mirrorInMirror = true, mirrorEndless;
    /** How far mirrors show the world, in blocks. */
    public int mirrorDistance = 24;

    public static ClientSettings load(Path file) {
        try {
            if (Files.exists(file)) {
                ClientSettings s = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), ClientSettings.class);
                if (s != null) return s.clean();
                throw new JsonParseException("empty");
            }
        } catch (IOException | JsonParseException e) {
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // keeping the damaged copy is only a courtesy
            }
        }
        return new ClientSettings();
    }

    private ClientSettings clean() {
        if (selected == null) selected = "";
        if (values == null) values = new HashMap<>();
        if (hidden == null) hidden = new HashSet<>();
        if (places == null) places = new HashMap<>();
        places.values().removeIf(l -> l == null || l.contains(null));
        if (menus == null) menus = new HashMap<>();
        menus.values().removeIf(java.util.Objects::isNull);
        menus.values().forEach(m -> m.clean(0));
        values.values().removeIf(java.util.Objects::isNull);
        values.values().forEach(m -> m.values().removeIf(v -> v == null || !Float.isFinite(v)));
        if (microphone == null) microphone = "";
        if (voiceVolumes == null) voiceVolumes = new HashMap<>();
        voiceVolumes.values().removeIf(v -> v == null || !Float.isFinite(v));
        voiceVolumes.replaceAll((k, v) -> limit(v, 0, 2, 1));
        vrHotbarSize = limit(vrHotbarSize, 0.6f, 1.6f, 1);
        if (vrHeights == null) vrHeights = new HashMap<>();
        vrHeights.values().removeIf(v -> v == null || v < 150 || v > 220);
        vrItemSize = limit(vrItemSize, 0.2f, 1, 0.6f);
        physics = limit(physics, 0, 2, 1);
        avatarLight = limit(avatarLight, 0, 15, 7);
        micGain = limit(micGain, 0, 4, 1);
        voiceVolume = limit(voiceVolume, 0, 2, 1);
        micThreshold = limit(micThreshold, -70, 0, -40);
        mirrorDistance = Math.max(8, Math.min(64, mirrorDistance));
        return this;
    }

    private static float limit(float v, float lo, float hi, float def) {
        return Float.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : def;
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    public Map<String, Float> of(String hash) {
        return values.computeIfAbsent(hash, k -> new HashMap<>());
    }
}
