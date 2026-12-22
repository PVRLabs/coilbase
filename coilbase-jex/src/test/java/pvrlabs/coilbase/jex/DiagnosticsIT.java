package pvrlabs.coilbase.jex;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.avaje.jex.Jex;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;

class DiagnosticsIT {
    @AutoClose
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private Jex.Server server;

    private static class App extends CoilBaseJexApplication {
        protected void registerRoutes(Jex jex) {
            jex.config(config -> config.host("127.0.0.1"));
            jex.get("/ok", ctx -> ctx.text("ok"));
        }
    }

    @AfterEach
    void stop() {
        if (server != null) server.shutdown();
    }

    private HttpResponse<String> request(String path, int status, String... headers) throws Exception {
        return request(server, path, status, headers);
    }

    private HttpResponse<String> request(Jex.Server target, String path, int status, String... headers) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + target.port() + path));
        if (headers.length > 0) request.headers(headers);
        var response = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), path);
        return response;
    }

    private String get(String path, int status) throws Exception {
        var response = request(path, status);
        if (path.startsWith("/diagnostics") && status == 200) {
            assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
            assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("text/plain"));
        }
        return response.body();
    }

    @Test
    void isolatesRegistrationsAndBuiltInsAcrossApplications() throws Exception {
        var first = new App() {
            protected javax.sql.DataSource createPrimaryDataSource() {
                var db = new org.h2.jdbcx.JdbcDataSource();
                db.setURL("jdbc:h2:mem:diagnostics_shared");
                return db;
            }
        };
        first.diagnosticRegistry().register("jobs", () -> "first");
        first.enableDiagnostics().memoryEnabled(false);
        var second = new App();
        second.enableDiagnostics();
        server = second.start(0);
        var firstServer = first.enableMonitoring().start(0);
        try {
            get("/diagnostics/jobs", 404);
            var calls = new AtomicInteger();
            second.diagnosticRegistry().register("jobs", () -> "second-" + calls.incrementAndGet());
            assertTrue(get("/diagnostics", 200).contains("/diagnostics/jobs"));
            assertEquals(0, calls.get());
            assertEquals("first", request(firstServer, "/diagnostics/jobs", 200).body());
            assertEquals("second-1", get("/diagnostics/jobs", 200));
            assertTrue(get("/diagnostics/all", 200).contains("== jobs ==\nsecond-2"));
            request(firstServer, "/diagnostics/database-pool", 200);
            request(firstServer, "/diagnostics/database-health", 200);
            request(firstServer, "/diagnostics/memory", 404);
            get("/diagnostics/database-pool", 404);
            get("/diagnostics/database-health", 404);
            get("/diagnostics/memory", 200);
        } finally {
            firstServer.shutdown();
        }
        assertEquals("second-3", get("/diagnostics/jobs", 200));
    }

    @Test
    void disabledApplicationRetainsRegistrationWithoutExposingIt() throws Exception {
        var disabled = new App();
        var calls = new AtomicInteger();
        disabled.diagnosticRegistry().register("hidden", () -> "calls=" + calls.incrementAndGet());
        server = disabled.start(0);
        var enabled = new App();
        enabled.enableDiagnostics();
        var other = enabled.start(0);
        try {
            assertTrue(disabled.diagnosticRegistry().snapshot().containsKey("hidden"));
            get("/diagnostics/hidden", 404);
            request(other, "/diagnostics/hidden", 404);
            assertFalse(request(other, "/diagnostics/all", 200).body().contains("== hidden =="));
            assertEquals(0, calls.get());
        } finally {
            other.shutdown();
        }
    }

    @Test
    void noOptInInstallsNeitherFeature() throws Exception {
        server = new App().start(0);
        get("/statlite/metrics", 404);
        get("/diagnostics", 404);
        get("/diagnostics/jvm", 404);
        get("/diagnostics/all", 404);
    }

    @Test
    void discoversWithoutCollectingAndIsolatesFailuresWithoutMonitoring() throws Exception {
        var app = new App();
        app.enableDiagnostics();
        assertEquals("Diagnostics already enabled",
                assertThrows(IllegalStateException.class, app::enableDiagnostics).getMessage());
        var calls = new AtomicInteger();
        app.diagnosticRegistry().register("jobs", () -> "pending=" + calls.incrementAndGet());
        app.diagnosticRegistry().register("broken", () -> { throw new IllegalStateException("secret"); });
        server = app.start(0);
        assertThrows(IllegalStateException.class, () -> app.enableDiagnostics());
        get("/statlite/metrics", 404);
        String index = get("/diagnostics", 200);
        assertEquals("""
                /diagnostics/application
                /diagnostics/broken
                /diagnostics/jobs
                /diagnostics/jvm
                /diagnostics/memory
                /diagnostics/threads
                /diagnostics/all
                """, index);
        assertEquals(index, get("/diagnostics", 200));
        get("/diagnostics/ignored", 404);
        assertEquals("unavailable", get("/diagnostics/broken", 200));
        assertEquals(0, calls.get());
        assertEquals("pending=1", get("/diagnostics/jobs", 200));
        assertEquals("pending=2", get("/diagnostics/jobs", 200));
        var all = get("/diagnostics/all", 200);
        assertTrue(all.contains("name=App\nversion="));
        assertTrue(all.contains("== broken ==\nunavailable\n\n== jobs ==\npending=3"));
        assertFalse(all.contains("secret"));
        assertEquals(3, calls.get());
        var heap = new Properties();
        heap.load(new StringReader(get("/diagnostics/memory", 200)));
        long used = Long.parseLong(heap.getProperty("heapUsedBytes"));
        long committed = Long.parseLong(heap.getProperty("heapCommittedBytes"));
        long maximum = Long.parseLong(heap.getProperty("heapMaxBytes"));
        assertTrue(0 <= used && used <= committed);
        assertTrue(maximum == -1 || committed <= maximum);
    }

    @Test
    void applicationFilterProtectsEveryReadBeforeCollection() throws Exception {
        var app = new App() {
            protected void registerRoutes(Jex jex) {
                jex.filter((ctx, chain) -> {
                    if (ctx.path().startsWith("/diagnostics") && !"Bearer test".equals(ctx.header("Authorization"))) {
                        ctx.status(403).text("denied");
                    } else {
                        chain.proceed();
                    }
                });
                super.registerRoutes(jex);
            }
        };
        var calls = new AtomicInteger();
        app.enableDiagnostics();
        app.diagnosticRegistry().register("jobs", () -> "jobs=" + calls.incrementAndGet());
        server = app.start(0);
        for (String suffix : new String[]{"", "/jobs", "/all", "/unknown"}) {
            assertEquals("denied", get("/diagnostics" + suffix, 403));
        }
        assertEquals(0, calls.get());
        get("/ok", 200);
        assertEquals("jobs=1", request("/diagnostics/jobs", 200, "Authorization", "Bearer test").body());
        assertTrue(request("/diagnostics/all", 200, "Authorization", "Bearer test").body().contains("jobs=2"));
    }

    @Test
    void diagnosticReadsDoNotChangeHttpMetrics() throws Exception {
        var app = new App();
        var calls = new AtomicInteger();
        app.enableDiagnostics();
        app.diagnosticRegistry().register("jobs", () -> String.valueOf(calls.incrementAndGet()));
        server = app.enableMonitoring().start(0);
        get("/ok", 200);
        var mapper = new ObjectMapper();
        var before = mapper.readTree(get("/statlite/metrics", 200)).required("metrics");
        assertEquals(1, before.required("requests_total").asInt());
        get("/diagnostics", 200);
        assertEquals(0, calls.get());
        get("/diagnostics/jobs", 200);
        get("/diagnostics/all", 200);
        get("/diagnostics/missing", 404);
        var after = mapper.readTree(get("/statlite/metrics", 200)).required("metrics");
        assertEquals(2, calls.get());
        for (String key : new String[]{"requests_total", "responses_404_total", "responses_4xx_total",
                "responses_5xx_total", "request_duration_seconds_total"}) {
            assertEquals(before.required(key), after.required(key), key);
        }
    }

    @Test
    void disabledDiagnosticsLeaveApplicationTrafficAndMissingRoutesCounted() throws Exception {
        var app = new App() {
            protected void registerRoutes(Jex jex) {
                jex.config(config -> config.host("127.0.0.1"));
                jex.get("/diagnostics/jobs", ctx -> ctx.text("ordinary"));
            }
        };
        server = app.enableMonitoring().start(0);
        get("/diagnostics", 404);
        assertEquals("ordinary", request("/diagnostics/jobs", 200).body());
        get("/diagnostics/all", 404);
        var metrics = new ObjectMapper().readTree(get("/statlite/metrics", 200)).required("metrics");
        assertEquals(3, metrics.required("requests_total").asInt());
        assertEquals(2, metrics.required("responses_404_total").asInt());
    }
}
