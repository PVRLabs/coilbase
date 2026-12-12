package pvrlabs.coilbase.example.hello;

import io.avaje.jex.Jex;
import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;

/** Supplies H2, initializes its schema and explicitly wires the controller and its dependencies. */
public class HelloApplication extends CoilBaseJexApplication {
    private final Config config;

    public HelloApplication() {
        this(Config.DEFAULTS);
    }

    private HelloApplication(Config config) {
        this.config = config;
    }

    @Override protected DataSource createPrimaryDataSource() {
        return createHikariPool("jdbc:h2:mem:hello;DB_CLOSE_DELAY=-1", "sa", "", 1, config.maxPoolSize());
    }

    @Override protected void registerRoutes(Jex jex) {
        db().executeScriptResource("/schema.sql");
        var repository = new GreetingRepository(db());
        var service = new GreetingService(db(), repository);
        var controller = new GreetingController(service);
        jex.routing(new GreetingController$Route(controller));
    }

    @Override protected void configureErrorHandling() {
        mapError(GreetingService.InvalidNameException.class, 400);
    }

    public static void main(String[] args) {
        boolean checkConfig = args.length == 1 && "--check-config".equals(args[0]);
        if (args.length != 0 && !checkConfig) {
            System.err.println("Usage: java -jar hello-coilbase.jar [--check-config]");
            System.exit(2);
            return;
        }
        var config = Config.load();
        if (checkConfig) return;
        new HelloApplication(config).enableStaticResources().start(config.port());
    }

    private record Config(int port, int maxPoolSize) {
        private static final Config DEFAULTS = new Config(8080, 4);

        static Config load() {
            var properties = new ConfigProperties();
            return new Config(
                    properties.integer("hello.http.port", "PORT", DEFAULTS.port(), 0, 65535),
                    properties.integer("hello.db.pool.max-size", "HELLO_DB_POOL_MAX_SIZE",
                            DEFAULTS.maxPoolSize(), 1, Integer.MAX_VALUE));
        }
    }

    private static HikariDataSource createHikariPool(
            String jdbcUrl, String username, String password, int minIdle, int maxPoolSize) {
        var pool = new HikariDataSource();
        pool.setJdbcUrl(jdbcUrl);
        pool.setUsername(username);
        pool.setPassword(password);
        pool.setMinimumIdle(minIdle);
        pool.setMaximumPoolSize(maxPoolSize);
        return pool;
    }
}
