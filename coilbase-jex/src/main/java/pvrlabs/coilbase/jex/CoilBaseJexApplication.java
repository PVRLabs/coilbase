package pvrlabs.coilbase.jex;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.avaje.jex.Jex;
import io.avaje.jex.http.HttpStatus;
import io.avaje.jex.http.NotFoundException;
import io.avaje.jex.core.json.JacksonJsonService;
import io.avaje.jex.spi.JsonService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import pvrlabs.coilbase.Dialects;
import pvrlabs.coilbase.RepositoryContext;
import pvrlabs.coilbase.diagnostics.DiagnosticRegistry;
import pvrlabs.coilbase.diagnostics.Diagnostics;

/**
 * Optional base class that owns the lifecycle of a small Avaje Jex + CoilBase application.
 *
 * <p>{@link #start()} runs a fixed sequence with explicit datasource and route hooks:
 * <ol>
 *   <li>{@link #createPrimaryDataSource()} (default {@code null}: no database);</li>
 *   <li>if a datasource exists, create the primary {@link RepositoryContext}, available as {@link #db()};</li>
 *   <li>create Jex and configure JSON ({@link #objectMapper()}, {@link #jsonService()});</li>
 *   <li>install default error handling (customizable through {@link #configureErrorHandling()});</li>
 *   <li>{@link #registerRoutes(Jex)}: the application builds its services and registers controllers;</li>
 *   <li>install static resources if enabled via {@link #enableStaticResources()};</li>
 *   <li>register shutdown cleanup of the datasource this class owns;</li>
 *   <li>notify lifecycle listeners, start Jex, schedule database checks if enabled, then notify
 *       lifecycle listeners that HTTP has started.</li>
 * </ol>
 *
 * <p>Explicit Java only: no container, scanning or auto-configuration. Subclasses may still use Jex directly
 * inside {@link #registerRoutes(Jex)} or by overriding the hooks. {@link JexErrors} stays usable on its own.
 * Requires Java 21, Jex and Jackson, like {@link JexErrors}.
 *
 * <p>Only the primary datasource returned by {@link #createPrimaryDataSource()} is owned: it is closed on
 * shutdown or startup failure if it implements {@link AutoCloseable}. Otherwise, the subclass must
 * clean it up. Any other resource a subclass creates must also be closed by the subclass.
 */
public abstract class CoilBaseJexApplication {
    private static final System.Logger LOG = System.getLogger(CoilBaseJexApplication.class.getName());
    private static final ErrorResponse INTERNAL_ERROR = new ErrorResponse(500, "internal_error");
    private static final ErrorResponse BAD_REQUEST = new ErrorResponse(400, "bad_request");
    private static final ErrorResponse NOT_FOUND = new ErrorResponse(404, "not_found");
    private final Map<Class<? extends Exception>, ErrorResponse> errorMappings = new HashMap<>();
    private final Object startupLock = new Object();
    private List<ApplicationLifecycleListener> lifecycleListeners;
    private boolean started;
    private volatile Throwable startupFailure;
    private final AtomicBoolean closed = new AtomicBoolean();
    private DataSource dataSource;
    private RepositoryContext db;
    private boolean monitoringEnabled;
    JexMonitoring monitoring;
    private final Object registryLock = new Object();
    private DiagnosticRegistry registry;
    private JexDiagnostics diagnostics;
    private boolean staticResourcesEnabled;
    private boolean bannerEnabled = true;

    private void requireNotStarted() {
        if (started) throw new IllegalStateException("Application already started");
    }

    private void configureBeforeStart(Runnable change) {
        synchronized (startupLock) {
            requireNotStarted();
            change.run();
        }
    }

    /** Disables the startup banner. Call before starting the application. */
    public final CoilBaseJexApplication disableBanner() {
        configureBeforeStart(() -> bannerEnabled = false);
        return this;
    }

    /** Enables process-local StatLite metrics. Call before starting the application. */
    public final CoilBaseJexApplication enableMonitoring() {
        configureBeforeStart(() -> monitoringEnabled = true);
        return this;
    }

    /** Custom contributors can be registered at any time, independently of endpoint activation. */
    public final DiagnosticRegistry diagnosticRegistry() {
        synchronized (registryLock) {
            if (registry == null) registry = new DiagnosticRegistry();
            return registry;
        }
    }

    /** Enable once before startup. Choose Basic authentication or explicitly opt out before startup. */
    public final Diagnostics enableDiagnostics() {
        synchronized (startupLock) {
            requireNotStarted();
            if (diagnostics != null) throw new IllegalStateException("Diagnostics already enabled");
            diagnostics = new JexDiagnostics(this::configureBeforeStart, getClass(), diagnosticRegistry());
            return diagnostics.settings();
        }
    }

    /** Enables classpath:/static/ resources at the HTTP root. Call before starting the application. */
    public final CoilBaseJexApplication enableStaticResources() {
        configureBeforeStart(() -> staticResourcesEnabled = true);
        return this;
    }

    /**
     * Registers a listener before startup. Startup callbacks run in registration order
     * within each phase. A failure stops startup. Shutdown callbacks run in reverse
     * registration order, including on failed startup. Cleanup continues after a
     * failure, with subsequent failures suppressed on the first.
     * @throws NullPointerException if the listener is null
     * @throws IllegalStateException if startup was already attempted
     */
    public final CoilBaseJexApplication addLifecycleListener(ApplicationLifecycleListener listener) {
        Objects.requireNonNull(listener, "listener");
        synchronized (startupLock) {
            requireNotStarted();
            if (lifecycleListeners == null) lifecycleListeners = new ArrayList<>();
            lifecycleListeners.add(listener);
        }
        return this;
    }

    /** Builds and runs the application on {@code PORT}, or 8080 when it is unset. Call once. */
    public final Jex.Server start() {
        return startWithDefaultPort(8080);
    }

    /**
     * Uses {@code PORT} when set and nonblank, otherwise the supplied default. Call once.
     * An invalid {@code PORT} throws {@link NumberFormatException} before startup is attempted.
     */
    public final Jex.Server startWithDefaultPort(int defaultPort) {
        String value = System.getenv("PORT");
        return start(value == null || value.isBlank() ? defaultPort : Integer.parseInt(value));
    }

    /**
     * Builds and runs the application on the supplied port. Call once, including after a startup
     * failure. Startup failures are rethrown; any cleanup failure is suppressed on the original.
     * @throws IllegalStateException if startup was already attempted
     */
    public final Jex.Server start(int port) {
        JexDiagnostics startupDiagnostics;
        List<ApplicationLifecycleListener> listeners;
        synchronized (startupLock) {
            requireNotStarted();
            started = true;
            startupDiagnostics = diagnostics;
            listeners = lifecycleListeners;
            lifecycleListeners = null;
        }
        Jex.Server server = null;
        try {
            if (startupDiagnostics != null) startupDiagnostics.validate();
            if (bannerEnabled) {
                var version = CoilBaseJexApplication.class.getPackage().getImplementationVersion();
                System.out.println("()\\()\\() CoilBase" + (version == null ? "" : " " + version)
                        + " - Spring-like comfort, without the weight.");
            }
            dataSource = createPrimaryDataSource();
            if (dataSource != null) {
                var dialect = primaryDialect();
                db = dialect == null ? RepositoryContext.create(dataSource) : RepositoryContext.create(dataSource, dialect);
            }
            var jex = Jex.create().jsonService(jsonService());

            if (monitoringEnabled) {
                monitoring = new JexMonitoring(dataSource);
                monitoring.install(jex);
            }
            installDefaultErrorHandling(jex);
            configureErrorHandling(jex);
            registerRoutes(jex);
            if (startupDiagnostics != null) startupDiagnostics.install(jex, dataSource, monitoring);
            if (staticResourcesEnabled) JexStaticResources.install(jex);
            if (monitoring != null) monitoring.instrumentUnmatchedRequests(jex);

            jex.port(port);
            jex.lifecycle().onShutdown(() -> closeOwnedResources(listeners));
            if (listeners != null) {
                for (var listener : listeners) listener.beforeStart();
            }
            server = jex.start();
            if (monitoring != null) monitoring.startDatabaseChecks();
            if (listeners != null) {
                for (var listener : listeners) listener.afterStart();
            }
            return server;
        } catch (RuntimeException | Error failure) {
            // Jex can log shutdown hook failures without rethrowing them.
            startupFailure = failure;
            if (server != null) {
                try {
                    server.shutdown();
                } catch (RuntimeException | Error shutdownFailure) {
                    if (shutdownFailure != failure) failure.addSuppressed(shutdownFailure);
                }
            }
            closeOwnedResources(listeners);
            startupFailure = null;
            throw failure;
        }
    }

    /**
     * The primary datasource, which this class then owns and closes. The default is no datasource.
     * Override {@link #primaryDialect()} only when dialect-specific SQL selection is needed.
     */
    protected DataSource createPrimaryDataSource() { return null; }

    /** SQL selection key for the primary context; defaults to null, selecting default SQL. */
    protected Dialects primaryDialect() { return null; }

    /** The primary repository context. Valid in {@link #registerRoutes(Jex)} and later. */
    protected final RepositoryContext db() {
        if (db == null) throw new IllegalStateException("No primary datasource: override createPrimaryDataSource()");
        return db;
    }

    /** Register routes and controllers; when a primary datasource is configured, build services from {@link #db()} here. */
    protected abstract void registerRoutes(Jex jex);

    /** Default: ISO-8601 dates, including Java time support via the bundled jackson-datatype-jsr310 dependency. */
    protected ObjectMapper objectMapper() {
        return new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    protected JsonService jsonService() { return new JacksonJsonService(objectMapper()); }

    /**
     * Override this hook to register application exception mappings before serving.
     * Call {@link #mapError(Class, int)} or {@link #mapError(Class, int, String)} here.
     *
     * <pre>{@code
     * @Override
     * protected void configureErrorHandling() {
     *     mapError(MyApplicationException.class, 400);
     * }
     * }</pre>
     */
    protected void configureErrorHandling() {}

    /**
     * Advanced hook for native Jex handlers; the safe default is already installed.
     * By default delegates to {@link #configureErrorHandling()}.
     * An override must call {@code super.configureErrorHandling(jex)} to invoke the no-argument hook.
     */
    protected void configureErrorHandling(Jex jex) { configureErrorHandling(); }

    /**
     * Maps an exception to an error status and its standard HTTP code, or generic internal_error for 5xx.
     * Call this from an overridden {@link #configureErrorHandling()} method.
     */
    protected final void mapError(Class<? extends Exception> type, int status) {
        mapError(type, status, defaultErrorCode(status));
    }

    /**
     * Registers an exception's status and JSON {"error": code} response during startup configuration.
     * Call this from an overridden {@link #configureErrorHandling()} method.
     *
     * <p>
     * The nearest mapped superclass wins, independent of registration order. If the thrown exception
     * has no mapping, its causes are checked in order. Registering the same type again replaces it.
     * @throws NullPointerException if type or code is null
     * @throws IllegalArgumentException if status is outside 400 through 599 or code is blank
     */
    protected final void mapError(Class<? extends Exception> type, int status, String code) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(code, "code");
        if (status < 400 || status > 599) throw new IllegalArgumentException("Error status must be 400 through 599");
        if (code.isBlank()) throw new IllegalArgumentException("Error code must not be blank");
        errorMappings.put(type, new ErrorResponse(status, code));
    }

    private static String defaultErrorCode(int status) {
        if (status >= 500) return "internal_error";
        for (var http : HttpStatus.values()) {
            if (http.status() == status) {
                var name = http.name();
                return name.substring(0, name.lastIndexOf('_')).toLowerCase(Locale.ROOT);
            }
        }
        return "request_error";
    }

    private void installDefaultErrorHandling(Jex jex) {
        jex.error(Exception.class, (ctx, failure) -> {
            var response = errorResponse(failure);
            if (response.status() >= 500) LOG.log(System.Logger.Level.ERROR, "Request failed", failure);
            ctx.status(response.status()).json(Map.of("error", response.code()));
        });
    }

    private ErrorResponse errorResponse(Exception failure) {
        if (!errorMappings.isEmpty()) {
            var seen = new IdentityHashMap<Throwable, Boolean>(4);
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (seen.put(cause, Boolean.TRUE) != null) break;
                for (Class<?> type = cause.getClass(); type != null; type = type.getSuperclass()) {
                    var response = errorMappings.get(type);
                    if (response != null) return response;
                }
            }
        }
        if (failure instanceof NotFoundException) return NOT_FOUND;
        return JexErrors.statusOf(failure, ignored -> 500) == 400 ? BAD_REQUEST : INTERNAL_ERROR;
    }

    private record ErrorResponse(int status, String code) {}

    private void closeOwnedResources(List<ApplicationLifecycleListener> listeners) {
        if (!closed.compareAndSet(false, true)) return;
        Throwable original = startupFailure;
        Throwable failure = original;
        if (listeners != null) {
            for (int i = listeners.size() - 1; i >= 0; i--) {
                try {
                    listeners.get(i).onShutdown();
                } catch (RuntimeException | Error ex) {
                    failure = recordFailure(failure, ex);
                }
            }
        }
        if (monitoring != null) {
            try {
                monitoring.close();
            } catch (RuntimeException | Error ex) {
                failure = recordFailure(failure, ex);
            }
        }
        if (dataSource instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (RuntimeException | Error ex) {
                failure = recordFailure(failure, ex);
            } catch (Exception ex) {
                failure = recordFailure(failure, new IllegalStateException("Closing the primary datasource failed", ex));
            }
        }
        if (failure == original) return;
        if (failure instanceof Error error) throw error;
        throw (RuntimeException) failure;
    }

    private static Throwable recordFailure(Throwable first, Throwable next) {
        if (first == null) return next;
        if (first != next) first.addSuppressed(next);
        return first;
    }
}
