package pvrlabs.coilbase;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ConfigPropertiesTest {
    private static final String KEY = "coilbase.test.config.value";

    @Test
    void resolvesEnvironmentBeforeDefaultAndAfterSystemProperty() {
        String environment = System.getenv("PATH");
        assumeTrue(environment != null);
        String previous = System.clearProperty(KEY);
        try {
            var properties = new ConfigProperties();
            assertEquals(environment, properties.string(KEY, "PATH", "default"));
            System.setProperty(KEY, "system");
            assertEquals("system", properties.string(KEY, "PATH", "default"));
        } finally {
            if (previous == null) System.clearProperty(KEY);
            else System.setProperty(KEY, previous);
        }
    }

    @Test
    void resolvesSystemPropertiesAndSnapshotsOverrides() {
        String previous = System.getProperty(KEY);
        try {
            System.clearProperty(KEY);
            var properties = new ConfigProperties();
            assertEquals("default", properties.string(KEY, null, "default"));
            assertTrue(properties.bool(KEY, null, true));
            assertEquals("west", properties.matching(KEY, null, "west", Pattern.compile("[a-z]+")));
            System.setProperty(KEY, "17");
            assertEquals(17, properties.integer(KEY, null, 42));

            var overrides = new HashMap<>(Map.of(KEY, ""));
            var overridden = new ConfigProperties(overrides);
            overrides.put(KEY, "changed");
            assertEquals("", overridden.string(KEY, null, "default"));
            assertThrows(IllegalArgumentException.class, () -> overridden.required(KEY, null));
            assertThrows(IllegalArgumentException.class, () -> overridden.integer(KEY, null, 42));
        } finally {
            if (previous == null) System.clearProperty(KEY);
            else System.setProperty(KEY, previous);
        }
    }

    @Test
    void requiredStringsRejectMissingAndBlankValues() {
        assertThrows(IllegalArgumentException.class,
                () -> new ConfigProperties().required("coilbase.test.config.missing", null));
        assertThrows(IllegalArgumentException.class, () -> withValue(" \t").required(KEY, null));
        assertEquals(" text ", withValue(" text ").required(KEY, null));
    }

    @Test
    void validatesIntegerBoundsAndDefaults() {
        assertEquals(1, withValue("1").integer(KEY, null, 2, 1, 3));
        assertEquals(3, withValue("3").integer(KEY, null, 2, 1, 3));
        assertEquals(Integer.MIN_VALUE, withValue("-2147483648").integer(KEY, null, 0));
        assertThrows(IllegalArgumentException.class, () -> withValue("4").integer(KEY, null, 2, 1, 3));
        assertThrows(IllegalArgumentException.class, () -> withValue("1").integer(KEY, null, 0, 1, 3));
        assertThrows(IllegalArgumentException.class, () -> withValue("1").integer(KEY, null, 1, 3, 1));
        assertThrows(IllegalArgumentException.class, () -> withValue(" 1").integer(KEY, null, 0));
        assertThrows(IllegalArgumentException.class, () -> withValue("2147483648").integer(KEY, null, 0));
    }

    @Test
    void acceptsOnlyExactBooleanTokensAndWholeStringMatches() {
        assertTrue(withValue("true").bool(KEY, null, false));
        assertFalse(withValue("false").bool(KEY, null, true));
        assertThrows(IllegalArgumentException.class, () -> withValue("True").bool(KEY, null, false));

        var pattern = Pattern.compile("[a-z]+");
        assertEquals("east", withValue("east").matching(KEY, null, "west", pattern));
        assertThrows(IllegalArgumentException.class,
                () -> withValue("east1").matching(KEY, null, "west", pattern));
        assertThrows(IllegalArgumentException.class,
                () -> withValue("east").matching(KEY, null, "west1", pattern));
    }

    @Test
    void redactsSuppliedValuesAndParserDetails() {
        var properties = withValue("sensitive-input");
        var failure = assertThrows(IllegalArgumentException.class,
                () -> properties.integer(KEY, "CONFIG_INT", 2, 1, 3));
        assertEquals(KEY + " (CONFIG_INT): expected an integer from 1 to 3", failure.getMessage());
        assertNull(failure.getCause());

        var invalidBoolean = assertThrows(IllegalArgumentException.class,
                () -> properties.bool(KEY, null, false));
        assertFalse(invalidBoolean.getMessage().contains("sensitive-input"));

        var invalidMatch = assertThrows(IllegalArgumentException.class,
                () -> properties.matching(KEY, null, "west", Pattern.compile("[a-z]+")));
        assertFalse(invalidMatch.getMessage().contains("sensitive-input"));
    }

    private static ConfigProperties withValue(String value) {
        return new ConfigProperties(Map.of(KEY, value));
    }
}
