package pvrlabs.coilbase.example.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zaxxer.hikari.HikariDataSource;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.RepositoryContext;

class JobServiceTest {
    private final HikariDataSource pool = new HikariDataSource();
    private final ConfigProperties config = new ConfigProperties(Map.of(
            "jobs.paused", "false", "jobs.invalid", "2", "jobs.intervalMillis", "1"));
    private RepositoryContext db;

    @BeforeEach
    void initialize() {
        pool.setJdbcUrl("jdbc:h2:mem:" + UUID.randomUUID());
        db = RepositoryContext.create(pool);
    }

    @AfterEach
    void close() {
        pool.close();
    }

    @Test
    void persistsTaxOnlyForValidInvoices() {
        try (var jobs = new JobConfiguration(config).create(db)) {
            var service = jobs.service();
            assertEquals(new JobRepository.Counts(5, 1, 0), service.processNext());
            assertEquals(new JobRepository.Counts(4, 1, 1), service.processNext());
            assertEquals(new JobRepository.Counts(3, 2, 1), service.processNext());
        }

        assertEquals(new Outcome("completed", 10), outcome(1));
        assertEquals(new Outcome("failed", null), outcome(2));
        assertEquals(new Outcome("completed", 30), outcome(3));
        assertEquals(new Outcome("pending", null), outcome(4));
    }

    @Test
    void rollsBackTaxAndStatusWhenWorkFailsAfterUpdate() {
        var failure = new IllegalStateException("after update");
        var configuration = new TestJobConfiguration(config, context -> { throw failure; });

        try (var jobs = configuration.create(db)) {
            assertSame(failure, assertThrows(IllegalStateException.class, jobs.service()::processNext));
        }
        assertEquals(new Outcome("pending", null), outcome(1));
    }

    @Test
    void fatalWorkerFailureEscapesAndLeavesLastCommittedCounts() {
        var updates = new AtomicInteger();
        var failure = new AssertionError("after second update");
        var configuration = new TestJobConfiguration(config, context -> {
            if (updates.incrementAndGet() == 2) throw failure;
        });

        try (var jobs = configuration.create(db)) {
            var worker = jobs.worker();
            assertSame(failure, assertThrows(AssertionError.class, worker::run));
            assertTrue(worker.snapshot().startsWith("worker=stopped\npending=5\ncompleted=1\nfailed=0\n"));
        }
    }

    private Outcome outcome(int id) {
        return db.query("select status, tax from jobs where id = :id", query -> query
                .bind("id", id)
                .map((rs, ctx) -> new Outcome(rs.getString("status"), rs.getObject("tax", Integer.class)))
                .one());
    }

    private record Outcome(String status, Integer tax) {}
}
