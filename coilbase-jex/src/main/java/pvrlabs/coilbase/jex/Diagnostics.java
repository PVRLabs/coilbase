package pvrlabs.coilbase.jex;

import java.util.function.Supplier;

/** Experimental per-application registration for on-demand plain-text diagnostics. */
@FunctionalInterface
public interface Diagnostics {
    /**
     * Register during application wiring. Use a lowercase name such as "connection-pool".
     * The names all, application, jvm, memory, threads and database-health are reserved
     * even when a built-in is excluded or unavailable.
     * Concurrent requests may invoke the same supplier simultaneously, so suppliers
     * must be thread-safe. Return bounded, non-sensitive text on the request thread.
     * Disabled registrations discard both arguments.
     */
    void register(String name, Supplier<String> supplier);
}
