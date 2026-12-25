package pvrlabs.coilbase.jex;

import io.avaje.jex.Jex;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Supplier;
import javax.sql.DataSource;
import pvrlabs.coilbase.diagnostics.Diagnostics;
import pvrlabs.coilbase.diagnostics.DiagnosticRegistry;

final class JexDiagnostics {
    private static final String PATH = "/diagnostics";
    private final Map<String, Supplier<String>> builtIns = new TreeMap<>();
    private final DiagnosticRegistry registry;
    private final Settings settings;

    JexDiagnostics(Runnable requireNotStarted, Class<?> application, DiagnosticRegistry registry) {
        this.registry = registry;
        settings = new Settings(requireNotStarted);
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
        jex.get(PATH, ctx -> {
            ctx.attribute(JexMonitoring.MONITORED_REQUEST, Boolean.FALSE);
            ctx.header("Cache-Control", "no-store");
            var index = new StringBuilder();
            snapshot().keySet().forEach(name -> index.append(PATH).append('/').append(name).append('\n'));
            ctx.text(index.append(PATH).append("/all\n").toString());
        });
        jex.get(PATH + "/{name}", ctx -> {
            ctx.attribute(JexMonitoring.MONITORED_REQUEST, Boolean.FALSE);
            ctx.header("Cache-Control", "no-store");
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
        private final Runnable requireNotStarted;
        private boolean memoryEnabled = true;
        private boolean databaseHealthEnabled = true;
        private boolean databasePoolEnabled = true;

        private Settings(Runnable requireNotStarted) {
            this.requireNotStarted = requireNotStarted;
        }

        @Override
        public Diagnostics memoryEnabled(boolean enabled) {
            requireNotStarted.run();
            memoryEnabled = enabled;
            return this;
        }

        @Override
        public Diagnostics databaseHealthEnabled(boolean enabled) {
            requireNotStarted.run();
            databaseHealthEnabled = enabled;
            return this;
        }

        @Override
        public Diagnostics databasePoolEnabled(boolean enabled) {
            requireNotStarted.run();
            databasePoolEnabled = enabled;
            return this;
        }
    }
}
