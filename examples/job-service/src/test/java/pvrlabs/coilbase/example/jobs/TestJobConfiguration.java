package pvrlabs.coilbase.example.jobs;

import java.util.function.Consumer;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.RepositoryContext;

/** Run a test action after the real write, while the service transaction is still open. */
class TestJobConfiguration extends JobConfiguration {
    private final Consumer<RepositoryContext> afterUpdate;

    TestJobConfiguration(ConfigProperties config, Consumer<RepositoryContext> afterUpdate) {
        super(config);
        this.afterUpdate = afterUpdate;
    }

    @Override
    protected JobRepository jobRepository(RepositoryContext db) {
        return new JobRepository(db) {
            @Override
            void complete(int id, int taxCents) {
                super.complete(id, taxCents);
                afterUpdate.accept(db);
            }

            @Override
            void markFailed(int id) {
                super.markFailed(id);
                afterUpdate.accept(db);
            }
        };
    }
}
