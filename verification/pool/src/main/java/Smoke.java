import io.avaje.jex.Jex;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;

class Smoke extends CoilBaseJexApplication implements AutoCloseable {
    private final DataSource source;
    private final Jex.Server server;
    private HttpClient client;

    Smoke(DataSource source, boolean enabled, String exclude) {
        this.source = source;
        enableDiagnostics(new ConfigProperties(Map.of("coilbase.diagnostics.enabled",
                Boolean.toString(enabled), "coilbase.diagnostics.exclude", exclude)));
        server = start(0);
    }

    static JdbcDataSource database() {
        var db = new JdbcDataSource();
        db.setURL("jdbc:h2:mem:snapshot");
        return db;
    }

    static void serve(DataSource source) throws Exception {
        try (var app = new Smoke(source, true, ""); var held = source.getConnection()) {
            System.out.println("READY " + app.server.port());
            System.in.read();
        }
    }

    protected DataSource createPrimaryDataSource() { return source; }
    protected void registerRoutes(Jex jex) { jex.config(config -> config.host("127.0.0.1")); }

    String read(String suffix, int status) throws Exception {
        if (client == null) client = HttpClient.newHttpClient();
        var uri = URI.create("http://127.0.0.1:" + server.port() + "/diagnostics" + suffix);
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        check(response.statusCode() == status, suffix + response.statusCode());
        return response.body();
    }

    void expect(String expected) throws Exception {
        boolean present = expected != null;
        check(read("", 200).contains("/diagnostics/database-pool") == present, "index");
        String body = read("/database-pool", present ? 200 : 404);
        if (present) check(body.equals(expected), body);
        String all = read("/all", 200);
        check(all.contains("== application ==") && (present
                ? all.contains("== database-pool ==\n" + expected + "\n")
                : !all.contains("== database-pool ==")), all);
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public void close() {
        if (client != null) client.close();
        server.shutdown();
    }
}
