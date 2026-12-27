import io.avaje.jex.Jex;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;

public class AbsentSmoke {
    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            Smoke.serve(Smoke.database());
            return;
        }
        verifyAuthentication();
        try (var app = new Smoke(null, true, true)) {
            app.expect(null);
        }
        var db = Smoke.database();
        try (var app = new Smoke(db, true, true); var held = db.getConnection()) {
            app.expect("status=unsupported");
            String memory = app.read("/memory", 200);
            Smoke.check(memory.startsWith("heapUsedBytes="), memory);
            String all = app.read("/all", 200);
            Smoke.check(all.contains("== memory ==\nheapUsedBytes="), all);
        }
    }

    private static void verifyAuthentication() throws Exception {
        var missing = new AuthApp();
        missing.enableDiagnostics();
        try {
            var server = missing.start(0);
            server.shutdown();
            throw new AssertionError("Missing authentication choice accepted");
        } catch (IllegalStateException expected) {
            Smoke.check(expected.getMessage().startsWith("Diagnostics enabled."), "missing startup choice");
        }

        String username = System.getenv("SMOKE_DIAGNOSTICS_USER");
        String password = System.getenv("SMOKE_DIAGNOSTICS_PASSWORD");
        Smoke.check(username != null && password != null, "missing smoke credentials");
        var app = new AuthApp();
        app.enableDiagnostics().basicAuth(username, password);
        var server = app.start(0);
        try (var client = HttpClient.newHttpClient()) {
            var uri = URI.create("http://127.0.0.1:" + server.port() + "/diagnostics/all");
            var builder = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5));
            var denied = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            Smoke.check(denied.statusCode() == 401 && denied.body().isEmpty(), "missing credential");
            Smoke.check(denied.headers().firstValue("WWW-Authenticate").orElse("")
                    .equals("Basic realm=\"diagnostics\", charset=\"UTF-8\""), "challenge");
            var previous = System.getenv("SMOKE_DIAGNOSTICS_PREVIOUS_PASSWORD");
            if (previous != null) {
                var stale = client.send(builder.setHeader("Authorization", basic(username, previous)).build(),
                        HttpResponse.BodyHandlers.ofString());
                Smoke.check(stale.statusCode() == 401 && stale.body().isEmpty(), "previous credential");
            }
            var accepted = client.send(builder.setHeader("Authorization", basic(username, password)).build(),
                    HttpResponse.BodyHandlers.ofString());
            Smoke.check(accepted.statusCode() == 200 && accepted.body().contains("== application =="),
                    "runtime credential");
            Smoke.check(!accepted.body().contains(username) && !accepted.body().contains(password)
                    && !accepted.body().contains(basic(username, password).substring(6)), "credential disclosure");
        } finally {
            server.shutdown();
        }
    }

    private static String basic(String username, String password) {
        return "Basic " + Base64.getEncoder().encodeToString(
                (username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private static final class AuthApp extends CoilBaseJexApplication {
        @Override
        protected void registerRoutes(Jex jex) {
            jex.config(config -> config.host("127.0.0.1"));
        }
    }
}
