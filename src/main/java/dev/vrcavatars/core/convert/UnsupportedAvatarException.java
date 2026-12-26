package dev.vrcavatars.core.convert;

import java.io.IOException;

/** The package cannot be used as an avatar; {@link #key} names a translated explanation. */
public class UnsupportedAvatarException extends IOException {
    public final String key;

    public UnsupportedAvatarException(String key, String detail) {
        super(key + ": " + detail);
        this.key = key;
    }
}
