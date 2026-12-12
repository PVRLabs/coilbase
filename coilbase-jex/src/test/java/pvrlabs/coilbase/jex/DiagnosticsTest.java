package pvrlabs.coilbase.jex;

import static org.junit.jupiter.api.Assertions.*;

import io.avaje.jex.Jex;
import java.lang.management.MemoryUsage;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pvrlabs.coilbase.ConfigProperties;

class DiagnosticsTest {
    private static class App extends CoilBaseJexApplication {
        protected void registerRoutes(Jex jex) {}
    }

    @Test
    void preservesUndefinedHeapMaximum() {
        assertEquals("heapUsedBytes=64\nheapCommittedBytes=128\nheapMaxBytes=-1",
                JexDiagnostics.memory(new MemoryUsage(-1, 64, 128, -1)));
    }

    @Test
    void disabledRegistrationDiscardsArgumentsAndSkipsConfiguration() {
        var diagnostics = new App().enableDiagnostics(new ConfigProperties(Map.of(
                "coilbase.diagnostics.enabled", "false", "coilbase.diagnostics.exclude", "all")));
        diagnostics.register(null, null);
        diagnostics.register("all", () -> fail("unexpected collection"));
    }

    @Test
    void validatesOnlyActiveRegistrationsAndReservesBuiltInsDuringWiring() {
        var config = new ConfigProperties(Map.of("coilbase.diagnostics.enabled", "true",
                "coilbase.diagnostics.exclude", "threads, database-health, ignored"));
        for (var app : new App[]{new App(), new App()}) {
            var diagnostics = app.enableDiagnostics(config);
            for (var name : new String[]{"", "bad/name", "all", "threads", "jvm", "database-health"}) {
                assertThrows(IllegalArgumentException.class, () -> diagnostics.register(name, () -> ""));
            }
            diagnostics.register("ignored", null);
            diagnostics.register("jobs", () -> fail("unexpected collection"));
            assertThrows(IllegalArgumentException.class, () -> diagnostics.register("jobs", () -> ""));
            assertThrows(IllegalStateException.class, () -> app.enableDiagnostics(config));
        }
    }
}
