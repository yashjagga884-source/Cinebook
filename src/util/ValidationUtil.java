package util;

import java.util.Locale;

/** Shared input validation helpers for CineBook domain and CLI workflows. */
public final class ValidationUtil {
    private ValidationUtil() { }

    public static boolean isValidEmail(String email) {
        return email != null && email.trim().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    }

    public static String normalizeId(String id) {
        return id == null ? "" : id.trim().toUpperCase(Locale.ROOT);
    }

    public static boolean isValidSeatLayout(String layout) {
        if (layout == null) {
            return false;
        }
        String[] parts = layout.trim().toLowerCase(Locale.ROOT).split("x", -1);
        if (parts.length != 2) {
            return false;
        }
        try {
            int rows = Integer.parseInt(parts[0].trim());
            int cols = Integer.parseInt(parts[1].trim());
            return rows >= 1 && rows <= 26 && cols >= 1 && cols <= 50;
        } catch (NumberFormatException ex) {
            return false;
        }
    }
}
