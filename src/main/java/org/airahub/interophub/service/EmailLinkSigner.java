package org.airahub.interophub.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signs and checks the token in email preference links (email template
 * design, Section 4.3): the normalized address plus an HMAC-SHA256 of the
 * address and its purpose. Tokens don't expire, so a footer link in an old
 * email keeps working; whoever holds one can manage that address's email, the
 * same as whoever reads its inbox.
 */
public final class EmailLinkSigner {

    static final String PURPOSE = "email-preferences";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final byte[] secret;

    public EmailLinkSigner(byte[] secret) {
        if (secret == null || secret.length < 16) {
            throw new IllegalArgumentException("The email link secret must be at least 16 bytes.");
        }
        this.secret = secret.clone();
    }

    /** The token for an address; the address is normalized first. */
    public String token(String email) {
        String normalized = EsNormalizer.normalizeEmail(email);
        if (normalized == null) {
            throw new IllegalArgumentException("A valid email address is required.");
        }
        return ENCODER.encodeToString(normalized.getBytes(StandardCharsets.UTF_8)) + "."
                + ENCODER.encodeToString(mac(normalized));
    }

    /** The normalized address a token was made for, or empty when the token is missing, malformed or forged. */
    public Optional<String> verify(String token) {
        if (token == null) {
            return Optional.empty();
        }
        int dot = token.indexOf('.');
        if (dot <= 0 || dot == token.length() - 1) {
            return Optional.empty();
        }
        try {
            String email = new String(DECODER.decode(token.substring(0, dot)), StandardCharsets.UTF_8);
            byte[] given = DECODER.decode(token.substring(dot + 1));
            String normalized = EsNormalizer.normalizeEmail(email);
            if (normalized == null || !normalized.equals(email)) {
                return Optional.empty();
            }
            return MessageDigest.isEqual(given, mac(normalized)) ? Optional.of(normalized) : Optional.empty();
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private byte[] mac(String normalizedEmail) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal((PURPOSE + "\n" + normalizedEmail).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HmacSHA256 is not available.", ex);
        }
    }
}
