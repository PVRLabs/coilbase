package verification;

import static org.junit.jupiter.api.Assertions.*;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.*;
import org.jdbi.v3.core.statement.UnableToExecuteStatementException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.junit.jupiter.Testcontainers;
import pvrlabs.coilbase.Repository;
import pvrlabs.coilbase.RepositoryContext;
import pvrlabs.coilbase.RollbackOnlyException;

@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
abstract class TransactionContract {
    private final JdbcDatabaseContainer<?> database;
    private final String sessionQuery;
    private final String tableOptions;
    private HikariDataSource pool;
    private RepositoryContext db;
    Rows orders;
    private Rows events;

    TransactionContract(JdbcDatabaseContainer<?> database, String sessionQuery, String tableOptions) {
        this.database = database;
        this.sessionQuery = sessionQuery;
        this.tableOptions = tableOptions;
    }

    static final class Rows extends Repository {
        private final String table;

        Rows(RepositoryContext db, String table) {
            super(db);
            this.table = table;
        }

        void add(int id) {
            db.update("insert into " + table + " values (:id)", u -> u.bind("id", id).execute());
        }

        List<Integer> ids() {
            return db.query("select id from " + table + " order by id", q -> q.mapTo(Integer.class).list());
        }
    }

    private HikariDataSource newPool(int size) {
        var config = new HikariConfig();
        config.setJdbcUrl(database.getJdbcUrl());
        config.setUsername(database.getUsername());
        config.setPassword(database.getPassword());
        config.setMaximumPoolSize(size);
        // MariaDB uses milliseconds and PostgreSQL uses seconds.
        config.addDataSourceProperty("socketTimeout", database.getJdbcUrl().startsWith("jdbc:mariadb:") ? "15000" : "15");
        config.setConnectionTimeout(5000);
        config.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
        return new HikariDataSource(config);
    }

    @BeforeAll void createTables() throws SQLException {
        try (var source = newPool(1); var connection = source.getConnection(); var sql = connection.createStatement()) {
            var meta = connection.getMetaData();
            System.out.printf("%s server=%s driver=%s%n", database.getDockerImageName(),
                    meta.getDatabaseProductVersion(), meta.getDriverVersion());
            for (String table : List.of("orders", "events")) {
                sql.execute("create table " + table + " (id integer primary key)" + tableOptions);
            }
        }
    }

    @BeforeEach void setup() {
        pool = newPool(1);
        db = RepositoryContext.create(pool);
        orders = new Rows(db, "orders");
        events = new Rows(db, "events");
        db.executeScript("delete from events; delete from orders;");
    }

    @AfterEach void closePool() {
        if (pool != null) pool.close();
    }

    private long session() {
        return db.query(sessionQuery, q -> q.mapTo(Long.class).one());
    }

    private void writePair() {
        long outer = session();
        orders.add(1);
        db.transactional(() -> {
            assertEquals(outer, session());
            events.add(2);
        });
    }

    private void assertPair(boolean committed) {
        assertEquals(committed ? List.of(1) : List.of(), orders.ids());
        assertEquals(committed ? List.of(2) : List.of(), events.ids());
    }

    private static final class Abort extends RuntimeException {}

    @Test void nestedCommit() {
        db.transactional(this::writePair);
        assertPair(true);
    }

    @Test void outerFailureUndoesNestedSuccess() {
        var failure = new Abort();
        assertSame(failure, assertThrows(Abort.class, () -> db.transactional(() -> {
            writePair();
            throw failure;
        })));
        assertPair(false);
    }

    @Test void checkedFailure() {
        var failure = new IOException();
        assertSame(failure, assertThrows(IOException.class, () -> db.useTransaction(h -> {
            writePair();
            throw failure;
        })));
        assertPair(false);
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void caughtInnerFailure(boolean mark) {
        Runnable action = () -> db.transactional(() -> {
            orders.add(1);
            assertThrows(Abort.class, () -> db.transactional(() -> {
                events.add(2);
                if (mark) db.markRollbackOnly();
                throw new Abort();
            }));
        });
        if (mark) assertThrows(RollbackOnlyException.class, action::run);
        else action.run();
        assertPair(!mark);
    }

    abstract void checkDuplicate(SQLException cause);
    abstract void checkAfterDuplicate();

    static SQLException sqlFailure(Executable statement) {
        var failure = assertThrows(UnableToExecuteStatementException.class, statement);
        return assertInstanceOf(SQLException.class, failure.getCause());
    }

    private void verifyRecovery(long original) {
        assertEquals(original, session());
        assertPair(false);
        db.transactional(() -> {
            assertEquals(original, session());
            writePair();
        });
        assertPair(true);
    }

    @Test void caughtDuplicate() {
        long original = session();
        assertThrows(Abort.class, () -> db.transactional(() -> {
            writePair();
            checkDuplicate(sqlFailure(() -> orders.add(1)));
            checkAfterDuplicate();
            throw new Abort();
        }));
        verifyRecovery(original);
    }

    enum Outcome { COMMIT, ROLLBACK_ONLY, DUPLICATE }

    @ParameterizedTest @EnumSource(Outcome.class)
    void restoresSession(Outcome outcome) throws SQLException {
        long original = db.withHandle(handle -> {
            var connection = handle.getConnection();
            long id = session();
            assertTrue(connection.getAutoCommit());
            assertEquals(Connection.TRANSACTION_READ_COMMITTED, connection.getTransactionIsolation());
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            Executable transaction = () -> db.useTransaction(h -> {
                assertEquals(id, session());
                assertFalse(h.getConnection().getAutoCommit());
                assertEquals(Connection.TRANSACTION_REPEATABLE_READ, h.getConnection().getTransactionIsolation());
                writePair();
                if (outcome == Outcome.ROLLBACK_ONLY) db.markRollbackOnly();
                if (outcome == Outcome.DUPLICATE) orders.add(1);
            });
            switch (outcome) {
                case COMMIT -> assertDoesNotThrow(transaction);
                case ROLLBACK_ONLY -> assertThrows(RollbackOnlyException.class, transaction);
                case DUPLICATE -> checkDuplicate(sqlFailure(transaction));
            }
            System.out.printf("%s isolation before release=%d%n", outcome, connection.getTransactionIsolation());
            return id;
        });

        assertEquals(0, pool.getHikariPoolMXBean().getActiveConnections());
        db.useHandle(h -> {
            assertEquals(original, session());
            assertTrue(h.getConnection().getAutoCommit());
            assertEquals(Connection.TRANSACTION_READ_COMMITTED, h.getConnection().getTransactionIsolation());
        });
        if (outcome == Outcome.COMMIT) {
            assertPair(true);
            db.transactional(() -> orders.add(3));
            assertEquals(List.of(1, 3), orders.ids());
        } else {
            verifyRecovery(original);
        }
    }

    enum ConcurrentOutcome { COMMIT, OUTER_ROLLBACK, WORKER_FAILURE, CAUGHT_WORKER_FAILURE }

    @ParameterizedTest @EnumSource(ConcurrentOutcome.class)
    void independentTransactions(ConcurrentOutcome outcome) throws Exception {
        try (var source = newPool(2)) {
            var context = RepositoryContext.create(source);
            var rows = new Rows(context, "orders");
            var worker = Executors.newSingleThreadExecutor();
            var workerFailure = new IllegalStateException("worker failed after insert");
            try {
                Executable outer = () -> context.useTransaction(a -> {
                    long first = context.query(sessionQuery, q -> q.mapTo(Long.class).one());
                    rows.add(1);
                    var second = worker.submit(() -> context.transactional(() -> {
                        long other = context.query(sessionQuery, q -> q.mapTo(Long.class).one());
                        assertNotEquals(first, other);
                        assertEquals(List.of(), rows.ids());
                        rows.add(2);
                        if (outcome == ConcurrentOutcome.WORKER_FAILURE
                                || outcome == ConcurrentOutcome.CAUGHT_WORKER_FAILURE) throw workerFailure;
                    }));
                    try {
                        if (outcome == ConcurrentOutcome.CAUGHT_WORKER_FAILURE) {
                            var failure = assertThrows(ExecutionException.class,
                                    () -> second.get(10, TimeUnit.SECONDS));
                            assertSame(workerFailure, failure.getCause());
                            assertTrue(a.isInTransaction());
                            assertEquals(List.of(1), rows.ids());
                            rows.add(3);
                            return;
                        }
                        second.get(10, TimeUnit.SECONDS);
                    } finally {
                        second.cancel(true);
                    }
                    assertEquals(List.of(1, 2), rows.ids());
                    if (outcome == ConcurrentOutcome.OUTER_ROLLBACK) throw new Abort();
                });
                switch (outcome) {
                    case COMMIT, CAUGHT_WORKER_FAILURE -> assertDoesNotThrow(outer);
                    case OUTER_ROLLBACK -> assertThrows(Abort.class, outer);
                    case WORKER_FAILURE -> assertSame(workerFailure,
                            assertThrows(ExecutionException.class, outer).getCause());
                }
            } finally {
                worker.shutdownNow();
                assertTrue(worker.awaitTermination(20, TimeUnit.SECONDS), "worker did not terminate");
            }
            assertEquals(0, source.getHikariPoolMXBean().getActiveConnections());
            List<Integer> expected = switch (outcome) {
                case COMMIT -> List.of(1, 2);
                case OUTER_ROLLBACK -> List.of(2);
                case WORKER_FAILURE -> List.of();
                case CAUGHT_WORKER_FAILURE -> List.of(1, 3);
            };
            assertEquals(expected, rows.ids());
        }
    }
}
