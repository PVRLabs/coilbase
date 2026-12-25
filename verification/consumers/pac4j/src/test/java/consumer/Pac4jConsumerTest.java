package consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.avaje.jex.Jex;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.pac4j.core.profile.CommonProfile;
import org.pac4j.core.profile.UserProfile;
import org.pac4j.http.client.indirect.FormClient;
import pvrlabs.coilbase.jex.pac4j.Pac4jBrowser;

class Pac4jConsumerTest {
    @Test
    void stagedModuleSupportsBrowserLogin() throws Exception {
        var origin = URI.create("https://localhost");
        var form = new FormClient(origin + "/login", (call, credentials) -> {
            var profile = new CommonProfile();
            profile.setId("consumer-user");
            credentials.setUserProfile(profile);
            return Optional.of(credentials);
        });
        form.setCallbackUrl(origin + "/login");
        var browser = new Pac4jBrowser(origin, form, Duration.ofMinutes(1), 8);
        var server = Jex.create().config(config -> config.host("127.0.0.1")).port(0)
            .get("/csrf", request -> request.text(browser.csrfToken(request)))
            .post("/login", browser::login)
            .get("/account", browser.require(request -> request.text(request.attribute(UserProfile.class).getId())))
            .start();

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
        } finally {
            server.shutdown();
        }
    }

    private static HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5));
    }
}
