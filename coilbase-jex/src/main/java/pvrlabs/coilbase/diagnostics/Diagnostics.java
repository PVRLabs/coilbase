package pvrlabs.coilbase.diagnostics;

/** Experimental per-application settings. Built-in snapshots default to enabled and freeze when startup begins. */
public interface Diagnostics {
    /** Protects all diagnostic routes with one fixed credential pair. Use HTTPS on untrusted hops. */
    Diagnostics basicAuth(String username, String password);

    /** Explicitly opts out of the built-in guard. Supply access controls on all diagnostic routes. */
    Diagnostics basicAuthDisabled();

    /** Controls heap usage. */
    Diagnostics memoryEnabled(boolean enabled);

    /** Controls cached primary database health when monitoring is enabled. */
    Diagnostics databaseHealthEnabled(boolean enabled);

    /** Controls primary pool detection and on-demand statistics. */
    Diagnostics databasePoolEnabled(boolean enabled);
}
