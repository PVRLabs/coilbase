package pvrlabs.coilbase.jex;

/**
 * Synchronous callbacks for HTTP startup. A callback failure aborts startup and
 * triggers the application's startup cleanup.
 */
public interface StartupListener {
    /** Called after application configuration, immediately before Jex starts. */
    default void beforeStart() {}

    /**
     * Called after Jex starts and any database checks have been scheduled,
     * before the application's start method returns. HTTP requests can already arrive.
     */
    default void afterStart() {}
}
