package verification;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.SQLException;
import java.util.List;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.mariadb.MariaDBContainer;

class MariaDbTransactionTest extends TransactionContract {
    @Container static final MariaDBContainer DATABASE = new MariaDBContainer("mariadb:11.8.8");

    MariaDbTransactionTest() {
        super(DATABASE, "select connection_id()", " ENGINE=InnoDB");
    }

    @Override void checkDuplicate(SQLException cause) {
        assertEquals("23000", cause.getSQLState());
        assertEquals(1062, cause.getErrorCode());
    }

    @Override void checkAfterDuplicate() {
        assertEquals(List.of(1), orders.ids());
    }
}
