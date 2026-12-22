package pvrlabs.coilbase.diagnostics;

/** Experimental per-application settings. All default to enabled and freeze when startup begins. */
public interface Diagnostics {
    /** Controls heap usage. */
    Diagnostics memoryEnabled(boolean enabled);

    /** Controls cached primary database health when monitoring is enabled. */
    Diagnostics databaseHealthEnabled(boolean enabled);

    /** Controls primary pool detection and on-demand statistics. */
    Diagnostics databasePoolEnabled(boolean enabled);
}
