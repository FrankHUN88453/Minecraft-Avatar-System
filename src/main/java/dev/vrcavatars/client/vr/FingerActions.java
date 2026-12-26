package dev.vrcavatars.client.vr;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.vrcavatars.VrcAvatars;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Adds finger tracking to the input files Vivecraft writes for SteamVR, and puts placing and using on the left trigger. */
public final class FingerActions {
    public static final String LEFT = "/actions/global/in/vrcavatars_left_fingers", RIGHT = "/actions/global/in/vrcavatars_right_fingers";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static void add(Path folder) {
        try {
            Path manifest = folder.resolve("action_manifest.json");
            JsonObject m = read(manifest);
            JsonArray actions = m.getAsJsonArray("actions");
            for (var a : actions) if (LEFT.equals(a.getAsJsonObject().get("name").getAsString())) return;
            actions.add(action(LEFT, "left"));
            actions.add(action(RIGHT, "right"));
            if (m.has("localization")) for (var l : m.getAsJsonArray("localization")) {
                l.getAsJsonObject().addProperty(LEFT, "Left Fingers");
                l.getAsJsonObject().addProperty(RIGHT, "Right Fingers");
            }
            write(manifest, m);
            for (String f : new String[]{"oculus_defaults.json", "knuckles_defaults.json", "vive_defaults.json", "wmr_defaults.json", "cosmos_defaults.json"}) {
                Path p = folder.resolve(f);
                if (!Files.exists(p)) continue;
                JsonObject b = read(p), sets = b.getAsJsonObject("bindings");
                if (sets == null) continue;
                if (!sets.has("/actions/global")) sets.add("/actions/global", new JsonObject());
                JsonObject g = sets.getAsJsonObject("/actions/global");
                JsonArray s = g.has("skeleton") ? g.getAsJsonArray("skeleton") : new JsonArray();
                s.add(source(LEFT, "left"));
                s.add(source(RIGHT, "right"));
                g.add("skeleton", s);
                if (dev.vrcavatars.client.VrcClient.settings().vrTrigger) trigger(sets);
                write(p, b);
            }
            VrcAvatars.LOG.info("Finger tracking was added to the VR inputs");
        } catch (IOException | RuntimeException e) {
            // Vivecraft works as before, only without fingers
            VrcAvatars.LOG.warn("Finger tracking could not be added to the VR inputs", e);
        }
    }

    /** Vivecraft teleports with the left trigger; here it places blocks and uses things, like the right mouse button. */
    static void trigger(JsonObject sets) {
        JsonObject game = sets.getAsJsonObject("/actions/ingame");
        if (game == null || !game.has("sources")) return;
        JsonArray kept = new JsonArray();
        boolean freed = false;
        for (var e : game.getAsJsonArray("sources")) {
            JsonObject o = e.getAsJsonObject();
            if ("/user/hand/left/input/trigger".equals(o.get("path").getAsString()) && o.toString().contains("vivecraft.key.teleport")) freed = true;
            else kept.add(o);
        }
        if (!freed) return;
        JsonObject output = new JsonObject(), inputs = new JsonObject(), source = new JsonObject();
        output.addProperty("output", "/actions/ingame/in/key.use");
        inputs.add("click", output);
        source.add("inputs", inputs);
        source.addProperty("mode", "button");
        source.addProperty("path", "/user/hand/left/input/trigger");
        kept.add(source);
        game.add("sources", kept);
    }

    private static JsonObject action(String name, String side) {
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("requirement", "optional");
        o.addProperty("type", "skeleton");
        o.addProperty("skeleton", "/skeleton/hand/" + side);
        return o;
    }

    private static JsonObject source(String name, String side) {
        JsonObject o = new JsonObject();
        o.addProperty("output", name);
        o.addProperty("path", "/user/hand/" + side + "/input/skeleton/" + side);
        return o;
    }

    private static JsonObject read(Path p) throws IOException {
        return GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), JsonObject.class);
    }

    private static void write(Path p, JsonObject o) throws IOException {
        Files.writeString(p, GSON.toJson(o), StandardCharsets.UTF_8);
    }

    private FingerActions() {
    }
}
