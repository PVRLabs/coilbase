package pvrlabs.coilbase.jex;

/**
 * Synchronous application callbacks registered with
 * {@link CoilBaseJexApplication#addLifecycleListener(ApplicationLifecycleListener)}.
 * Override only the phases you need.
 */
public interface ApplicationLifecycleListener {
    /** Called after application configuration, immediately before Jex starts. */
    default void beforeStart() {}

    /**
     * Called after Jex starts and any database checks have been scheduled,
     * before the application's start method returns. HTTP requests can already arrive.
     */
    default void afterStart() {}

    /**
     * Called once per registration on shutdown or failed startup, before monitoring
     * and the primary datasource close. Allow for partial initialization, including
     * failure before either startup callback ran.
     */
    default void onShutdown() {}
}
