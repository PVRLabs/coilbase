package example;

import com.zaxxer.hikari.HikariDataSource;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import javax.sql.DataSource;
import org.pac4j.core.credentials.authenticator.Authenticator;
import org.pac4j.http.client.direct.DirectBearerAuthClient;
import org.pac4j.http.client.indirect.FormClient;
import org.springframework.security.crypto.bcrypt.BCrypt;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.RepositoryContext;
import pvrlabs.coilbase.jex.pac4j.Pac4jBearer;
import pvrlabs.coilbase.jex.pac4j.Pac4jBrowser;

class TaskConfiguration {
    private final int port;
    private final URI origin;
    private final String alicePassword;
    private final String bobPassword;
    private final String apiToken;

    TaskConfiguration(ConfigProperties properties) {
        port = properties.integer("tasks.http.port", "PORT", 8080, 0, 65535);
        origin = URI.create(properties.string("tasks.origin", "TASKS_ORIGIN", "https://localhost:" + port));
        alicePassword = password(properties, "tasks.alice.password", "TASKS_ALICE_PASSWORD");
        bobPassword = password(properties, "tasks.bob.password", "TASKS_BOB_PASSWORD");
        apiToken = properties.required("tasks.api.token", "TASKS_API_TOKEN");
    }

    int port() {
        return port;
    }

    /** CoilBase closes this pool when the application shuts down. */
    DataSource createDataSource() {
        var pool = new HikariDataSource();
        pool.setJdbcUrl("jdbc:h2:mem:tasks-" + UUID.randomUUID());
        pool.setUsername("sa");
        pool.setMaximumPoolSize(4);
        pool.setMinimumIdle(1);
        return pool;
    }

    final TaskComponents create(RepositoryContext db) {
        db.executeScriptResource("/schema.sql");
        var users = new UserRepository(db);
        var tasks = new TaskService(new TaskRepository(db));
        seed(db, users, tasks);

        // pac4j handles credential extraction and passes the credentials to application code.
        var authentication = new TaskAuthentication(users, apiToken);
        var form = new FormClient(origin + "/login",
            (context, credentials) -> authentication.password(credentials));
        form.setCallbackUrl(origin + "/login");
        var browser = new Pac4jBrowser(origin, form, Duration.ofMinutes(30), 1024);
        var bearer = new Pac4jBearer(origin, new DirectBearerAuthClient(bearerAuthenticator(authentication)));
        return new TaskComponents(tasks, browser, bearer);
    }

    protected Authenticator bearerAuthenticator(TaskAuthentication authentication) {
        return (context, credentials) -> authentication.bearer(credentials);
    }

    private void seed(RepositoryContext db, UserRepository users, TaskService tasks) {
        String aliceHash = BCrypt.hashpw(alicePassword, BCrypt.gensalt());
        String bobHash = BCrypt.hashpw(bobPassword, BCrypt.gensalt());
        db.transactional(() -> {
            users.insert("alice", aliceHash);
            users.insert("bob", bobHash);
            tasks.add(users.findByUsername("alice").orElseThrow().id(), "Reserve a library book");
            tasks.add(users.findByUsername("bob").orElseThrow().id(), "Send the meeting notes");
        });
    }

    private static String password(ConfigProperties properties, String property, String environment) {
        String password = properties.required(property, environment);
        if (TaskAuthentication.exceedsPasswordLimit(password)) {
            throw new IllegalArgumentException(property + " exceeds bcrypt's "
                + TaskAuthentication.MAX_PASSWORD_BYTES + "-byte limit");
        }
        return password;
    }
}
