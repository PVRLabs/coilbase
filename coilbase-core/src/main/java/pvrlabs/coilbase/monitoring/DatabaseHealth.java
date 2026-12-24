package pvrlabs.coilbase.monitoring;

import java.time.Instant;
import java.util.Objects;
import org.jdbi.v3.core.Jdbi;

/**
 * An explicit probe result. Cache/refresh outside the metrics request path.
 * Optional helper; applications control probe scheduling and may use their existing monitoring integration.
 */
public record DatabaseHealth(boolean healthy, long elapsedMillis, Instant checkedAt) {
    private static final System.Logger LOG = System.getLogger(DatabaseHealth.class.getName());

    /**
     * Opens an independent handle without joining business transactions and runs {@code SELECT 1}.
     * Runtime failures are reported as unhealthy. The query is not portable to every database dialect.
     * The timeout applies to the query, not necessarily to acquiring a connection.
     * @throws NullPointerException if jdbi is null
     * @throws IllegalArgumentException if queryTimeoutSeconds is less than one
     */
    public static DatabaseHealth check(Jdbi jdbi, int queryTimeoutSeconds) {
        Objects.requireNonNull(jdbi, "jdbi");
        if (queryTimeoutSeconds < 1) throw new IllegalArgumentException("timeout must be positive");
        long start = System.nanoTime();
        boolean healthy;
        // open() deliberately bypasses managed scope; this must not join a business transaction.
        try (var handle = jdbi.open()) {
            healthy = handle.createQuery("SELECT 1").setQueryTimeout(queryTimeoutSeconds)
                    .mapTo(Integer.class).one() == 1;
        } catch (RuntimeException failure) {
            // Driver messages and stack traces can include credentials and JDBC URLs.
            var cause = failure.getCause();
            LOG.log(System.Logger.Level.WARNING, "Database health check failed with "
                    + failure.getClass().getName()
                    + (cause == null ? "" : " caused by " + cause.getClass().getName()));
            healthy = false;
        }
        return new DatabaseHealth(healthy, (System.nanoTime() - start) / 1_000_000, Instant.now());
    }
}
