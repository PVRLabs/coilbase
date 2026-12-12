package pvrlabs.coilbase.jex;

import io.avaje.jex.Jex;
import io.avaje.jex.http.ExceptionHandler;
import io.avaje.jex.http.NotFoundException;
import java.util.Objects;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.jdbi.v3.core.Jdbi;
import pvrlabs.coilbase.monitoring.DatabaseHealth;
import pvrlabs.coilbase.monitoring.StatLiteMetrics;

final class JexMonitoring {
    // Absent for unmatched requests, false for diagnostic handlers, true for application traffic.
    static final String MONITORED_REQUEST = CoilBaseJexApplication.class.getName() + ".monitored";
    private final StatLiteMetrics metrics = new StatLiteMetrics();
    private final Jdbi database;
    final ScheduledThreadPoolExecutor checks;
    private volatile String databaseStatus;

    JexMonitoring(DataSource source) {
        database = source == null ? null : Jdbi.create(source);
        checks = source == null ? null : new ScheduledThreadPoolExecutor(1, r -> {
            var thread = new Thread(r, "coilbase-database-health");
            thread.setDaemon(true);
            return thread;
        });
    }

    void startDatabaseChecks() {
        if (checks == null) return;
        synchronized (checks) {
            if (!checks.isShutdown()) {
                checks.scheduleWithFixedDelay(this::refreshDatabaseHealth, 0, 60, TimeUnit.SECONDS);
            }
        }
    }

    synchronized void refreshDatabaseHealth() {
        if (database != null) databaseStatus = DatabaseHealth.check(database, 2).healthy() ? "UP" : "DOWN";
    }

    String cachedDatabaseStatus() { return databaseStatus; }

    void close() {
        if (checks == null) return;
        synchronized (checks) {
            checks.shutdownNow();
        }
    }

    void install(Jex jex) {
        jex.filter((ctx, chain) -> {
            if (ctx.path().equals(StatLiteMetrics.PATH)) { chain.proceed(); return; }
            ctx.attribute(MONITORED_REQUEST, Boolean.TRUE);
            long start = System.nanoTime();
            try { chain.proceed(); }
            finally {
                if (Boolean.TRUE.equals(ctx.attribute(MONITORED_REQUEST))) {
                    int status = ctx.exchange().getResponseCode();
                    if (status <= 0) status = ctx.status();
                    metrics.recordRequest(status > 0 ? status : 204, System.nanoTime() - start);
                }
            }
        });
        jex.get(StatLiteMetrics.PATH, ctx -> {
            ctx.header("Cache-Control", "no-store");
            ctx.json(metrics.snapshot("UP", databaseStatus));
        });
    }

    // Jex 3.7 skips filters when no route matches. Delegate to the same handler
    // Jex would select, preserving application error mappings and response bodies.
    @SuppressWarnings("unchecked")
    void instrumentUnmatchedRequests(Jex jex) {
        ExceptionHandler<Exception> handler = null;
        for (Class<?> type = NotFoundException.class; type != null; type = type.getSuperclass()) {
            var candidate = jex.routing().errorHandlers().get(type);
            if (candidate != null) { handler = (ExceptionHandler<Exception>) candidate; break; }
        }
        var delegate = Objects.requireNonNull(handler, "NotFoundException handler");
        jex.error(NotFoundException.class, (ctx, failure) -> {
            if (ctx.attribute(MONITORED_REQUEST) != null || ctx.path().equals(StatLiteMetrics.PATH)) {
                delegate.handle(ctx, failure);
                return;
            }
            try { delegate.handle(ctx, failure); }
            finally {
                int status = ctx.exchange().getResponseCode();
                if (status <= 0) status = ctx.status();
                metrics.recordRequest(status >= 100 && status <= 599 ? status : 500, 0);
            }
        });
    }
}
