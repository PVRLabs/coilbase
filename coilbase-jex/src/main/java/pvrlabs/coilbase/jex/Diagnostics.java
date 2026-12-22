package pvrlabs.coilbase.jex;

import java.util.function.Supplier;

/** Experimental per-application registration for on-demand plain-text diagnostics. */
@FunctionalInterface
public interface Diagnostics {
    /**
     * Register during application wiring. Use a lowercase name such as "connection-pool".
     * The names all, application, jvm, memory, threads, database-health and database-pool are reserved
     * even when a built-in is excluded or unavailable.
     * Concurrent requests may invoke the same supplier simultaneously, so suppliers
     * must be thread-safe. Return bounded, non-sensitive text on the request thread.
     * Disabled registrations discard both arguments.
     *
     * @deprecated Custom diagnostic registration will move to an independent diagnostic
     *     registry in a future release. See <a href="https://github.com/PVRLabs/coilbase/issues/9">issue #9</a>.
     */
    @Deprecated(since = "0.3.1", forRemoval = true)
    void register(String name, Supplier<String> supplier);
}
