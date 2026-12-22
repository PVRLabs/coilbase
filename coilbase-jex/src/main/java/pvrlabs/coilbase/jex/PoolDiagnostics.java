package pvrlabs.coilbase.jex;

import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import javax.sql.DataSource;

final class PoolDiagnostics {
    private static final System.Logger LOG = System.getLogger(PoolDiagnostics.class.getName());
    private static final String UNAVAILABLE = "status=unavailable";

    static Supplier<String> detect(DataSource source) {
        boolean identified = false;
        try {
            Class<?> type = Class.forName("com.zaxxer.hikari.HikariDataSource", false,
                    PoolDiagnostics.class.getClassLoader());
            Object pool = source;
            if (!type.isInstance(pool) && source.isWrapperFor(type)) pool = source.unwrap(type);
            if (type.isInstance(pool)) {
                // Only the adapter references HikariCP types. Resolving it can throw LinkageError,
                // so record the provider first to preserve its name in the unavailable response.
                identified = true;
                return guarded(HikariPoolDiagnostics.create(pool));
            }
        } catch (ClassNotFoundException | SQLException | ClassCastException unsupported) {
            // Optional dependency absent or wrapper cannot provide a compatible instance.
        } catch (LinkageError failure) {
            warn();
            String result = identified ? HikariPoolDiagnostics.PROVIDER + UNAVAILABLE : UNAVAILABLE;
            return () -> result;
        } catch (RuntimeException failure) {
            return () -> UNAVAILABLE;
        }
        return () -> "status=unsupported";
    }

    private static Supplier<String> guarded(Supplier<String> sample) {
        var disabled = new AtomicBoolean();
        return () -> {
            if (!disabled.get()) {
                try {
                    return sample.get();
                } catch (LinkageError failure) {
                    if (disabled.compareAndSet(false, true)) warn();
                } catch (RuntimeException failure) {
                    // A transient read failure can recover on the next request.
                }
            }
            return HikariPoolDiagnostics.PROVIDER + UNAVAILABLE;
        };
    }

    private static void warn() {
        LOG.log(System.Logger.Level.WARNING,
                "Database pool diagnostics disabled due to incompatible dependencies");
    }
}
