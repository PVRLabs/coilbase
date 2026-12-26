package pvrlabs.coilbase.example.jobs;

import pvrlabs.coilbase.RepositoryContext;

/** Processes one invoice at a time for the batch's single worker. */
final class JobService {
    private final RepositoryContext db;
    private final JobRepository jobs;

    JobService(RepositoryContext db, JobRepository jobs) {
        this.db = db;
        this.jobs = jobs;
    }

    JobRepository.Counts processNext() {
        return db.transactional(() -> {
            var job = jobs.nextPending();
            if (job.amountCents() < 0) {
                jobs.markFailed(job.id());
            } else {
                int taxCents = job.amountCents() / 10;
                jobs.complete(job.id(), taxCents);
            }
            return jobs.counts();
        });
    }
}
