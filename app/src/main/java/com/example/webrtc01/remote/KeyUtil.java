package com.example.webrtc01.remote;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Utility for deriving a shared AES key from a passphrase using PBKDF2-HMAC-SHA256.
 *
 * Example:
 *   byte[] key = KeyUtil.deriveKeyFromPassphrase("secret".toCharArray(), "Alice", "Bob");
 *
 * Both peers must call this with the same passphrase and usernames in the same order
 * to derive the identical key.
 */
public final class KeyUtil {
    private KeyUtil() {}

    // Recommended parameters
    private static final int ITERATIONS = 100_000;   // PBKDF2 iterations
    private static final int KEY_LEN_BYTES = 32;     // 256-bit AES key

    /**
     * Derives a symmetric AES key from a shared passphrase and two usernames.
     *
     * @param passphrase the shared passphrase (char[] for security)
     * @param usernameA  one participant's username
     * @param usernameB  other participant's username
     * @return 32-byte (256-bit) AES key
     */
    public static byte[] deriveKeyFromPassphrase(char[] passphrase, String usernameA, String usernameB) throws Exception {
        // Build a deterministic salt per user pair (order matters!)
        String pair = usernameA + ":" + usernameB;
        byte[] salt = MessageDigest.getInstance("SHA-256").digest(pair.getBytes(StandardCharsets.UTF_8));

        // Derive key using PBKDF2WithHmacSHA256
        PBEKeySpec spec = new PBEKeySpec(passphrase, salt, ITERATIONS, KEY_LEN_BYTES * 8);
        SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] key = skf.generateSecret(spec).getEncoded();
        spec.clearPassword(); // wipe passphrase from memory

        return key;
    }
}
