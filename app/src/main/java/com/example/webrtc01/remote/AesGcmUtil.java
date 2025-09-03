package com.example.webrtc01.remote;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * AES/GCM/NoPadding helper for encryption/decryption.
 *
 * Usage:
 *   byte[] cipher = AesGcmUtil.encrypt(key, plaintext, null);
 *   byte[] plain  = AesGcmUtil.decrypt(key, cipher, null);
 *
 * Input order is always: (key, data, aad)
 */
public final class AesGcmUtil {
    private AesGcmUtil() {}

    // GCM defaults
    private static final int IV_LEN_BYTES = 12;     // 96-bit IV
    private static final int TAG_LEN_BITS = 128;    // 16-byte auth tag

    /**
     * Encrypts plaintext with AES-GCM.
     * Returns: iv || ciphertext || tag
     *
     * @param key   AES key (16, 24, or 32 bytes)
     * @param plain plaintext bytes
     * @param aad   optional additional authenticated data (may be null)
     */
    public static byte[] encrypt(byte[] key, byte[] plain, byte[] aad) throws Exception {
        byte[] iv = new byte[IV_LEN_BYTES];
        new SecureRandom().nextBytes(iv); // Random IV for each encryption

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        SecretKeySpec ks = new SecretKeySpec(key, "AES");
        GCMParameterSpec spec = new GCMParameterSpec(TAG_LEN_BITS, iv);
        cipher.init(Cipher.ENCRYPT_MODE, ks, spec);
        if (aad != null) cipher.updateAAD(aad);

        byte[] ct = cipher.doFinal(plain);

        // Concatenate iv + ciphertext
        byte[] out = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, out, 0, iv.length);
        System.arraycopy(ct, 0, out, iv.length, ct.length);
        return out;
    }

    /**
     * Decrypts AES-GCM ciphertext.
     * Expects input = iv || ciphertext || tag
     *
     * @param key              AES key
     * @param ivAndCipherText  combined IV + ciphertext
     * @param aad              optional AAD (same as used in encrypt)
     */
    public static byte[] decrypt(byte[] key, byte[] ivAndCipherText, byte[] aad) throws Exception {
        if (ivAndCipherText.length < IV_LEN_BYTES) {
            throw new IllegalArgumentException("Invalid cipher text: too short");
        }

        byte[] iv = Arrays.copyOfRange(ivAndCipherText, 0, IV_LEN_BYTES);
        byte[] ct = Arrays.copyOfRange(ivAndCipherText, IV_LEN_BYTES, ivAndCipherText.length);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        SecretKeySpec ks = new SecretKeySpec(key, "AES");
        GCMParameterSpec spec = new GCMParameterSpec(TAG_LEN_BITS, iv);
        cipher.init(Cipher.DECRYPT_MODE, ks, spec);
        if (aad != null) cipher.updateAAD(aad);

        return cipher.doFinal(ct);
    }
}
