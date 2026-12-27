package pvrlabs.coilbase.example.jobs;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.jex.ApplicationLifecycleListener;

class JobApplicationTest {
    private static final String BASIC = "Basic dGVzdC1vcDp0ZXN0LXBhc3M=";
    private static final String BEARER = "Bearer test";
    private String base;
    private final HttpClient client = HttpClient.newHttpClient();

    @AfterEach
    void closeClient() {
        client.close();
    }

    @Test
    void protectedBatchContinuesAfterInvalidAmount() throws Exception {
        var server = application(true, 2).start(0);
        base = "http://127.0.0.1:" + server.port();
        try {
            for (String path : new String[]{"/diagnostics", "/diagnostics/all", "/diagnostics/jobs", "/diagnostics/database-pool",
                    "/worker/resume", "/statlite/metrics"}) {
                boolean diagnostic = path.startsWith("/diagnostics");
                String challenge = diagnostic ? "Basic realm=\"diagnostics\", charset=\"UTF-8\"" : "Bearer";
                for (String denied : new String[]{null, "Bearer wrong", diagnostic ? BEARER : BASIC}) {
                    var response = request(path, denied);
                    assertEquals(401, response.statusCode(), path);
                    assertEquals(challenge, response.headers().firstValue("WWW-Authenticate").orElseThrow());
                    assertEquals("", response.body());
                }
            }
            assertEquals(200, request("/health", false).statusCode());
            assertEquals(200, request("/statlite/metrics", true).statusCode());
            assertTrue(request("/diagnostics", true).body().contains("/diagnostics/database-pool\n"));
            assertTrue(request("/diagnostics/database-pool", true).body().startsWith("provider=HikariCP\nstatus=running\n"));
            assertTrue(request("/diagnostics/all", true).body().contains("== database-pool ==\nprovider=HikariCP\nstatus=running"));
            assertTrue(request("/diagnostics", true).body().contains("/diagnostics/jobs\n"));
            assertEquals("worker=paused\npending=6\ncompleted=0\nfailed=0\nlastFailure=none", snapshot());
            assertEquals(204, request("/worker/resume", true).statusCode());
            assertEquals("worker=done\npending=0\ncompleted=5\nfailed=1\nlastFailure=negative_amount", finished());
            assertTrue(request("/diagnostics/all", true).body().contains("== jobs ==\n" + snapshot()));
        } finally {
            server.shutdown();
        }
    }

    @Test
    void skipsJobDiagnosticsByDefault() throws Exception {
        var config = new ConfigProperties(Map.of("jobs.token", "test", "jobs.paused", "true"));
        var app = new JobApplication(new JobConfiguration(config));
        var server = app.start(0);
        base = "http://127.0.0.1:" + server.port();
        try {
            assertFalse(app.diagnosticRegistry().snapshot().containsKey("jobs"));
            assertEquals(404, request("/diagnostics/jobs", false).statusCode());
            assertEquals(204, request("/worker/resume", true).statusCode());
        } finally {
            server.shutdown();
        }
    }

    @Test
    void normalBatchFinishesAutomatically() throws Exception {
        var server = application(false, 0).start(0);
        base = "http://127.0.0.1:" + server.port();
        try {
            assertEquals("worker=done\npending=0\ncompleted=6\nfailed=0\nlastFailure=none", finished());
        } finally {
            server.shutdown();
        }
    }

    @Test
    void shutdownReleasesPausedWorker() {
        var server = application(true, 0).start(0);
        assertTimeoutPreemptively(Duration.ofSeconds(5), server::shutdown);
    }

    @Test
    void shutdownWaitsForCommitBeforeClosingPool() throws Exception {
        try (var pool = new HikariDataSource()) {
            pool.setJdbcUrl("jdbc:h2:mem:" + UUID.randomUUID());
            verifyShutdownOrder(pool);
        }
    }

    private void verifyShutdownOrder(HikariDataSource pool) throws Exception {
        var updated = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var shuttingDown = new CountDownLatch(1);
        var drainedBeforeCleanup = new CompletableFuture<Boolean>();
        var config = settings(false, 0);
        var configuration = new TestJobConfiguration(config, db -> {
            db.useHandle(handle -> handle.afterCommit(() -> drainedBeforeCleanup.complete(!pool.isClosed())));
            updated.countDown();
            awaitRelease(release);
        }) {
            @Override
            public DataSource createDataSource() {
                return pool;
            }
        };
        var app = new JobApplication(configuration);
        // Registered last, so this runs just before the worker is asked to stop.
        app.addLifecycleListener(new ApplicationLifecycleListener() {
            @Override
            public void onShutdown() {
                shuttingDown.countDown();
            }
        });
        var server = app.start(0);
        try {
            assertTrue(updated.await(5, SECONDS));
            var shutdown = CompletableFuture.runAsync(server::shutdown);
            try {
                assertTrue(shuttingDown.await(5, SECONDS));
                assertFalse(shutdown.isDone());
                assertFalse(pool.isClosed());
            } finally {
                release.countDown();
            }
            shutdown.get(5, SECONDS);
            assertTrue(drainedBeforeCleanup.get(5, SECONDS));
            assertTrue(pool.isClosed());
        } finally {
            release.countDown();
            if (!pool.isClosed()) server.shutdown();
        }
    }

    private static void awaitRelease(CountDownLatch release) {
        try {
            if (!release.await(10, SECONDS)) throw new AssertionError("Transaction still blocked");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    private JobApplication application(boolean paused, int invalid) {
        return new JobApplication(new JobConfiguration(settings(paused, invalid)));
    }

    private ConfigProperties settings(boolean paused, int invalid) {
        return new ConfigProperties(Map.of(
                "jobs.token", "test", "jobs.paused", Boolean.toString(paused),
                "jobs.invalid", Integer.toString(invalid), "jobs.intervalMillis", "5",
                "jobs.diagnostics", "true", "jobs.diagnostics.username", "test-op",
                "jobs.diagnostics.password", "test-pass"));
    }

    private String finished() throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        String body;
        do {
            body = snapshot();
        } while (body.startsWith("worker=running") && System.nanoTime() < deadline);
        return body;
    }

    private String snapshot() throws Exception {
        return request("/diagnostics/jobs", true).body();
    }

    private HttpResponse<String> request(String path, boolean authorized) throws IOException, InterruptedException {
        return request(path, authorized ? (path.startsWith("/diagnostics") ? BASIC : BEARER) : null);
    }

    private HttpResponse<String> request(String path, String authorization) throws IOException, InterruptedException {
        var builder = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(3));
        if (authorization != null) builder.header("Authorization", authorization);
        if (path.equals("/worker/resume")) builder.POST(HttpRequest.BodyPublishers.noBody());
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
