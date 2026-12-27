package pvrlabs.coilbase.example.jobs;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

final class JobWorker implements AutoCloseable {
    private final JobService service;
    private final int intervalMillis;
    private final CountDownLatch ready;
    private final CountDownLatch stopping = new CountDownLatch(1);
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private volatile JobRepository.Counts counts = new JobRepository.Counts(JobRepository.SIZE, 0, 0);
    private volatile boolean stopped;

    JobWorker(JobService service, boolean paused, int intervalMillis) {
        this.service = service;
        this.intervalMillis = intervalMillis;
        ready = new CountDownLatch(paused ? 1 : 0);
    }

    void start() {
        executor.execute(this::run);
    }

    void resume() {
        ready.countDown();
    }

    void run() {
        try {
            ready.await();
            while (counts.pending() > 0 && !stopping.await(intervalMillis, TimeUnit.MILLISECONDS)) {
                // Publish the new counts only after the transaction commits.
                counts = service.processNext();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException failure) {
            System.getLogger(JobWorker.class.getName()).log(System.Logger.Level.ERROR, "Worker stopped", failure);
        } finally {
            stopped = counts.pending() > 0;
        }
    }

    String snapshot() {
        var current = counts;
        return """
                worker=%s
                pending=%s
                completed=%s
                failed=%s
                lastFailure=%s""".formatted(
                state(current), current.pending(), current.completed(), current.failed(),
                current.failed() == 0 ? "none" : "negative_amount");
    }

    private String state(JobRepository.Counts current) {
        if (stopped) return "stopped";
        if (ready.getCount() > 0) return "paused";
        return current.pending() == 0 ? "done" : "running";
    }

    @Override
    public void close() {
        stopping.countDown();
        ready.countDown();
        executor.close();
    }
}
