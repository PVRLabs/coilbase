package pvrlabs.coilbase;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.h2.jdbcx.JdbcDataSource;
import org.jdbi.v3.core.Jdbi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.function.Executable;

import static org.junit.jupiter.api.Assertions.assertAll;

abstract class H2Test {
    private static final AtomicLong DATABASE_ID = new AtomicLong();
    private final List<Executable> cleanup = new ArrayList<>();

    JdbcDataSource freshDataSource() {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:" + getClass().getSimpleName() + "_" + DATABASE_ID.incrementAndGet());
        // Keep the schema across managed handles, only until this test ends.
        try {
            cleanup.add(source.getConnection()::close);
        } catch (SQLException failure) {
            throw new AssertionError(failure);
        }
        return source;
    }

    Jdbi freshJdbi() {
        return Jdbi.create(freshDataSource());
    }

    @AfterEach void closeDatabases() {
        try {
            assertAll(cleanup);
        } finally {
            cleanup.clear();
        }
    }
}
