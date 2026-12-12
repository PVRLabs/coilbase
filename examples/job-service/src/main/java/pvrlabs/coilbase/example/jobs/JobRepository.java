package pvrlabs.coilbase.example.jobs;

import pvrlabs.coilbase.RepositoryContext;

final class JobRepository {
    static final int SIZE = 6;
    private final RepositoryContext db;

    JobRepository(RepositoryContext db) {
        this.db = db;
    }

    void initialize(int invalidJob) {
        db.executeScript("""
                create table jobs (
                    id int primary key,
                    amount int not null,
                    status varchar(16) default 'pending' not null,
                    tax int
                )
                """);
        db.useTransaction(h -> {
            for (int id = 1; id <= SIZE; id++) {
                int cents = id == invalidJob ? -100 : id * 100;
                h.execute("insert into jobs(id, amount) values (?, ?)", id, cents);
            }
        });
    }

    // Only one worker consumes this batch. Publish the new counts after commit.
    Counts processNext() {
        return db.inTransaction(h -> {
            var job = h.createQuery("""
                    select id, amount from jobs where status = 'pending' order by id limit 1
                    """).map((rs, ctx) -> new Job(rs.getInt("id"), rs.getInt("amount"))).one();
            if (job.amount() < 0) {
                h.execute("update jobs set status = 'failed' where id = ?", job.id());
            } else {
                h.execute("update jobs set status = 'completed', tax = ? where id = ?", job.amount() / 10, job.id());
            }
            return h.createQuery("""
                    select count(*) filter (where status = 'pending'),
                           count(*) filter (where status = 'completed'),
                           count(*) filter (where status = 'failed') from jobs
                    """).map((rs, ctx) -> new Counts(rs.getInt(1), rs.getInt(2), rs.getInt(3))).one();
        });
    }

    private record Job(int id, int amount) {}
    record Counts(int pending, int completed, int failed) {}
}
