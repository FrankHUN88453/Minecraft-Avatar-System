package dev.vrcavatars.core.net;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

/**
 * Avatars leave their owner's computer only encrypted (AES-GCM). Other players keep the encrypted file; the key comes from the server
 * each time they meet and is never written to disk. This stops casual copying; somebody who takes the running game apart can still
 * reach what it displays, as with any game.
 */
public final class AvatarCrypt {
    public static final int KEY = 32;
    private static final int MAGIC = 0x56524331, OVERHEAD = 4 + 16;

    /** One key per avatar and owner. It encrypts exactly one file, which is what makes the fixed nonce below safe. */
    public static byte[] key(byte[] secret, String avatarHash) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(secret, "HmacSHA256"));
            return m.doFinal(("avatar:" + avatarHash).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static byte[] encrypt(byte[] plain, byte[] key) throws IOException {
        byte[] c = run(Cipher.ENCRYPT_MODE, plain, 0, key);
        return ByteBuffer.allocate(c.length + 4).putInt(MAGIC).put(c).array();
    }

    public static byte[] decrypt(byte[] data, byte[] key) throws IOException {
        if (data.length < OVERHEAD || ByteBuffer.wrap(data).getInt() != MAGIC) throw new IOException("Not an encrypted avatar");
        return run(Cipher.DECRYPT_MODE, data, 4, key);
    }

    private static byte[] run(int mode, byte[] in, int from, byte[] key) throws IOException {
        if (key.length != KEY) throw new IOException("Bad key");
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, Arrays.copyOf("vrcavatars".getBytes(StandardCharsets.US_ASCII), 12)));
            return c.doFinal(in, from, in.length - from);
        } catch (GeneralSecurityException e) {
            throw new IOException("Avatar could not be decrypted", e);
        }
    }

    private AvatarCrypt() {
    }
}
