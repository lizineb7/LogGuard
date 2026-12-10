package com.loguard.common;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns one raw log line (key=value pairs) into a LogEvent.
 * Never throws: an unusable line gives Optional.empty().
 */
public class LogParser {

    static final int MAX_LENGTH = 4096;

    private static final Pattern PRI = Pattern.compile("^<\\d{1,3}>");
    private static final Pattern PAIR = Pattern.compile("(\\w+)=(\"[^\"]*\"|\\S+)");
    private static final Set<String> LEVELS = Set.of("DEBUG", "INFO", "WARN", "ERROR");

    public Optional<LogEvent> parse(String line) {
        try {
            return doParse(line);
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    private Optional<LogEvent> doParse(String line) {
        if (line == null) {
            return Optional.empty();
        }
        String raw = line.length() > MAX_LENGTH ? line.substring(0, MAX_LENGTH) : line;
        String text = raw.strip();
        if (text.isEmpty()) {
            return Optional.empty();
        }
        text = PRI.matcher(text).replaceFirst("");

        Map<String, String> pairs = new LinkedHashMap<>();
        Matcher m = PAIR.matcher(text);
        while (m.find()) {
            pairs.put(m.group(1), unquote(m.group(2)));
        }

        String service = pairs.remove("service");
        String level = pairs.remove("level");
        if (isBlank(service) || isBlank(level)) {
            return Optional.empty();
        }
        level = level.toUpperCase(Locale.ROOT);
        if (!LEVELS.contains(level)) {
            return Optional.empty();
        }

        LogEvent e = new LogEvent();
        e.setRaw(raw);
        e.setService(service);
        e.setLevel(level);
        e.setTimestamp(parseTimestamp(pairs.remove("ts")));

        for (Map.Entry<String, String> entry : pairs.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            switch (key) {
                case "event" -> e.setEvent(value);
                case "ip" -> e.setIp(value);
                case "user" -> e.setUser(value);
                case "method" -> e.setMethod(value);
                case "path" -> e.setPath(value);
                case "reason" -> e.setReason(value);
                case "latencyMs" -> {
                    Long n = toLong(value);
                    if (n != null) {
                        e.setLatencyMs(n);
                    } else {
                        e.getExtra().put(key, value);
                    }
                }
                case "status" -> {
                    Integer n = toInt(value);
                    if (n != null) {
                        e.setStatus(n);
                    } else {
                        e.getExtra().put(key, value);
                    }
                }
                default -> e.getExtra().put(key, value);
            }
        }
        if (isBlank(e.getEvent())) {
            e.setEvent("UNKNOWN");
        }
        return Optional.of(e);
    }

    private static Instant parseTimestamp(String ts) {
        if (ts == null) {
            return Instant.now();
        }
        try {
            return Instant.parse(ts);
        } catch (DateTimeParseException ex) {
            return Instant.now();
        }
    }

    private static String unquote(String v) {
        if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
            return v.substring(1, v.length() - 1);
        }
        return v;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static Long toLong(String s) {
        try {
            return Long.valueOf(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer toInt(String s) {
        try {
            return Integer.valueOf(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}