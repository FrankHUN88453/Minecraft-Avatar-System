package dev.vrcavatars.core;

import org.junit.jupiter.api.Assumptions;

import java.nio.file.*;

/** Real packages are not in the repo; tests that need them are skipped unless VRCAVATARS_TEST_DIR is set. */
final class TestAvatars {
    static Path archer() { return find("Cyber Archer V1.01 PC.unitypackage"); }

    static Path kyoko() { return find("Cyber Kyoko V1.0 PC.unitypackage"); }

    private static Path find(String name) {
        String d = System.getenv("VRCAVATARS_TEST_DIR");
        Assumptions.assumeTrue(d != null && Files.exists(Path.of(d, name)), "test avatar not available");
        return Path.of(d, name);
    }
}
