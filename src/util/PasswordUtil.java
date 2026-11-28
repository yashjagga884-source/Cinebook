package util;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Salted PBKDF2-HMAC-SHA256 password hashing with legacy compatibility. */
public final class PasswordUtil {
    private static final String PREFIX = "pbkdf2$";
    private static final int SALT_BYTES = 16;
    private static final int ITERATIONS = 65536;
    private static final int KEY_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordUtil() { }

    public static String hash(String rawPassword) {
        if (rawPassword == null || rawPassword.isEmpty()) {
            throw new IllegalArgumentException("Password cannot be empty.");
        }
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] digest = pbkdf2(rawPassword.toCharArray(), salt);
        return PREFIX + Base64.getEncoder().encodeToString(salt) + "$" + Base64.getEncoder().encodeToString(digest);
    }

    public static boolean isHashed(String stored) {
        return stored != null && (stored.startsWith(PREFIX) || isLegacyColonHash(stored));
    }

    public static boolean matches(String candidate, String stored) {
        if (candidate == null || stored == null || stored.isEmpty()) {
            return false;
        }
        if (stored.startsWith(PREFIX)) {
            String[] parts = stored.split("\\$");
            if (parts.length != 3) {
                return false;
            }
            try {
                byte[] salt = Base64.getDecoder().decode(parts[1]);
                byte[] expected = Base64.getDecoder().decode(parts[2]);
                byte[] actual = pbkdf2(candidate.toCharArray(), salt);
                return MessageDigest.isEqual(expected, actual);
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }
        if (isLegacyColonHash(stored)) {
            String[] parts = stored.split(":", 2);
            try {
                byte[] salt = Base64.getDecoder().decode(parts[0]);
                byte[] expected = Base64.getDecoder().decode(parts[1]);
                byte[] pbkdf2Actual = pbkdf2(candidate.toCharArray(), salt);
                if (MessageDigest.isEqual(expected, pbkdf2Actual)) {
                    return true;
                }
                MessageDigest sha = MessageDigest.getInstance("SHA-256");
                sha.update(salt);
                sha.update(candidate.getBytes(StandardCharsets.UTF_8));
                return MessageDigest.isEqual(expected, sha.digest());
            } catch (IllegalArgumentException | GeneralSecurityException ex) {
                return false;
            }
        }
        return MessageDigest.isEqual(
                stored.getBytes(StandardCharsets.UTF_8),
                candidate.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static boolean isLegacyColonHash(String stored) {
        String[] parts = stored.split(":", -1);
        if (parts.length != 2 || parts[0].length() != 24 || parts[1].length() != 44) {
            return false;
        }
        try {
            return Base64.getDecoder().decode(parts[0]).length == 16
                    && Base64.getDecoder().decode(parts[1]).length == 32;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static byte[] pbkdf2(char[] password, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, KEY_BITS);
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return factory.generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 unavailable.", ex);
        }
    }
}
