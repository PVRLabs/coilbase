package pvrlabs.coilbase.monitoring;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StatLiteMetricsTest {
    private final AtomicLong cpuTime = new AtomicLong(100);
    private final AtomicLong nanoTime = new AtomicLong(-100);
    private final StatLiteMetrics metrics = new StatLiteMetrics(cpuTime::get, nanoTime::get);

    @Test void reportsCpuCoresBetweenSnapshots() {
        assertNull(cpuUsage());
        cpuTime.addAndGet(150);
        nanoTime.addAndGet(100);
        assertEquals(1.5, cpuUsage());
        nanoTime.addAndGet(100);
        assertEquals(0.0, cpuUsage());
    }

    @Test void skipsUnavailableSamplesAndReestablishesBaseline() {
        assertNull(cpuUsage());
        cpuTime.set(-1);
        nanoTime.addAndGet(100);
        assertNull(cpuUsage());
        nanoTime.addAndGet(100);
        assertNull(cpuUsage());
        cpuTime.set(300);
        nanoTime.addAndGet(100);
        assertNull(cpuUsage());
        cpuTime.addAndGet(50);
        nanoTime.addAndGet(100);
        assertEquals(0.5, cpuUsage());
    }

    @Test void skipsInvalidIntervals() {
        assertNull(cpuUsage());
        cpuTime.addAndGet(50);
        assertNull(cpuUsage());
        cpuTime.set(10);
        nanoTime.addAndGet(100);
        assertNull(cpuUsage());
        cpuTime.addAndGet(25);
        nanoTime.addAndGet(100);
        assertEquals(0.25, cpuUsage());
    }

    private Object cpuUsage() {
        return ((Map<?, ?>) metrics.snapshot("UP", null).get("metrics")).get("process_cpu_usage");
    }
}
