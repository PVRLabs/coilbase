import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;

public class HikariSmoke {
    static final String PROVIDER = "provider=HikariCP\nstatus=";

    private static void isolation() throws Exception {
        var probes = new AtomicInteger();
        var wrapped = wrapper(null, probes);
        try (var app = new Smoke(wrapped, false, true)) {
            app.read("/database-pool", 404);
        }
        try (var app = new Smoke(wrapped, true, false)) {
            app.expect(null);
        }
        Smoke.check(probes.get() == 0, "unexpected detection");
        try (var app = new Smoke(Smoke.database(), true, true)) {
            app.expect("status=unsupported");
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            switch (args[0]) {
                case "isolation" -> isolation();
                case "unused" -> Smoke.serve(Smoke.database());
                case "active" -> {
                    try (var pool = new HikariDataSource()) {
                        pool.setDataSource(Smoke.database());
                        pool.setMaximumPoolSize(1);
                        Smoke.serve(pool);
                    }
                }
                default -> throw new IllegalArgumentException(args[0]);
            }
            return;
        }
        isolation();
        saturation();
        failuresAndWrappers();
    }

    private static void saturation() throws Exception {
        var borrows = new AtomicInteger();
        var pool = new HikariDataSource() {
            @Override public Connection getConnection() throws SQLException {
                borrows.incrementAndGet();
                return super.getConnection();
            }
        };
        try (pool; var app = new Smoke(pool, true, true)) {
            pool.setDataSource(Smoke.database());
            pool.setMaximumPoolSize(1);
            app.expect(PROVIDER + "uninitialized");
            Smoke.check(borrows.get() == 0, "unexpected lazy borrow");
            Smoke.check(pool.getHikariPoolMXBean() == null, "lazy pool started");
            try (var executor = Executors.newSingleThreadExecutor()) {
                Future<?> borrower;
                try (var held = pool.getConnection()) {
                    borrower = executor.submit(() -> {
                        try (var second = pool.getConnection()) {
                            Smoke.check(!second.isClosed(), "borrower received closed connection");
                        }
                        return null;
                    });
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                    String body;
                    do {
                        body = app.read("/database-pool", 200);
                    } while (body.endsWith("waiting=0") && System.nanoTime() < deadline);
                    Smoke.check(body.matches(PROVIDER + "running\nactive=1\nidle=\\d+\ntotal=\\d+\nmax=1\nwaiting=[1-9]\\d*"), body);
                }
                borrower.get(10, TimeUnit.SECONDS);
                String recovered = app.read("/database-pool", 200);
                Smoke.check(recovered.matches(PROVIDER + "running\nactive=0\nidle=\\d+\ntotal=\\d+\nmax=1\nwaiting=0"), recovered);
            }
            Smoke.check(borrows.get() == 2, "expected only holder and waiting borrower");
            pool.close();
            app.expect(PROVIDER + "closed");
        }
    }

    private static void failuresAndWrappers() throws Exception {
        try (var pool = new HikariDataSource(); var app = new Smoke(pool, true, true)) {
            pool.setJdbcUrl("jdbc:h2:mem:missing;IFEXISTS=TRUE");
            pool.setInitializationFailTimeout(1);
            try (var unexpected = pool.getConnection()) {
                throw new AssertionError("missing database opened");
            } catch (SQLException expected) {
                Smoke.check(expected.getErrorCode() == 90146, expected.toString());
            }
            app.expect(PROVIDER + "uninitialized");
        }

        var probes = new AtomicInteger();
        try (var pool = new HikariDataSource()) {
            var wrapped = wrapper(pool, probes);
            try (var app = new Smoke(wrapped, true, true)) {
                app.expect(PROVIDER + "uninitialized");
                Smoke.check(probes.get() == 1, "repeated detection");
            }
        }
        for (Object value : new Object[]{null, "wrong type", new SQLException("secret"), new NoClassDefFoundError()}) {
            try (var app = new Smoke(wrapper(value, probes), true, true)) {
                app.expect(value instanceof Error ? "status=unavailable" : "status=unsupported");
            }
        }
        var samples = new AtomicInteger();
        var broken = new HikariDataSource() {
            @Override public HikariPoolMXBean getHikariPoolMXBean() {
                samples.incrementAndGet();
                throw new NoSuchMethodError("secret");
            }
        };
        try (var app = new Smoke(broken, true, true)) {
            app.expect(PROVIDER + "unavailable");
            Smoke.check(samples.get() == 1, "adapter retried");
        }
    }

    static DataSource wrapper(Object value, AtomicInteger probes) {
        return (DataSource) Proxy.newProxyInstance(HikariSmoke.class.getClassLoader(),
                new Class<?>[]{DataSource.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isWrapperFor" -> {
                        probes.incrementAndGet();
                        yield args[0] == HikariDataSource.class && value != null;
                    }
                    case "unwrap" -> {
                        if (value instanceof Throwable failure) throw failure;
                        yield value;
                    }
                    case "toString" -> "wrapper";
                    default -> throw new AssertionError(method);
                });
    }
}
