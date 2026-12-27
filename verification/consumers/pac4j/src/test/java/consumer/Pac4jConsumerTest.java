package consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.avaje.jex.Jex;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.pac4j.core.profile.CommonProfile;
import org.pac4j.core.profile.UserProfile;
import org.pac4j.http.client.indirect.FormClient;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;
import pvrlabs.coilbase.jex.pac4j.Pac4jBrowser;

class Pac4jConsumerTest {
    @Test
    void browserLoginAndDiagnosticsRequireSeparateCredentials() throws Exception {
        var origin = URI.create("https://localhost");
        var form = new FormClient(origin + "/login", (call, credentials) -> {
            var profile = new CommonProfile();
            profile.setId("consumer-user");
            credentials.setUserProfile(profile);
            return Optional.of(credentials);
        });
        form.setCallbackUrl(origin + "/login");
        var browser = new Pac4jBrowser(origin, form, Duration.ofMinutes(1), 8);
        var app = new CoilBaseJexApplication() {
            @Override
            protected void registerRoutes(Jex jex) {
                jex.config(config -> config.host("127.0.0.1"))
                    .get("/csrf", request -> request.text(browser.csrfToken(request)))
                    .post("/login", browser::login)
                    .get("/account", browser.require(request -> request.text(request.attribute(UserProfile.class).getId())));
            }
        };
        app.enableDiagnostics().basicAuth("ops", "fixture");
        var server = app.start(0);

        try (var http = HttpClient.newHttpClient()) {
            String address = "http://127.0.0.1:" + server.port();
            var csrf = http.send(request(address + "/csrf").build(), BodyHandlers.ofString());
            assertEquals(200, csrf.statusCode());
            String anonymous = csrf.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
            var login = http.send(request(address + "/login")
                .header("Cookie", anonymous)
                .header(Pac4jBrowser.CSRF_TOKEN, csrf.body())
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("username=fixture&password=fixture"))
                .build(), BodyHandlers.ofString());
            assertEquals(204, login.statusCode());

            String authenticated = login.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
            var account = http.send(request(address + "/account").header("Cookie", authenticated).build(),
                BodyHandlers.ofString());
            assertEquals(200, account.statusCode());
            assertEquals("consumer-user", account.body());

            String basic = "Basic " + Base64.getEncoder().encodeToString(
                "ops:fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            assertEquals(401, http.send(request(address + "/diagnostics").header("Cookie", authenticated).build(),
                BodyHandlers.discarding()).statusCode());
            assertEquals(200, http.send(request(address + "/diagnostics").header("Authorization", basic).build(),
                BodyHandlers.discarding()).statusCode());
            assertEquals(401, http.send(request(address + "/account").header("Authorization", basic).build(),
                BodyHandlers.discarding()).statusCode());
        } finally {
            server.shutdown();
        }
    }

    private static HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5));
    }
}
