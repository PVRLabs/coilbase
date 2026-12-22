package pvrlabs.coilbase.jex;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.management.MemoryUsage;
import org.junit.jupiter.api.Test;
import pvrlabs.coilbase.diagnostics.DiagnosticRegistry;

class DiagnosticsTest {
    @Test
    void preservesUndefinedHeapMaximum() {
        assertEquals("heapUsedBytes=64\nheapCommittedBytes=128\nheapMaxBytes=-1",
                JexDiagnostics.memory(new MemoryUsage(-1, 64, 128, -1)));
    }

    @Test
    void registryValidatesAndReturnsImmutableSnapshots() {
        var registry = new DiagnosticRegistry();
        assertThrows(NullPointerException.class, () -> registry.register("valid", null));
        for (var name : new String[]{null, "", "bad/name", "all", "memory", "database-pool", "threads", "jvm", "database-health"}) {
            assertThrows(IllegalArgumentException.class, () -> registry.register(name, () -> ""));
        }
        registry.register("test-snapshot", () -> "ready");
        var snapshot = registry.snapshot();
        assertThrows(UnsupportedOperationException.class, snapshot::clear);
        registry.register("test-later", () -> "ok");
        assertFalse(snapshot.containsKey("test-later"));
        assertThrows(IllegalArgumentException.class, () -> registry.register("test-snapshot", () -> ""));
    }
    @Test
    void concurrentRegistrationsPreserveEveryContributor() throws Exception {
        var registry = new DiagnosticRegistry();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < 100; i++) {
                String name = "parallel-" + i;
                futures.add(pool.submit(() -> registry.register(name, () -> name)));
            }
            for (var future : futures) future.get();
        }
        var snapshot = registry.snapshot();
        for (int i = 0; i < 100; i++) assertTrue(snapshot.containsKey("parallel-" + i));
    }
}
