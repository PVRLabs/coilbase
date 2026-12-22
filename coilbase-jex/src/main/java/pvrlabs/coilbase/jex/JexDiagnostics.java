package pvrlabs.coilbase.jex;

import io.avaje.jex.Jex;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import javax.sql.DataSource;
import pvrlabs.coilbase.ConfigProperties;

final class JexDiagnostics implements Diagnostics {
    private static final String PATH = "/diagnostics";
    private final Map<String, Supplier<String>> contributors = new TreeMap<>();
    private final Set<String> excluded = new HashSet<>();
    private boolean installed;

    JexDiagnostics(ConfigProperties config, Class<?> application) {
        String exclusions = config.string("coilbase.diagnostics.exclude", "COILBASE_DIAGNOSTICS_EXCLUDE", "");
        if (!exclusions.isBlank()) {
            for (String entry : exclusions.split(",", -1)) excluded.add(validName(entry.strip()));
        }
        String name = config.string("coilbase.diagnostics.app.name", "COILBASE_DIAGNOSTICS_APP_NAME",
                application.getSimpleName());
        String version = config.string("coilbase.diagnostics.app.version", "COILBASE_DIAGNOSTICS_APP_VERSION",
                Objects.toString(application.getPackage().getImplementationVersion(), "unknown"));
        add("application", () -> "name=" + name + "\nversion=" + version
                + "\ntime=" + Instant.now() + "\nzone=" + ZoneId.systemDefault());
        add("jvm", () -> "java.version=" + System.getProperty("java.version")
                + "\njava.vendor=" + System.getProperty("java.vendor")
                + "\nuptimeMillis=" + ManagementFactory.getRuntimeMXBean().getUptime()
                + "\nprocessors=" + Runtime.getRuntime().availableProcessors());
        add("memory", () -> memory(ManagementFactory.getMemoryMXBean().getHeapMemoryUsage()));
        add("threads", () -> "livePlatformThreads=" + ManagementFactory.getThreadMXBean().getThreadCount());
    }

    static String memory(MemoryUsage heap) {
        return "heapUsedBytes=" + heap.getUsed()
                + "\nheapCommittedBytes=" + heap.getCommitted()
                + "\nheapMaxBytes=" + heap.getMax();
    }

    private static String validName(String name) {
        if (!name.matches("[a-z][a-z0-9_-]*") || name.equals("all")) {
            throw new IllegalArgumentException("Invalid or reserved diagnostics name");
        }
        return name;
    }

    @Override
    public void register(String name, Supplier<String> supplier) {
        if (installed) throw new IllegalStateException("Diagnostics already installed");
        switch (validName(name)) {
            case "application", "jvm", "memory", "threads", "database-health", "database-pool" ->
                    throw new IllegalArgumentException("Reserved diagnostics name: " + name);
            default -> add(name, supplier);
        }
    }

    private void add(String name, Supplier<String> supplier) {
        if (excluded.contains(name)) return;
        if (contributors.putIfAbsent(name, Objects.requireNonNull(supplier)) != null) {
            throw new IllegalArgumentException("Duplicate diagnostics name: " + name);
        }
    }

    void install(Jex jex, DataSource source, JexMonitoring monitoring) {
        if (source != null && !excluded.contains("database-pool")) {
            add("database-pool", PoolDiagnostics.detect(source));
        }
        if (source != null && monitoring != null) {
            add("database-health", () -> "cachedStatus="
                    + Objects.toString(monitoring.cachedDatabaseStatus(), "unavailable"));
        }
        installed = true;
        var index = new StringBuilder();
        contributors.keySet().forEach(name -> index.append(PATH).append('/').append(name).append('\n'));
        String listing = index.append(PATH).append("/all\n").toString();
        jex.get(PATH, ctx -> {
            ctx.attribute(JexMonitoring.MONITORED_REQUEST, Boolean.FALSE);
            ctx.header("Cache-Control", "no-store");
            ctx.text(listing);
        });
        jex.get(PATH + "/{name}", ctx -> {
            ctx.attribute(JexMonitoring.MONITORED_REQUEST, Boolean.FALSE);
            ctx.header("Cache-Control", "no-store");
            String name = ctx.pathParam("name");
            if ("all".equals(name)) {
                var output = new StringBuilder();
                contributors.forEach((key, supplier) -> output.append("== ").append(key).append(" ==\n")
                        .append(read(supplier)).append("\n\n"));
                ctx.text(output.toString());
            } else {
                var supplier = contributors.get(name);
                if (supplier == null) ctx.status(404).text("Unknown diagnostic");
                else ctx.text(read(supplier));
            }
        });
    }

    private static String read(Supplier<String> supplier) {
        try {
            return Objects.toString(supplier.get(), "unavailable");
        } catch (RuntimeException failure) {
            return "unavailable";
        }
    }
}
