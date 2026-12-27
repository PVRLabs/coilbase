package example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.pac4j.core.credentials.authenticator.Authenticator;
import pvrlabs.coilbase.ConfigProperties;

class TaskTrackerTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static ConfigProperties properties() {
        return properties("alice-test-password", "bob-test-password");
    }

    private static ConfigProperties properties(String alice, String bob) {
        return new ConfigProperties(Map.of(
            "tasks.http.port", "0",
            "tasks.origin", "https://localhost",
            "tasks.alice.password", alice,
            "tasks.bob.password", bob,
            "tasks.api.token", "alice-test-api-token"));
    }

    @Test
    void configurationAndLoginEnforceBcryptByteLimit() throws Exception {
        String ascii = "a".repeat(72);
        String accented = "é".repeat(36);
        String euros = "€".repeat(25);
        for (String oversized : new String[] {ascii + "x", accented + "x", euros}) {
            var failure = assertThrows(IllegalArgumentException.class,
                () -> new TaskConfiguration(properties(oversized, accented)));
            assertEquals("tasks.alice.password exceeds bcrypt's 72-byte limit", failure.getMessage());
        }

        var config = new TaskConfiguration(properties(ascii, accented));
        var server = new TaskTrackerApplication(config).start(config.port());
        try (var http = HttpClient.newHttpClient()) {
            var client = new Client(http, "http://127.0.0.1:" + server.port());
            client.login("alice", ascii, ascii + "x", euros);
            client.login("bob", accented, accented + "x");
        } finally {
            server.shutdown();
        }
    }

    @Test
    void revokedApiTokenLeavesBrowserLoginAvailable() throws Exception {
        var config = new TaskConfiguration(properties()) {
            @Override
            protected Authenticator bearerAuthenticator(TaskAuthentication authentication) {
                return (context, credentials) -> Optional.empty();
            }
        };
        var server = new TaskTrackerApplication(config).start(config.port());
        try (var http = HttpClient.newHttpClient()) {
            var client = new Client(http, "http://127.0.0.1:" + server.port());
            assertEquals(401, client.send("/api/tasks", null, null, null, "alice-test-api-token").statusCode());
            String alice = client.login("alice", "alice-test-password");
            assertEquals("alice", client.account(alice).username());
        } finally {
            server.shutdown();
        }
    }

    @Test
    void browserAndApiUsersCanOnlyWorkOnTheirOwnTasks() throws Exception {
        var config = new TaskConfiguration(properties());
        var server = new TaskTrackerApplication(config).start(config.port());
        try (var http = HttpClient.newHttpClient()) {
            var client = new Client(http, "http://127.0.0.1:" + server.port());
            assertStaticResources(client);
            assertEquals(401, client.send("/account", null, null, null, null).statusCode());
            assertEquals(401, client.send("/api/tasks", null, null, null, null).statusCode());
            assertEquals(401, client.send("/tasks", "", null, null, null).statusCode());
            assertEquals(401, client.send("/tasks/1/complete", "", null, null, null).statusCode());
            assertEquals(401, client.send("/api/tasks/1/complete", "", null, null, null).statusCode());

            String alice = client.login("alice", "alice-test-password");
            String bob = client.login("bob", "bob-test-password");
            var aliceAccount = client.account(alice);
            var bobAccount = client.account(bob);
            assertEquals("alice", aliceAccount.username());
            assertEquals("bob", bobAccount.username());
            assertEquals("Reserve a library book", aliceAccount.tasks().getFirst().title());
            assertEquals("Send the meeting notes", bobAccount.tasks().getFirst().title());
            assertEquals(1, aliceAccount.tasks().size());
            assertEquals(1, bobAccount.tasks().size());
            String bobTask = "/tasks/" + bobAccount.tasks().getFirst().id() + "/complete";

            String newTask = "{\"title\":\"  Pick up supplies  \"}";
            assertEquals(403, client.send("/tasks", newTask, alice, null, null).statusCode());
            assertEquals(404, client.send(bobTask, "", alice, aliceAccount.csrfToken(), null).statusCode());
            for (String title : new String[] {"   ", "x".repeat(161)}) {
                String invalid = JSON.writeValueAsString(new TaskController.NewTask(title));
                assertEquals(400, client.send("/tasks", invalid, alice, aliceAccount.csrfToken(), null).statusCode());
            }
            assertEquals(204, client.send("/tasks", newTask, alice, aliceAccount.csrfToken(), null).statusCode());

            var api = client.send("/api/tasks", null, null, null, "alice-test-api-token");
            assertEquals(200, api.statusCode());
            var tasks = JSON.readValue(api.body(), TaskRepository.Task[].class);
            assertEquals(2, tasks.length);
            assertEquals("Pick up supplies", tasks[1].title());
            assertFalse(api.body().contains("Send the meeting notes"));
            assertEquals(404, client.send("/api" + bobTask, "", null, null, "alice-test-api-token").statusCode());
            assertEquals(204, client.send(bobTask, "", bob, bobAccount.csrfToken(), null).statusCode());
            assertTrue(client.account(bob).tasks().getFirst().completed());

            assertEquals(403, client.send("/logout", "", alice, null, null).statusCode());
            assertEquals(204, client.send("/logout", "", alice, aliceAccount.csrfToken(), null).statusCode());
            assertEquals(401, client.send("/account", null, alice, null, null).statusCode());
        } finally {
            server.shutdown();
        }
    }

    private static void assertStaticResources(Client client) throws Exception {
        var login = client.send("/", null, null, null, null);
        assertEquals(200, login.statusCode());
        assertTrue(login.body().contains("/login.js"));
        var account = client.send("/account.html", null, null, null, null);
        assertEquals(200, account.statusCode());
        assertTrue(account.body().contains("/account.js"));
        assertFalse(account.body().contains("Reserve a library book"));
        for (String asset : new String[] {"/tasks.css", "/login.js", "/account.js"}) {
            assertEquals(200, client.send(asset, null, null, null, null).statusCode(), asset);
        }
    }

    private record Client(HttpClient http, String origin) {
        String login(String username, String password, String... rejectedPasswords) throws Exception {
            var csrf = send("/login/csrf", null, null, null, null);
            assertEquals(200, csrf.statusCode());
            assertEquals("no-store", csrf.headers().firstValue("Cache-Control").orElseThrow());
            String token = JSON.readValue(csrf.body(), TaskController.LoginForm.class).csrfToken();
            String anonymous = cookie(csrf);
            var rejected = send("/login", "username=" + username + "&password=wrong", anonymous, token, null);
            assertEquals(401, rejected.statusCode());

            String prefix = "username=" + username + "&password=";
            for (String invalid : rejectedPasswords) {
                String body = prefix + URLEncoder.encode(invalid, StandardCharsets.UTF_8);
                assertEquals(401, send("/login", body, anonymous, token, null).statusCode());
            }
            String form = prefix + URLEncoder.encode(password, StandardCharsets.UTF_8);
            var login = send("/login", form, anonymous, token, null);
            assertEquals(204, login.statusCode());
            return cookie(login);
        }

        TaskController.Account account(String cookie) throws Exception {
            var response = send("/account", null, cookie, null, null);
            assertEquals(200, response.statusCode());
            assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
            return JSON.readValue(response.body(), TaskController.Account.class);
        }

        HttpResponse<String> send(String path, String body, String cookie, String csrf, String bearer)
                throws Exception {
            var request = HttpRequest.newBuilder(URI.create(origin + path)).timeout(Duration.ofSeconds(5));
            if (body != null) {
                if (path.equals("/login")) {
                    request.header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                } else if (!body.isEmpty()) {
                    request.header("Content-Type", "application/json");
                }
                request.POST(HttpRequest.BodyPublishers.ofString(body));
            }
            if (csrf != null) {
                request.header("pac4jCsrfToken", csrf);
            }
            if (cookie != null) {
                request.header("Cookie", cookie);
            }
            if (bearer != null) {
                request.header("Authorization", "Bearer " + bearer);
            }
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private static String cookie(HttpResponse<String> response) {
        String header = response.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(header.contains("Secure"));
        assertTrue(header.contains("HttpOnly"));
        assertTrue(header.contains("SameSite=Lax"));
        return header.split(";", 2)[0];
    }
}
