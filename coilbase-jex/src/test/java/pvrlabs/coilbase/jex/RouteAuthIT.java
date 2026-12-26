package pvrlabs.coilbase.jex;

import static org.junit.jupiter.api.Assertions.*;

import io.avaje.jex.Jex;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;

class RouteAuthIT {
    private static final String TOKEN = "aZ9-._~+/==";
    private static final String BASIC = "Basic b3BlcmF0b3I6c2VjcmV0";
    @AutoClose
    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void rejectsInvalidConfigurationWithoutEchoingSecrets() {
        for (String token : new String[]{null, "", " ", "Bearer secret", "a=b", "=", "a,b", "a\r\nb", "café"}) {
            var failure = assertThrows(IllegalArgumentException.class, () -> new BearerAuth(token));
            assertEquals("Invalid Bearer token", failure.getMessage());
        }
    }

    @Test
    void filtersChallengeOnlyTheirOwnRoutesAndSkipRejectedHandlers() throws Exception {
        var calls = new AtomicInteger();
        var app = new CoilBaseJexApplication() {
            @Override
            protected void registerRoutes(Jex jex) {
                jex.config(config -> config.host("127.0.0.1"));
                jex.routing().filter("/admin", new BasicAuth("admin", "operator", "secret"));
                jex.routing().filter("/jobs", new BearerAuth(TOKEN));
                jex.get("/admin", ctx -> ctx.text("admin " + calls.incrementAndGet()));
                jex.get("/jobs", ctx -> ctx.text("jobs " + calls.incrementAndGet()));
                jex.get("/public", ctx -> ctx.text("public"));
            }
        };
        var server = app.start(0);
        try {
            var base = URI.create("http://127.0.0.1:" + server.port());
            var jobs = base.resolve("/jobs");
            var admin = base.resolve("/admin");
            assertEquals("public", request(base.resolve("/public"), 200).body());
            String bearer = "Bearer " + TOKEN;
            for (String denied : new String[]{BASIC, "Bearer", "BearerX " + TOKEN, "Bearer" + TOKEN,
                    "Bearer AZ9-._~+/==", bearer + "=", bearer + ", " + bearer}) {
                challenge(jobs, "Bearer", denied);
            }
            challenge(jobs, "Bearer");
            challenge(jobs, "Bearer", bearer, bearer);
            challenge(admin, "Basic realm=\"admin\", charset=\"UTF-8\"", bearer);
            assertEquals(0, calls.get());
            assertEquals("jobs 1", request(jobs, 200, "bEaReR   " + TOKEN).body());
            assertEquals("admin 2", request(admin, 200, BASIC).body());
        } finally {
            server.shutdown();
        }
    }

    private void challenge(URI uri, String expected, String... credentials) throws Exception {
        var response = request(uri, 401, credentials);
        assertEquals(expected, response.headers().firstValue("WWW-Authenticate").orElseThrow());
        assertEquals("", response.body());
    }

    private HttpResponse<String> request(URI uri, int status, String... credentials) throws Exception {
        var builder = HttpRequest.newBuilder(uri);
        for (String credential : credentials) builder.header("Authorization", credential);
        var response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode());
        return response;
    }
}
