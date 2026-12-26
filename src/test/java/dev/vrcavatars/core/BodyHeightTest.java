package dev.vrcavatars.core;

import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.BodyHeight;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BodyHeightTest {
    private static AvatarModel tall(float metres) {
        AvatarModel m = new AvatarModel();
        m.height = metres;
        return m;
    }

    @Test void startsAtTheAvatarsOwnHeight() {
        assertEquals(194, BodyHeight.of(Map.of(), tall(1.94f)));
        assertEquals(1.94f, BodyHeight.scale(Map.of(), tall(1.94f)) * 1.94f, 1e-4f);
        assertEquals(150, BodyHeight.of(Map.of(), tall(0.8f)));
        assertEquals(220, BodyHeight.of(Map.of(), tall(5)));
        assertEquals(180, BodyHeight.own(null));
    }

    @Test void theOldFactorIsForgotten() {
        assertEquals(194, BodyHeight.of(Map.of("size", 2.8293753f), tall(1.94f)));
    }

    @Test void chosenHeightCountsWithinLimits() {
        assertEquals(1.7f, BodyHeight.scale(Map.of(BodyHeight.KEY, 170f), tall(1.94f)) * 1.94f, 1e-4f);
        assertEquals(300, BodyHeight.of(Map.of(BodyHeight.KEY, 1e9f), tall(1.94f)));
        assertEquals(50, BodyHeight.of(Map.of(BodyHeight.KEY, -3f), tall(1.94f)));
        assertEquals(194, BodyHeight.of(Map.of(BodyHeight.KEY, Float.NaN), tall(1.94f)));
    }
}
