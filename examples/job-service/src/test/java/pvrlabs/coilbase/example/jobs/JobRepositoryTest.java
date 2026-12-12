package pvrlabs.coilbase.example.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zaxxer.hikari.HikariDataSource;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.core.statement.SqlLogger;
import org.jdbi.v3.core.statement.StatementContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pvrlabs.coilbase.RepositoryContext;

class JobRepositoryTest {
    private final HikariDataSource pool = new HikariDataSource();
    private Jdbi jdbi;
    private JobRepository jobs;

    @BeforeEach
    void initialize() {
        pool.setJdbcUrl("jdbc:h2:mem:" + UUID.randomUUID());
        jdbi = Jdbi.create(pool);
        jobs = new JobRepository(RepositoryContext.create(jdbi));
        jobs.initialize(2);
    }

    @AfterEach
    void close() {
        pool.close();
    }

    @Test
    void persistsTaxOnlyForValidInvoices() {
        jobs.processNext();
        jobs.processNext();
        jobs.processNext();

        assertEquals(new Outcome("completed", 10), outcome(1));
        assertEquals(new Outcome("failed", null), outcome(2));
        assertEquals(new Outcome("completed", 30), outcome(3));
        assertEquals(new Outcome("pending", null), outcome(4));
    }

    @Test
    void rollsBackTaxAndStatusWhenWorkFailsAfterUpdate() {
        var failure = new IllegalStateException("after update");
        afterUpdate(jdbi, () -> { throw failure; });

        assertSame(failure, assertThrows(IllegalStateException.class, jobs::processNext));
        assertEquals(new Outcome("pending", null), outcome(1));
    }

    @Test
    void fatalWorkerFailureEscapesAndLeavesLastCommittedCounts() {
        var updates = new AtomicInteger();
        var failure = new AssertionError("after second update");
        afterUpdate(jdbi, () -> {
            if (updates.incrementAndGet() == 2) throw failure;
        });

        try (var worker = new JobWorker(jobs, false, 1)) {
            assertSame(failure, assertThrows(AssertionError.class, worker::run));
            assertTrue(worker.snapshot().startsWith("worker=stopped\npending=5\ncompleted=1\nfailed=0\n"));
        }
    }

    private Outcome outcome(int id) {
        return jdbi.withHandle(h -> h.createQuery("select status, tax from jobs where id = :id")
                .bind("id", id)
                .map((rs, ctx) -> new Outcome(rs.getString("status"), rs.getObject("tax", Integer.class))).one());
    }

    private record Outcome(String status, Integer tax) {}

    static void afterUpdate(Jdbi jdbi, Runnable action) {
        jdbi.setSqlLogger(new SqlLogger() {
            @Override
            public void logAfterExecution(StatementContext context) {
                if (context.getRawSql().startsWith("update jobs ")) action.run();
            }
        });
    }
}
