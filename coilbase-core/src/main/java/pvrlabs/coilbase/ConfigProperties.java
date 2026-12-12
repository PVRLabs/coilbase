package pvrlabs.coilbase;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * Reads and validates one application setting at a time.
 *
 * <pre>{@code
 * var properties = new ConfigProperties();
 * int port = properties.integer("app.port", "PORT", 8080, 1, 65535);
 * boolean debug = properties.bool("app.debug", "APP_DEBUG", false);
 * String url = properties.required("app.db.url", "APP_DB_URL");
 * }</pre>
 *
 * <p>Each call uses the first available value in this order.
 * <ol>
 *   <li>Application overrides captured at construction</li>
 *   <li>The current JVM system property</li>
 *   <li>The named environment variable (pass {@code null} to skip it)</li>
 *   <li>The supplied default, if any</li>
 * </ol>
 *
 * <p>Even an empty value stops lookup. Invalid values fail immediately. Constrained
 * defaults are checked even when overridden. Validation errors include setting names
 * and constraints (including patterns) and omit the supplied value.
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

    /**
     * Returns the resolved text with surrounding whitespace preserved.
     *
     * @throws IllegalArgumentException if the value is missing or blank
     */
    public String required(String property, String variable) {
        String value = string(property, variable, null);
        if (value == null || value.isBlank()) {
            throw invalid(property, variable, "required nonblank text");
        }
        return value;
    }

    /**
     * Requires a whole-string pattern match, including for the default.
     *
     * @throws IllegalArgumentException if the default is null or either value fails to match
     */
    public String matching(String property, String variable, String fallback, Pattern pattern) {
        if (fallback == null || !pattern.matcher(fallback).matches()) {
            throw invalid(property, variable, "default must match " + pattern.pattern());
        }
        String value = string(property, variable, null);
        if (value == null) return fallback;
        if (!pattern.matcher(value).matches()) {
            throw invalid(property, variable, "expected text matching " + pattern.pattern());
        }
        return value;
    }

    /**
     * Parses an integer using {@link Integer#parseInt(String)} without trimming.
     *
     * @throws IllegalArgumentException if the supplied value cannot be parsed as an integer
     */
    public int integer(String property, String variable, int fallback) {
        return integer(property, variable, fallback, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    /**
     * Parses an integer and enforces inclusive bounds, including for the default.
     *
     * @throws IllegalArgumentException if the bounds are reversed, the default is out of range,
     *         or the supplied value is not an integer in range
     */
    public int integer(String property, String variable, int fallback, int min, int max) {
        if (min > max) {
            throw invalid(property, variable, "minimum must be less than or equal to maximum");
        }
        if (fallback < min || fallback > max) {
            throw invalid(property, variable, "default must be an integer from " + min + " to " + max);
        }
        String value = string(property, variable, null);
        if (value == null) return fallback;
        try {
            int number = Integer.parseInt(value);
            if (number >= min && number <= max) return number;
        } catch (NumberFormatException ignored) {
            // Keep the supplied value and parser details out of the error.
        }
        throw invalid(property, variable, "expected an integer from " + min + " to " + max);
    }

    /**
     * Accepts exactly lowercase {@code true} and {@code false}.
     *
     * @throws IllegalArgumentException if the supplied value is anything else
     */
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
