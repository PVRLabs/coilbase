package pvrlabs.coilbase.example.jobs;

import com.zaxxer.hikari.HikariDataSource;
import io.avaje.jex.Jex;
import java.util.UUID;
import javax.sql.DataSource;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;
import pvrlabs.coilbase.jex.Diagnostics;

public class JobApplication extends CoilBaseJexApplication {
    private final Diagnostics diagnostics;
    private final String authorization;
    private final boolean paused;
    private final int invalidJob;
    private final int intervalMillis;
    private JobWorker worker;

    public static void main(String[] args) {
        var config = new ConfigProperties();
        new JobApplication(config).launch(config.integer("app.port", "PORT", 8080, 1, 65535));
    }

    JobApplication(ConfigProperties config) {
        authorization = "Bearer " + config.required("jobs.token", "JOBS_TOKEN");
        paused = config.bool("jobs.paused", "JOBS_PAUSED", false);
        invalidJob = config.integer("jobs.invalid", "JOBS_INVALID", 0, 0, JobRepository.SIZE);
        intervalMillis = config.integer("jobs.intervalMillis", "JOBS_INTERVAL_MILLIS", 2000, 1, 60000);
        enableMonitoring();
        diagnostics = enableDiagnostics(config);
    }

    Jex.Server launch(int port) {
        var server = start(port);
        try {
            worker.start();
            return server;
        } catch (RuntimeException | Error failure) {
            try {
                server.shutdown();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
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
        jex.filter((ctx, chain) -> {
            if (authorization.equals(ctx.header("Authorization"))) chain.proceed();
            else ctx.status(403).text("denied");
        });

        var jobs = new JobRepository(db());
        jobs.initialize(invalidJob);
        worker = new JobWorker(jobs, paused, intervalMillis);
        jex.lifecycle().onShutdown(worker::close, -1);
        jex.post("/worker/resume", ctx -> {
            worker.resume();
            ctx.status(204);
        });
        diagnostics.register("jobs", worker::snapshot);
    }
}
