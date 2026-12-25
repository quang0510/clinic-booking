package com.clinic.booking.util;

import java.util.Locale;

/**
 * Tiện ích xử lý ký tự đặc biệt cho truy vấn SQL LIKE (%, _, \) để chống LIKE wildcard injection.
 */
public final class SqlLikeUtils {

    public static final char ESCAPE_CHAR = '\\';

    private SqlLikeUtils() {
    }

    public static String escapeLike(String raw) {
        if (raw == null) {
            return null;
        }
        return raw
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    public static String toContainsPattern(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return "%" + escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%";
    }
}
