package pvrlabs.coilbase.jex;

import io.avaje.jex.Jex;
import io.avaje.jex.http.ExchangeHandler;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.sql.DataSource;
import pvrlabs.coilbase.diagnostics.Diagnostics;
import pvrlabs.coilbase.diagnostics.DiagnosticRegistry;

final class JexDiagnostics {
    private static final String PATH = "/diagnostics";
    private final Map<String, Supplier<String>> builtIns = new TreeMap<>();
    private final DiagnosticRegistry registry;
    private final Settings settings;

    JexDiagnostics(Consumer<Runnable> configureBeforeStart, Class<?> application, DiagnosticRegistry registry) {
        this.registry = registry;
        settings = new Settings(configureBeforeStart);
        String name = application.getSimpleName();
        String version = Objects.toString(application.getPackage().getImplementationVersion(), "unknown");
        add("application", () -> "name=" + name + "\nversion=" + version
                + "\ntime=" + Instant.now() + "\nzone=" + ZoneId.systemDefault());
        add("jvm", () -> "java.version=" + System.getProperty("java.version")
                + "\njava.vendor=" + System.getProperty("java.vendor")
                + "\nuptimeMillis=" + ManagementFactory.getRuntimeMXBean().getUptime()
                + "\nprocessors=" + Runtime.getRuntime().availableProcessors());
        add("threads", () -> "livePlatformThreads=" + ManagementFactory.getThreadMXBean().getThreadCount());
    }

    Diagnostics settings() {
        return settings;
    }

    static String memory(MemoryUsage heap) {
        return "heapUsedBytes=" + heap.getUsed()
                + "\nheapCommittedBytes=" + heap.getCommitted()
                + "\nheapMaxBytes=" + heap.getMax();
    }

    private void add(String name, Supplier<String> supplier) {
        if (builtIns.putIfAbsent(name, Objects.requireNonNull(supplier)) != null) {
            throw new IllegalArgumentException("Duplicate diagnostics name: " + name);
        }
    }

    void validate() {
        if (!settings.authSelected) {
            throw new IllegalStateException("Diagnostics enabled. Call basicAuth(username, password) or basicAuthDisabled() before startup.");
        }
    }

    void install(Jex jex, DataSource source, JexMonitoring monitoring) {
        if (settings.memoryEnabled) {
            add("memory", () -> memory(ManagementFactory.getMemoryMXBean().getHeapMemoryUsage()));
        }
        if (source != null && settings.databasePoolEnabled) {
            add("database-pool", PoolDiagnostics.detect(source));
        }
        if (source != null && monitoring != null && settings.databaseHealthEnabled) {
            add("database-health", () -> "cachedStatus="
                    + Objects.toString(monitoring.cachedDatabaseStatus(), "unavailable"));
        }
        register(jex, PATH, ctx -> {
            var index = new StringBuilder();
            snapshot().keySet().forEach(name -> index.append(PATH).append('/').append(name).append('\n'));
            ctx.text(index.append(PATH).append("/all\n").toString());
        });
        register(jex, PATH + "/{name}", ctx -> {
            String name = ctx.pathParam("name");
            if ("all".equals(name)) {
                var output = new StringBuilder();
                snapshot().forEach((key, supplier) -> output.append("== ").append(key).append(" ==\n")
                        .append(read(supplier)).append("\n\n"));
                ctx.text(output.toString());
            } else {
                var supplier = builtIns.get(name);
                if (supplier == null) supplier = registry.snapshot().get(name);
                if (supplier == null) ctx.status(404).text("Unknown diagnostic");
                else ctx.text(read(supplier));
            }
        });
    }

    private void register(Jex jex, String path, ExchangeHandler handler) {
        var auth = settings.auth;
        jex.get(path, ctx -> {
            ctx.attribute(JexMonitoring.MONITORED_REQUEST, Boolean.FALSE);
            ctx.header("Cache-Control", "no-store");
            if (auth == null || auth.authorize(ctx)) {
                handler.handle(ctx);
            }
        });
    }

    private Map<String, Supplier<String>> snapshot() {
        var current = new TreeMap<>(builtIns);
        current.putAll(registry.snapshot());
        return current;
    }

    private static String read(Supplier<String> supplier) {
        try {
            return Objects.toString(supplier.get(), "unavailable");
        } catch (RuntimeException failure) {
            return "unavailable";
        }
    }

    private static final class Settings implements Diagnostics {
        private final Consumer<Runnable> configureBeforeStart;
        private BasicAuth auth;
        private boolean authSelected;
        private boolean memoryEnabled = true;
        private boolean databaseHealthEnabled = true;
        private boolean databasePoolEnabled = true;

        private Settings(Consumer<Runnable> configureBeforeStart) {
            this.configureBeforeStart = configureBeforeStart;
        }

        @Override
        public Diagnostics basicAuth(String username, String password) {
            configureBeforeStart.accept(() -> {
                requireAuthChoice();
                auth = new BasicAuth("diagnostics", username, password);
                authSelected = true;
            });
            return this;
        }

        @Override
        public Diagnostics basicAuthDisabled() {
            configureBeforeStart.accept(() -> {
                requireAuthChoice();
                authSelected = true;
            });
            return this;
        }

        private void requireAuthChoice() {
            if (authSelected) throw new IllegalStateException("Diagnostics authentication already configured");
        }

        @Override
        public Diagnostics memoryEnabled(boolean enabled) {
            configureBeforeStart.accept(() -> memoryEnabled = enabled);
            return this;
        }

        @Override
        public Diagnostics databaseHealthEnabled(boolean enabled) {
            configureBeforeStart.accept(() -> databaseHealthEnabled = enabled);
            return this;
        }

        @Override
        public Diagnostics databasePoolEnabled(boolean enabled) {
            configureBeforeStart.accept(() -> databasePoolEnabled = enabled);
            return this;
        }
    }
}
