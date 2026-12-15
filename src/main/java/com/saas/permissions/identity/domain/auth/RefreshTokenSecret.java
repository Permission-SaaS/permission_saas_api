package com.saas.permissions.identity.domain.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * The refresh token as the client holds it: 32 random bytes (256 bits) in Base64URL, with no meaning of its own. Only
 * its {@link #hash()} is stored.
 *
 * <p>
 * SHA-256, and not BCrypt as for passwords: a password is short and guessable, so its hash must be slow to brute-force;
 * this value is random and too long to guess, so a fast hash is enough, and being deterministic lets the refresh find
 * the token by its hash with one index lookup.
 *
 * @param value the token sent in the cookie
 */
public record RefreshTokenSecret(String value) {

    private static final int RANDOM_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    public static RefreshTokenSecret generate() {
        byte[] bytes = new byte[RANDOM_BYTES];
        RANDOM.nextBytes(bytes);
        return new RefreshTokenSecret(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    /** The SHA-256 of the value, as 64 hexadecimal characters. */
    public String hash() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime ships SHA-256", e);
        }
    }

    /** Keeps the token out of logs and exception messages. */
    @Override
    public String toString() {
        return "RefreshTokenSecret[value=***]";
    }
}
