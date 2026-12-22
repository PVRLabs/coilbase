/**
 * Optional database health checks and process-local StatLite metrics for any HTTP host.
 *
 * <p>Share one {@link pvrlabs.coilbase.monitoring.StatLiteMetrics} instance
 * across requests. Record completed requests with their status and duration
 * in nanoseconds. The host exposes and protects the metrics endpoint and
 * serializes each {@link pvrlabs.coilbase.monitoring.StatLiteMetrics#snapshot(String, String) snapshot}.
 *
 * <p>For database status, run {@link pvrlabs.coilbase.monitoring.DatabaseHealth#check}
 * independently of metrics requests and pass the cached status into the snapshot.
 * Each check opens a database handle and runs a query. The application controls
 * the refresh schedule and shuts down any scheduler it creates.
 */
package pvrlabs.coilbase.monitoring;
