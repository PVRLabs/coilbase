package pvrlabs.coilbase;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * Resolves values from explicit overrides, system properties, a named environment variable,
 * and the supplied default, in that order. Empty values are present. A null environment
 * variable name skips that source. Constraints are checked on each call, including on defaults.
 */
public final class ConfigProperties {
    private final Map<String, String> overrides;

    /** Creates a reader that uses system properties, environment variables and defaults. */
    public ConfigProperties() {
        this(Map.of());
    }

    /**
     * Creates a reader with application-provided overrides keyed by property name.
     * Takes an immutable snapshot of the map, which can supply values programmatically in tests.
     */
    public ConfigProperties(Map<String, String> overrides) {
        this.overrides = Map.copyOf(overrides);
    }

    /** Returns the resolved string as-is, or the default (which may be null). */
    public String string(String property, String variable, String fallback) {
        String value = overrides.get(property);
        if (value == null) value = System.getProperty(property);
        if (value == null && variable != null) value = System.getenv(variable);
        return value == null ? fallback : value;
    }

    /** Requires a present, nonblank string. */
    public String required(String property, String variable) {
        String value = string(property, variable, null);
        if (value == null || value.isBlank()) {
            throw invalid(property, variable, "required nonblank text");
        }
        return value;
    }

    /** Requires a whole-string pattern match, including for the default. */
    public String matching(String property, String variable, String fallback, Pattern pattern) {
        if (fallback == null || !pattern.matcher(fallback).matches()) {
            throw invalid(property, variable, "default must match " + pattern.pattern());
        }
        String value = string(property, variable, fallback);
        if (!value.equals(fallback) && !pattern.matcher(value).matches()) {
            throw invalid(property, variable, "expected text matching " + pattern.pattern());
        }
        return value;
    }

    /** Parses an integer using {@link Integer#parseInt(String)}. */
    public int integer(String property, String variable, int fallback) {
        return integer(property, variable, fallback, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    /** Parses an integer and enforces inclusive bounds, including for the default. */
    public int integer(String property, String variable, int fallback, int min, int max) {
        if (min > max) {
            throw invalid(property, variable, "minimum must be less than or equal to maximum");
        }
        if (fallback < min || fallback > max) {
            throw invalid(property, variable, "default must be an integer from " + min + " to " + max);
        }
        String value = string(property, variable, null);
        int number;
        try {
            number = value == null ? fallback : Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            throw invalid(property, variable, "expected an integer from " + min + " to " + max);
        }
        if (number < min || number > max) {
            throw invalid(property, variable, "expected an integer from " + min + " to " + max);
        }
        return number;
    }

    /** Accepts exactly lowercase {@code true} and {@code false}. */
    public boolean bool(String property, String variable, boolean fallback) {
        String value = string(property, variable, null);
        if (value == null) return fallback;
        return switch (value) {
            case "true" -> true;
            case "false" -> false;
            default -> throw invalid(property, variable, "expected true or false (lowercase)");
        };
    }

    private static IllegalArgumentException invalid(String property, String variable, String expected) {
        String name = variable == null ? property : property + " (" + variable + ")";
        return new IllegalArgumentException(name + ": " + expected);
    }
}
