package pvrlabs.coilbase.example.jobs;

import com.zaxxer.hikari.HikariDataSource;
import java.util.UUID;
import javax.sql.DataSource;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.RepositoryContext;
import pvrlabs.coilbase.jex.BearerAuth;

/** Assemble one batch per application. Tests can replace individual factories. */
class JobConfiguration {
    private final ConfigProperties properties;
    private final boolean paused;
    private final int invalidJob;
    private final int intervalMillis;

    JobConfiguration(ConfigProperties config) {
        properties = config;
        paused = config.bool("jobs.paused", "JOBS_PAUSED", false);
        invalidJob = config.integer("jobs.invalid", "JOBS_INVALID", 0, 0, JobRepository.SIZE);
        intervalMillis = config.integer("jobs.intervalMillis", "JOBS_INTERVAL_MILLIS", 2000, 1, 60000);
    }

    int port() {
        return properties.integer("app.port", "PORT", 8080, 1, 65535);
    }

    BearerAuth bearerAuth() {
        return new BearerAuth(properties.required("jobs.token", "JOBS_TOKEN"));
    }

    boolean diagnosticsEnabled() {
        return properties.bool("jobs.diagnostics", "JOBS_DIAGNOSTICS", false);
    }

    String diagnosticsUsername() {
        return properties.required("jobs.diagnostics.username", "JOBS_DIAGNOSTICS_USERNAME");
    }

    String diagnosticsPassword() {
        return properties.required("jobs.diagnostics.password", "JOBS_DIAGNOSTICS_PASSWORD");
    }

    /** CoilBase takes ownership of the returned datasource at startup. */
    public DataSource createDataSource() {
        var pool = new HikariDataSource();
        pool.setJdbcUrl("jdbc:h2:mem:" + UUID.randomUUID());
        pool.setMaximumPoolSize(2);
        return pool;
    }

    public final JobComponents create(RepositoryContext db) {
        var repository = jobRepository(db);
        repository.initialize(invalidJob);
        var service = jobService(db, repository);
        var worker = jobWorker(service);
        return new JobComponents(service, worker);
    }

    protected JobRepository jobRepository(RepositoryContext db) {
        return new JobRepository(db);
    }

    protected JobService jobService(RepositoryContext db, JobRepository repository) {
        return new JobService(db, repository);
    }

    protected JobWorker jobWorker(JobService service) {
        return new JobWorker(service, paused, intervalMillis);
    }
}
