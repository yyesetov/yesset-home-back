package yessethome.kz.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * Input validation helpers. Numbers arrive as {@link BigDecimal} so that 12.5 sent for an integer
 * field becomes a readable Russian 422 instead of being silently truncated by the JSON mapper.
 */
public final class Check {

    /** Upper bound for a single money amount; keeps quantity × amount far from long overflow. */
    public static final long MAX_MONEY = 1_000_000_000_000L;

    private Check() {}

    /** Trimmed, non-empty, at most {@code max} chars. */
    public static String required(String value, int max, String field, String emptyMessage, String tooLongMessage) {
        String v = value == null ? "" : value.strip();
        if (v.isEmpty()) throw ApiException.validation(field, emptyMessage);
        if (v.length() > max) throw ApiException.validation(field, tooLongMessage);
        return v;
    }

    /** Trimmed, may be empty (returns "" for null), at most {@code max} chars. */
    public static String optional(String value, int max, String field, String tooLongMessage) {
        String v = value == null ? "" : value.strip();
        if (v.length() > max) throw ApiException.validation(field, tooLongMessage);
        return v;
    }

    /** Like {@link #optional} but keeps null as null. */
    public static String nullable(String value, int max, String field, String tooLongMessage) {
        return value == null ? null : optional(value, max, field, tooLongMessage);
    }

    public static long money(BigDecimal value, String field, String message) {
        return longInRange(value, 0, MAX_MONEY, field, message);
    }

    public static int intInRange(BigDecimal value, int min, int max, String field, String message) {
        return (int) longInRange(value, min, max, field, message);
    }

    public static long longInRange(BigDecimal value, long min, long max, String field, String message) {
        if (value == null || !isInteger(value)) throw ApiException.validation(field, message);
        if (value.compareTo(BigDecimal.valueOf(min)) < 0 || value.compareTo(BigDecimal.valueOf(max)) > 0) {
            throw ApiException.validation(field, message);
        }
        return value.longValueExact();
    }

    /** A percentage 0–100, rounded to two decimals (column type numeric(5,2)). */
    public static BigDecimal percent(BigDecimal value, String field, String message) {
        if (value == null || value.signum() < 0 || value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw ApiException.validation(field, message);
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    public static boolean isInteger(BigDecimal v) {
        return v.signum() == 0 || v.stripTrailingZeros().scale() <= 0;
    }

    /** Optional client-generated id: must be a UUID when present; otherwise a fresh one is generated. */
    public static String clientIdOrNew(String id) {
        if (id == null || id.isBlank()) return UUID.randomUUID().toString();
        try {
            return UUID.fromString(id.strip()).toString();
        } catch (IllegalArgumentException e) {
            throw ApiException.validation("id", "Неверный формат id, нужен UUID.");
        }
    }
}
