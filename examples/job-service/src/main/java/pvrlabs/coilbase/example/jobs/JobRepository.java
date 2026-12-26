package pvrlabs.coilbase.example.jobs;

import pvrlabs.coilbase.RepositoryContext;

class JobRepository {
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
        db.transactional(() -> {
            for (int id = 1; id <= SIZE; id++) {
                insert(id, id == invalidJob ? -100 : id * 100);
            }
        });
    }

    private void insert(int id, int amountCents) {
        db.update("insert into jobs(id, amount) values (:id, :amount)", update -> update
                .bind("id", id)
                .bind("amount", amountCents)
                .execute());
    }

    Job nextPending() {
        return db.query("""
                select id, amount from jobs
                where status = 'pending'
                order by id limit 1
                """, query -> query
                .map((rs, ctx) -> new Job(rs.getInt("id"), rs.getInt("amount")))
                .one());
    }

    void markFailed(int id) {
        db.update("update jobs set status = 'failed' where id = :id", update -> update
                .bind("id", id)
                .execute());
    }

    void complete(int id, int taxCents) {
        db.update("update jobs set status = 'completed', tax = :tax where id = :id", update -> update
                .bind("id", id)
                .bind("tax", taxCents)
                .execute());
    }

    Counts counts() {
        return db.query("""
                select count(*) filter (where status = 'pending') as pending,
                       count(*) filter (where status = 'completed') as completed,
                       count(*) filter (where status = 'failed') as failed
                from jobs
                """, query -> query
                .map((rs, ctx) -> new Counts(
                        rs.getInt("pending"), rs.getInt("completed"), rs.getInt("failed")))
                .one());
    }

    record Job(int id, int amountCents) {}
    record Counts(int pending, int completed, int failed) {}
}
