package pvrlabs.coilbase.example.jobs;

import io.avaje.jex.Jex;
import javax.sql.DataSource;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.jex.ApplicationLifecycleListener;
import pvrlabs.coilbase.jex.BearerAuth;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;

public class JobApplication extends CoilBaseJexApplication {
    private final BearerAuth bearer;
    private final JobConfiguration configuration;
    private final boolean diagnosticsEnabled;
    private JobComponents jobs;

    public static void main(String[] args) {
        var config = new JobConfiguration(new ConfigProperties());
        new JobApplication(config).start(config.port());
    }

    JobApplication(JobConfiguration configuration) {
        this.configuration = configuration;
        bearer = configuration.bearerAuth();

        enableMonitoring();
        diagnosticsEnabled = configuration.diagnosticsEnabled();
        if (diagnosticsEnabled) {
            enableDiagnostics().basicAuth(
                    configuration.diagnosticsUsername(), configuration.diagnosticsPassword());
        }

        addLifecycleListener(new ApplicationLifecycleListener() {
            @Override
            public void afterStart() {
                jobs.worker().start();
            }

            @Override
            public void onShutdown() {
                if (jobs != null) jobs.close();
            }
        });
    }

    @Override
    protected DataSource createPrimaryDataSource() {
        return configuration.createDataSource();
    }

    @Override
    protected void registerRoutes(Jex jex) {
        jex.config(config -> config.host("127.0.0.1"));
        jobs = configuration.create(db());
        if (diagnosticsEnabled) {
            diagnosticRegistry().register("jobs", jobs.worker()::snapshot);
        }

        jex.routing().filter("/worker/resume", bearer);
        jex.routing().filter("/statlite/metrics", bearer);
        jex.get("/health", ctx -> ctx.text("UP"));
        jex.post("/worker/resume", ctx -> {
            jobs.worker().resume();
            ctx.status(204);
        });
    }
}
