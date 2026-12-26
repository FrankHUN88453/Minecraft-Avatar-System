package dev.vrcavatars.client.vr;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class FingerActionsTest {
    @Test void leftTriggerPlacesInsteadOfTeleporting() throws Exception {
        Path jar = Path.of("libs/vivecraft-1.3.19.jar");
        Assumptions.assumeTrue(Files.exists(jar));
        try (ZipFile z = new ZipFile(jar.toFile())) {
            for (String c : new String[]{"oculus", "knuckles", "vive", "wmr", "cosmos"}) {
                JsonObject b = new Gson().fromJson(new InputStreamReader(z.getInputStream(z.getEntry("assets/vivecraft/input/" + c + "_defaults.json")), StandardCharsets.UTF_8), JsonObject.class).getAsJsonObject("bindings");
                int before = b.getAsJsonObject("/actions/ingame").getAsJsonArray("sources").size();
                assertTrue(b.toString().contains("vivecraft.key.teleport\""), c);
                FingerActions.trigger(b);
                String s = b.toString();
                assertFalse(s.contains("vivecraft.key.teleport"), c);
                assertTrue(s.contains("{\"inputs\":{\"click\":{\"output\":\"/actions/ingame/in/key.use\"}},\"mode\":\"button\",\"path\":\"/user/hand/left/input/trigger\"}"), c);
                // only the two teleport entries are gone, one is new; grips and the rest stay
                assertEquals(before - 1, b.getAsJsonObject("/actions/ingame").getAsJsonArray("sources").size(), c);
                assertTrue(s.contains("hotbarnext") || c.equals("vive") || c.equals("wmr") || c.equals("cosmos"), c);
                FingerActions.trigger(b);
                assertEquals(s, b.toString(), "a second time changes nothing");
            }
        }
    }
}
