package pvrlabs.coilbase.jex;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Synchronous callbacks for one {@link CoilBaseJexApplication}. Register actions
 * or listeners through {@link CoilBaseJexApplication#lifecycle()} before startup.
 * Each startup phase follows registration order. A failure stops startup.
 * Shutdown runs in reverse order, including on failed startup. Cleanup continues
 * after a failure, with subsequent failures suppressed on the first.
 */
public final class ApplicationLifecycle {
    /** Groups related callbacks. Override only the phases you need. */
    public interface Listener {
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

    private final Consumer<Runnable> configureBeforeStart;
    private final List<Listener> listeners = new ArrayList<>();

    ApplicationLifecycle(Consumer<Runnable> configureBeforeStart) {
        this.configureBeforeStart = configureBeforeStart;
    }

    /**
     * Registers a listener for all phases. Each registration is independent.
     * @param listener the callbacks to invoke
     * @return this lifecycle
     * @throws NullPointerException if the listener is null
     * @throws IllegalStateException if startup was already attempted
     */
    public ApplicationLifecycle addListener(Listener listener) {
        Objects.requireNonNull(listener, "listener");
        configureBeforeStart.accept(() -> listeners.add(listener));
        return this;
    }

    /**
     * Registers an action to run after configuration, immediately before Jex starts.
     * Shares ordering and failure handling with {@link #addListener(Listener)}.
     * @param action the synchronous callback
     * @return this lifecycle
     * @throws NullPointerException if the action is null
     * @throws IllegalStateException if startup was already attempted
     */
    public ApplicationLifecycle beforeStart(Runnable action) {
        Objects.requireNonNull(action, "action");
        return addListener(new Listener() {
            @Override
            public void beforeStart() {
                action.run();
            }
        });
    }

    /**
     * Registers an action to run after Jex starts, when HTTP requests can already arrive.
     * Shares ordering and failure handling with {@link #addListener(Listener)}.
     * @param action the synchronous callback
     * @return this lifecycle
     * @throws NullPointerException if the action is null
     * @throws IllegalStateException if startup was already attempted
     */
    public ApplicationLifecycle afterStart(Runnable action) {
        Objects.requireNonNull(action, "action");
        return addListener(new Listener() {
            @Override
            public void afterStart() {
                action.run();
            }
        });
    }

    /**
     * Registers an action to run on shutdown, including after partial or failed startup.
     * Shares ordering and failure handling with {@link #addListener(Listener)}.
     * @param action the synchronous callback
     * @return this lifecycle
     * @throws NullPointerException if the action is null
     * @throws IllegalStateException if startup was already attempted
     */
    public ApplicationLifecycle onShutdown(Runnable action) {
        Objects.requireNonNull(action, "action");
        return addListener(new Listener() {
            @Override
            public void onShutdown() {
                action.run();
            }
        });
    }

    void fireBeforeStart() {
        for (var listener : listeners) listener.beforeStart();
    }

    void fireAfterStart() {
        for (var listener : listeners) listener.afterStart();
    }

    Throwable fireShutdown(Throwable failure) {
        for (int i = listeners.size() - 1; i >= 0; i--) {
            try {
                listeners.get(i).onShutdown();
            } catch (RuntimeException | Error ex) {
                failure = CoilBaseJexApplication.recordFailure(failure, ex);
            }
        }
        return failure;
    }
}
