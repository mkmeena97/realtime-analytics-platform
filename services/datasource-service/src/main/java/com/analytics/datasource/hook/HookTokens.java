package com.analytics.datasource.hook;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Webhook tokens: 32 random bytes, shown to the user once. Only the SHA-256 hash is stored (like a
 * password, but a random token is long enough that a plain hash is safe) and compared in constant
 * time, so a leaked database does not reveal working tokens.
 */
public final class HookTokens {

    public static final String PREFIX = "whk_";
    private static final SecureRandom RANDOM = new SecureRandom();

    private HookTokens() {
    }

    public static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The last four characters, so people can tell which token is in use. */
    public static String hint(String token) {
        return token.substring(token.length() - 4);
    }

    public static boolean matches(String token, String storedHash) {
        if (token == null || storedHash == null || token.length() > 200) {
            return false;
        }
        return MessageDigest.isEqual(hash(token.strip()).getBytes(StandardCharsets.US_ASCII),
                storedHash.getBytes(StandardCharsets.US_ASCII));
    }
}
