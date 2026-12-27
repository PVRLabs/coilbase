package example;

import io.avaje.jex.Jex;
import javax.sql.DataSource;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;

public final class TaskTrackerApplication extends CoilBaseJexApplication {
    private final TaskConfiguration configuration;

    TaskTrackerApplication(TaskConfiguration configuration) {
        this.configuration = configuration;
        enableStaticResources();
    }

    public static void main(String[] args) {
        var configuration = new TaskConfiguration(new ConfigProperties());
        new TaskTrackerApplication(configuration).start(configuration.port());
    }

    @Override
    protected DataSource createPrimaryDataSource() {
        return configuration.createDataSource();
    }

    @Override
    protected void registerRoutes(Jex jex) {
        jex.config(settings -> settings.host("127.0.0.1"));
        var components = configuration.create(db());
        var browser = components.browser();
        var tasks = components.tasks();

        // Keep authentication policy visible alongside registration of the generated routes.
        var signedIn = browser.filter();
        jex.routing().filter("/account", signedIn);
        jex.routing().filter("/tasks", signedIn);
        jex.routing().filter("/tasks/{id}/complete", signedIn);
        jex.routing().filter("/api/*", components.bearer().filter());

        jex.routing(new TaskController$Route(new TaskController(tasks, browser)));
        jex.routing(new TaskApiController$Route(new TaskApiController(tasks)));
    }
}
