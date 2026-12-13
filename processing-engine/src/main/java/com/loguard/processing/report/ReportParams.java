package com.loguard.processing.report;

import com.loguard.processing.entity.AlertStatus;
import com.loguard.processing.entity.Severity;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Locale;

/**
 * The checked parameters of a report request.
 * Defaults: the last 24 hours. Limit: 31 days. Dates are UTC.
 */
public record ReportParams(Instant from, Instant to, Severity severity, AlertStatus status) {

    public static final Duration DEFAULT_PERIOD = Duration.ofHours(24);
    public static final Duration MAX_PERIOD = Duration.ofDays(31);

    /**
     * from / to accept a date (2026-12-12) or a UTC time (2026-12-12T10:00:00Z).
     * A date-only "to" includes that whole day.
     */
    public static ReportParams parse(String from, String to, String severity, String status, Instant now) {
        Instant end = isBlank(to) ? now : parseInstant("to", to, true);
        Instant start = isBlank(from) ? end.minus(DEFAULT_PERIOD) : parseInstant("from", from, false);
        if (!start.isBefore(end)) {
            throw new ReportException(400, "bad_request", "'from' must be earlier than 'to'");
        }
        if (Duration.between(start, end).compareTo(MAX_PERIOD) > 0) {
            throw new ReportException(400, "bad_request", "The period cannot be longer than 31 days");
        }
        return new ReportParams(start, end,
                parseEnum(Severity.class, "severity", severity),
                parseEnum(AlertStatus.class, "status", status));
    }

    private static Instant parseInstant(String name, String value, boolean endOfDay) {
        String v = value.trim();
        try {
            if (v.length() == 10) {
                LocalDate day = LocalDate.parse(v);
                return (endOfDay ? day.plusDays(1) : day).atStartOfDay(ZoneOffset.UTC).toInstant();
            }
            return Instant.parse(v);
        } catch (DateTimeParseException ex) {
            throw new ReportException(400, "bad_request",
                    "'" + name + "' must be a date (2026-12-12) or a UTC time (2026-12-12T10:00:00Z)");
        }
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String name, String value) {
        if (isBlank(value)) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ReportException(400, "bad_request",
                    "Unknown " + name + ". Allowed values: " + Arrays.toString(type.getEnumConstants()));
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}