package pvrlabs.coilbase.jex.pac4j;

import static org.junit.jupiter.api.Assertions.*;

import io.avaje.jex.Jex;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pac4j.core.credentials.Credentials;
import org.pac4j.core.credentials.TokenCredentials;
import org.pac4j.core.credentials.UsernamePasswordCredentials;
import org.pac4j.core.credentials.authenticator.Authenticator;
import org.pac4j.core.profile.CommonProfile;
import org.pac4j.core.profile.UserProfile;
import org.pac4j.http.client.direct.DirectBearerAuthClient;
import org.pac4j.http.client.indirect.FormClient;

class Pac4jIT {
    private static final URI ORIGIN = URI.create("https://localhost");
    private static final String FORM = "username=alice&password=example";
    private static final Duration TTL = Duration.ofMinutes(5);
    private final HttpClient http = HttpClient.newHttpClient();
    private final AtomicLong now = new AtomicLong();
    private Jex.Server server;
    private volatile Runnable beforeAuthentication = () -> {};

    @BeforeEach
    void start() {
        var form = new FormClient(ORIGIN + "/login", (context, credentials) -> {
            var input = (UsernamePasswordCredentials) credentials;
            beforeAuthentication.run();
            return "alice".equals(input.getUsername()) && "example".equals(input.getPassword())
                ? identity(input, "alice") : Optional.empty();
        });
        form.setCallbackUrl(ORIGIN + "/login");
        var browser = new Pac4jBrowser(ORIGIN, form, TTL, 1, now::get);
        Authenticator authenticator = (context, credentials) ->
            "api-token".equals(((TokenCredentials) credentials).getToken())
                ? identity(credentials, "automation") : Optional.empty();
        var bearer = new Pac4jBearer(ORIGIN, new DirectBearerAuthClient(authenticator));
        server = Jex.create().config(config -> config.host("127.0.0.1")).port(0)
            .get("/login", c -> c.text(browser.csrfToken(c)))
            .post("/login", browser::login)
            .get("/csrf", browser.require(c -> c.text(browser.csrfToken(c))))
            .routing(routes -> routes.head("/me", browser.require(c -> c.writeEmpty(200))))
            .get("/me", browser.require(c -> c.text(c.attribute(UserProfile.class).getId())))
            .put("/change", browser.require(c -> c.writeEmpty(204)))
            .post("/change", browser.require(c -> c.writeEmpty(204)))
            .get("/logout", browser::logout)
            .post("/logout", browser::logout)
            .get("/api/me", bearer.require(c -> c.text(c.attribute(UserProfile.class).getId())))
            .start();
    }

    @AfterEach
    void stop() {
        try (http) {
            if (server != null) {
                server.shutdown();
            }
        }
    }

    @Test
    void authenticatesAndRotatesSessionAndCsrfToken() throws Exception {
        var loginPage = send("/login", null, null, null, null);
        String anonymous = cookie(loginPage);
        assertEquals(403, send("/login", FORM, anonymous, null, null).statusCode());
        assertEquals(401, send("/login", "username=alice&password=bad", anonymous,
            loginPage.body(), null).statusCode());
        var login = send("/login", FORM + "&pac4jCsrfToken=" + loginPage.body(), anonymous, null, null);
        assertEquals(204, login.statusCode());
        String authenticated = cookie(login);
        assertNotEquals(anonymous, authenticated);
        assertEquals(401, send("/me", null, anonymous, null, null).statusCode());
        assertEquals("alice", send("/me", null, authenticated, null, null).body());
        var head = request("/me", null, authenticated, null, null)
            .method("HEAD", HttpRequest.BodyPublishers.noBody()).build();
        assertEquals(200, http.send(head, HttpResponse.BodyHandlers.discarding()).statusCode());
        var put = request("/change", null, authenticated, null, null)
            .PUT(HttpRequest.BodyPublishers.noBody()).build();
        assertEquals(403, http.send(put, HttpResponse.BodyHandlers.discarding()).statusCode());
        assertEquals(403, send("/change", "", authenticated, loginPage.body(), null).statusCode());

        String token = send("/csrf", null, authenticated, null, null).body();
        assertEquals(204, send("/change", "", authenticated, token, null).statusCode());
        assertEquals(405, send("/logout", null, authenticated, token, null).statusCode());
        assertEquals(403, send("/logout", "", authenticated, null, null).statusCode());
        var logout = send("/logout", "", authenticated, token, null);
        assertEquals(204, logout.statusCode());
        assertEquals(BrowserSessions.COOKIE + "=", cookie(logout));
        assertTrue(logout.headers().firstValue("Set-Cookie").orElseThrow().contains("Expires="));
        assertEquals(401, send("/me", null, authenticated, null, null).statusCode());
    }

    @Test
    void expiresSessionsAndKeepsBearerCredentialsIsolated() throws Exception {
        var page = send("/login", null, null, null, null);
        String session = cookie(send("/login", FORM, cookie(page), page.body(), null));
        assertEquals(401, send("/api/me", null, session, null, null).statusCode());
        assertEquals(401, send("/me", null, null, null, "api-token").statusCode());
        assertEquals(401, send("/api/me", null, null, null, "bad-token").statusCode());
        var api = send("/api/me", null, session, null, "api-token");
        assertEquals(200, api.statusCode());
        assertEquals("automation", api.body());
        assertTrue(api.headers().allValues("Set-Cookie").isEmpty());
        now.set(TTL.toNanos());
        assertEquals(401, send("/me", null, session, null, null).statusCode());
    }

    @Test
    void acceptsParameterizedFormMediaTypes() throws Exception {
        var page = send("/login", null, null, null, null);
        var login = request("/login", "username=al%69ce&password=example&pac4jCsrfToken=" + page.body(),
            cookie(page), null, null)
            .setHeader("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8").build();
        var response = http.send(login, HttpResponse.BodyHandlers.ofString());
        assertEquals(204, response.statusCode());
        String session = cookie(response);
        String token = send("/csrf", null, session, null, null).body();
        var change = request("/change", "pac4jCsrfToken=" + token, session, null, null)
            .setHeader("Content-Type", "Application/X-WWW-Form-Urlencoded; Charset=UTF-8").build();
        assertEquals(204, http.send(change, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    // Test authentication rejection, not upstream request-size enforcement
    // or HTTP 413 delivery. See PVRLabs/coilbase#18.
    @Test
    void rejectsMalformedFormBeforeAuthentication() throws Exception {
        var page = send("/login", null, null, null, null);
        String anonymous = cookie(page);
        beforeAuthentication = () -> fail("Rejected forms must not reach the authenticator");

        var response = send("/login", FORM + "&extra=%ZZ", anonymous, page.body(), null);
        assertEquals(400, response.statusCode());
        assertTrue(response.headers().allValues("Set-Cookie").isEmpty());
        assertEquals(401, send("/me", null, anonymous, null, null).statusCode());
    }

    @Test
    void lateLoginPageCannotOverwriteAuthenticatedCookie() throws Exception {
        var page = send("/login", null, null, null, null);
        String anonymous = cookie(page);
        var login = send("/login", FORM, anonymous, page.body(), null);
        assertEquals(204, login.statusCode());
        String authenticated = cookie(login);

        // A request sent before the browser received the login response still carries the old ID.
        var stalePage = send("/login", null, anonymous, null, null);
        String replacement = cookie(stalePage);
        assertTrue(replacement.startsWith(BrowserSessions.LOGIN_COOKIE + "="));
        assertTrue(authenticated.startsWith(BrowserSessions.COOKIE + "="));
        assertNotEquals(anonymous, replacement);

        // Apply the stale response's cookie last and send both cookies back.
        String cookies = authenticated + "; " + replacement;
        assertEquals("alice", send("/me", null, cookies, null, null).body());
        assertEquals(401, send("/me", null, replacement, null, null).statusCode());
    }

    @Test
    void anonymousCachePressureDoesNotEvictAuthenticatedSession() throws Exception {
        var page = send("/login", null, null, null, null);
        var login = send("/login", FORM, cookie(page), page.body(), null);
        assertEquals(204, login.statusCode());
        String authenticated = cookie(login);

        var requests = new ArrayList<CompletableFuture<HttpResponse<String>>>();
        for (int index = 0; index < 8; index++) {
            requests.add(http.sendAsync(request("/login", null, null, null, null).build(),
                HttpResponse.BodyHandlers.ofString()));
        }
        var anonymousCookies = new HashSet<String>();
        for (var pending : requests) {
            var response = pending.get(5, TimeUnit.SECONDS);
            assertEquals(200, response.statusCode());
            anonymousCookies.add(cookie(response));
        }
        assertEquals(requests.size(), anonymousCookies.size());
        assertEquals("alice", send("/me", null, authenticated, null, null).body());
    }

    @Test
    void concurrentLoginsCannotReuseTheSameSession() throws Exception {
        var page = send("/login", null, null, null, null);
        String anonymous = cookie(page);
        var authenticating = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        beforeAuthentication = () -> {
            authenticating.countDown();
            await(release);
        };
        var first = http.sendAsync(request("/login", FORM, anonymous, page.body(), null).build(),
            HttpResponse.BodyHandlers.ofString());
        var second = http.sendAsync(request("/login", FORM, anonymous, page.body(), null).build(),
            HttpResponse.BodyHandlers.ofString());
        try {
            await(authenticating);
        } finally {
            release.countDown();
        }
        var responses = List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
        assertEquals(List.of(204, 403), responses.stream().map(HttpResponse::statusCode).sorted().toList());
        var success = responses.stream().filter(r -> r.statusCode() == 204).findFirst().orElseThrow();
        assertEquals("alice", send("/me", null, cookie(success), null, null).body());
        assertEquals(401, send("/me", null, anonymous, null, null).statusCode());
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS), "Timed out waiting for authentication");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private HttpResponse<String> send(String path, String form, String cookie, String csrf, String bearer)
            throws Exception {
        return http.send(request(path, form, cookie, csrf, bearer).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path, String form, String cookie, String csrf, String bearer) {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path))
            .timeout(Duration.ofSeconds(10));
        if (form != null) {
            request.header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form));
        }
        if (cookie != null) request.header("Cookie", cookie);
        if (csrf != null) request.header(Pac4jBrowser.CSRF_TOKEN, csrf);
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        return request;
    }

    private static String cookie(HttpResponse<String> response) {
        String header = response.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(header.startsWith(BrowserSessions.COOKIE + "=")
            || header.startsWith(BrowserSessions.LOGIN_COOKIE + "="));
        assertTrue(header.contains("Secure"));
        assertTrue(header.contains("HttpOnly"));
        assertTrue(header.contains("SameSite=Lax"));
        assertTrue(header.contains("Path=/"));
        assertFalse(header.contains("Domain="));
        return header.split(";", 2)[0];
    }

    private static Optional<Credentials> identity(Credentials credentials, String id) {
        var profile = new CommonProfile();
        profile.setId(id);
        credentials.setUserProfile(profile);
        return Optional.of(credentials);
    }
}
