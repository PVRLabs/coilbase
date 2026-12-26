package pvrlabs.coilbase.example.jobs;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.zaxxer.hikari.HikariDataSource;
import io.avaje.jex.Jex;
import io.avaje.jex.http.HttpFilter;
import java.security.MessageDigest;
import java.util.UUID;
import javax.sql.DataSource;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;
import pvrlabs.coilbase.jex.StartupListener;

public class JobApplication extends CoilBaseJexApplication {
    private final byte[] authorization;
    private final boolean paused;
    private final int invalidJob;
    private final int intervalMillis;
    private JobWorker worker;

    public static void main(String[] args) {
        var config = new ConfigProperties();
        new JobApplication(config).start(config.integer("app.port", "PORT", 8080, 1, 65535));
    }

    JobApplication(ConfigProperties config) {
        authorization = ("Bearer " + config.required("jobs.token", "JOBS_TOKEN")).getBytes(UTF_8);
        paused = config.bool("jobs.paused", "JOBS_PAUSED", false);
        invalidJob = config.integer("jobs.invalid", "JOBS_INVALID", 0, 0, JobRepository.SIZE);
        intervalMillis = config.integer("jobs.intervalMillis", "JOBS_INTERVAL_MILLIS", 2000, 1, 60000);
        enableMonitoring();
        if (config.bool("jobs.diagnostics", "JOBS_DIAGNOSTICS", false)) {
            enableDiagnostics().basicAuth(
                    config.required("jobs.diagnostics.username", "JOBS_DIAGNOSTICS_USERNAME"),
                    config.required("jobs.diagnostics.password", "JOBS_DIAGNOSTICS_PASSWORD"));
        }
        addStartupListener(new StartupListener() {
            @Override
            public void afterStart() {
                worker.start();
            }
        });
    }

    @Override
    protected DataSource createPrimaryDataSource() {
        var pool = new HikariDataSource();
        pool.setJdbcUrl("jdbc:h2:mem:" + UUID.randomUUID());
        pool.setMaximumPoolSize(2);
        return pool;
    }

    @Override
    protected void registerRoutes(Jex jex) {
        jex.config(config -> config.host("127.0.0.1"));
        HttpFilter bearer = (ctx, chain) -> {
            var values = ctx.headerValues("Authorization");
            if (values != null && values.size() == 1
                    && MessageDigest.isEqual(authorization, values.get(0).getBytes(UTF_8))) {
                chain.proceed();
            } else {
                ctx.header("WWW-Authenticate", "Bearer").status(401);
            }
        };
        jex.routing().filter("/worker/resume", bearer);
        jex.routing().filter("/statlite/metrics", bearer);
        jex.get("/health", ctx -> ctx.text("UP"));

        var jobs = new JobRepository(db());
        jobs.initialize(invalidJob);
        worker = new JobWorker(jobs, paused, intervalMillis);
        jex.lifecycle().onShutdown(worker::close, -1);
        jex.post("/worker/resume", ctx -> {
            worker.resume();
            ctx.status(204);
        });
        diagnosticRegistry().register("jobs", worker::snapshot);
    }
}
