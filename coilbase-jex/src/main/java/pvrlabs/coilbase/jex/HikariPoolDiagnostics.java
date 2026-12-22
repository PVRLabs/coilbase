package pvrlabs.coilbase.jex;

import com.zaxxer.hikari.HikariDataSource;
import java.util.function.Supplier;

final class HikariPoolDiagnostics {
    static final String PROVIDER = "provider=HikariCP\n";

    static Supplier<String> create(Object source) {
        var pool = (HikariDataSource) source;
        return () -> {
            if (pool.isClosed()) return PROVIDER + "status=closed";
            var stats = pool.getHikariPoolMXBean();
            if (stats == null) return PROVIDER + "status=uninitialized";
            return PROVIDER + "status=running"
                    + "\nactive=" + stats.getActiveConnections()
                    + "\nidle=" + stats.getIdleConnections()
                    + "\ntotal=" + stats.getTotalConnections()
                    + "\nmax=" + pool.getMaximumPoolSize()
                    + "\nwaiting=" + stats.getThreadsAwaitingConnection();
        };
    }
}
