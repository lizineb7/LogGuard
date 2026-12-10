package com.loguard.common;

/**
 * Reads configuration from environment variables, with a default value.
 * Docker Compose sets these variables, so no WildFly configuration is needed.
 */
public final class Env {

    private Env() {
    }

    public static String get(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    public static int getInt(String name, int defaultValue) {
        try {
            return Integer.parseInt(get(name, String.valueOf(defaultValue)));
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public static double getDouble(String name, double defaultValue) {
        try {
            return Double.parseDouble(get(name, String.valueOf(defaultValue)));
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
