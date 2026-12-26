package verification;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.SQLException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.postgresql.PostgreSQLContainer;

class PostgresTransactionTest extends TransactionContract {
    @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:17.11-alpine3.24");

    PostgresTransactionTest() {
        super(DATABASE, "select pg_backend_pid()", "");
    }

    @Override void checkDuplicate(SQLException cause) {
        assertEquals("23505", cause.getSQLState());
    }

    @Override void checkAfterDuplicate() {
        assertEquals("25P02", sqlFailure(() -> orders.ids()).getSQLState());
    }
}
