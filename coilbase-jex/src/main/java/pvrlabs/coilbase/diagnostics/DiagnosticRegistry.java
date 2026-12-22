package pvrlabs.coilbase.diagnostics;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Experimental registry of custom diagnostic suppliers for one application. */
public final class DiagnosticRegistry {
    private static final Set<String> RESERVED = Set.of(
            "all", "application", "jvm", "memory", "threads", "database-health", "database-pool");
    private final Map<String, Supplier<String>> contributors = new ConcurrentHashMap<>();

    /** Register a thread-safe supplier at any time. Names are unique for the application's lifetime. */
    public void register(String name, Supplier<String> supplier) {
        if (name == null || !name.matches("[a-z][a-z0-9_-]*") || RESERVED.contains(name)) {
            throw new IllegalArgumentException("Invalid or reserved diagnostics name");
        }
        if (contributors.putIfAbsent(name, Objects.requireNonNull(supplier)) != null) {
            throw new IllegalArgumentException("Duplicate diagnostics name: " + name);
        }
    }

    /** Returns an immutable snapshot without invoking suppliers. */
    public Map<String, Supplier<String>> snapshot() {
        return Map.copyOf(contributors);
    }
}
