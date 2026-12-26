package example;

import com.zaxxer.hikari.HikariDataSource;
import io.avaje.jex.Jex;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import javax.sql.DataSource;
import org.pac4j.core.credentials.authenticator.Authenticator;
import org.pac4j.http.client.direct.DirectBearerAuthClient;
import org.pac4j.http.client.indirect.FormClient;
import org.springframework.security.crypto.bcrypt.BCrypt;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;
import pvrlabs.coilbase.jex.pac4j.Pac4jBearer;
import pvrlabs.coilbase.jex.pac4j.Pac4jBrowser;

public final class TaskTrackerApplication extends CoilBaseJexApplication {
    private final Config config;

    TaskTrackerApplication(Config config) {
        this.config = config;
    }

    public static void main(String[] args) {
        var config = Config.load(new ConfigProperties());
        new TaskTrackerApplication(config).enableStaticResources().start(config.port());
    }

    @Override
    protected DataSource createPrimaryDataSource() {
        // CoilBase owns the pool and closes it when the application shuts down.
        var pool = new HikariDataSource();
        pool.setJdbcUrl("jdbc:h2:mem:tasks-" + UUID.randomUUID());
        pool.setUsername("sa");
        pool.setMaximumPoolSize(4);
        pool.setMinimumIdle(1);
        return pool;
    }

    @Override
    protected void registerRoutes(Jex jex) {
        jex.config(settings -> settings.host("127.0.0.1"));
        db().executeScriptResource("/schema.sql");
        var users = new UserRepository(db());
        var tasks = new TaskRepository(db());
        seed(users, tasks);

        // pac4j handles credential extraction and passes the credentials to application code.
        var authentication = new TaskAuthentication(users, config.apiToken());
        var form = new FormClient(config.origin() + "/login",
            (context, credentials) -> authentication.password(credentials));
        form.setCallbackUrl(config.origin() + "/login");
        Authenticator verifyToken = (context, credentials) -> authentication.bearer(credentials);
        var browser = new Pac4jBrowser(config.origin(), form, Duration.ofMinutes(30), 1024);
        var bearer = new Pac4jBearer(config.origin(), new DirectBearerAuthClient(verifyToken));
        // Keep authentication policy visible alongside registration of the generated routes.
        var signedIn = browser.filter();
        jex.routing().filter("/account", signedIn);
        jex.routing().filter("/tasks", signedIn);
        jex.routing().filter("/tasks/{id}/complete", signedIn);
        jex.routing().filter("/api/*", bearer.filter());

        jex.routing(new TaskController$Route(new TaskController(tasks, browser)));
        jex.routing(new TaskApiController$Route(new TaskApiController(tasks)));
    }

    private void seed(UserRepository users, TaskRepository tasks) {
        String aliceHash = BCrypt.hashpw(config.alicePassword(), BCrypt.gensalt());
        String bobHash = BCrypt.hashpw(config.bobPassword(), BCrypt.gensalt());
        db().transactional(() -> {
            users.insert("alice", aliceHash);
            users.insert("bob", bobHash);
            tasks.insert(users.findByUsername("alice").orElseThrow().id(), "Reserve a library book");
            tasks.insert(users.findByUsername("bob").orElseThrow().id(), "Send the meeting notes");
        });
    }

    record Config(int port, URI origin, String alicePassword, String bobPassword, String apiToken) {
        static Config load(ConfigProperties properties) {
            int port = properties.integer("tasks.http.port", "PORT", 8080, 0, 65535);
            return new Config(port,
                URI.create(properties.string("tasks.origin", "TASKS_ORIGIN", "https://localhost:" + port)),
                password(properties, "tasks.alice.password", "TASKS_ALICE_PASSWORD"),
                password(properties, "tasks.bob.password", "TASKS_BOB_PASSWORD"),
                properties.required("tasks.api.token", "TASKS_API_TOKEN"));
        }

        private static String password(ConfigProperties properties, String property, String environment) {
            String password = properties.required(property, environment);
            if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
                throw new IllegalArgumentException(property + " exceeds bcrypt's 72-byte limit");
            }
            return password;
        }
    }
}
