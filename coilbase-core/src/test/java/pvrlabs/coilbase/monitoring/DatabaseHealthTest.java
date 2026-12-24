package pvrlabs.coilbase.monitoring;

import java.sql.SQLTimeoutException;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.StreamHandler;
import org.jdbi.v3.core.Jdbi;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DatabaseHealthTest {
    @Test void reportsSuccessAndFailureWithoutExposingExceptions() {
        var success = DatabaseHealth.check(Jdbi.create("jdbc:h2:mem:health"), 1);
        assertTrue(success.healthy());
        assertNotNull(success.checkedAt());
        assertTrue(success.elapsedMillis() >= 0);
        var failure = DatabaseHealth.check(Jdbi.create("jdbc:invalid:health"), 1);
        assertFalse(failure.healthy());
        assertNotNull(failure.checkedAt());
        assertTrue(failure.elapsedMillis() >= 0);
    }

    @Test void logsFailureTypesWithoutDriverDetails() {
        var logger = Logger.getLogger(DatabaseHealth.class.getName());
        var records = new java.util.ArrayList<LogRecord>();
        var handler = new StreamHandler() {
            @Override public void publish(LogRecord record) {
                records.add(record);
            }
        };
        logger.addHandler(handler);
        try {
            var db = Jdbi.create(() -> { throw new SQLTimeoutException("jdbc:secret"); });
            assertFalse(DatabaseHealth.check(db, 1).healthy());
        } finally {
            logger.removeHandler(handler);
        }
        assertEquals(1, records.size());
        var warning = records.get(0);
        assertEquals(Level.WARNING, warning.getLevel());
        assertTrue(warning.getMessage().contains("SQLTimeoutException"));
        assertFalse(warning.getMessage().contains("secret"));
        assertNull(warning.getThrown());
    }

    @Test void validatesArguments() {
        assertThrows(NullPointerException.class, () -> DatabaseHealth.check(null, 1));
        assertThrows(IllegalArgumentException.class, () -> DatabaseHealth.check(Jdbi.create("jdbc:h2:mem:health"), 0));
    }
}
