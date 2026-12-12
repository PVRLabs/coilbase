package pvrlabs.coilbase.example.jobs;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

final class JobWorker implements AutoCloseable {
    private final JobRepository jobs;
    private final int intervalMillis;
    private final CountDownLatch ready;
    private final CountDownLatch stopping = new CountDownLatch(1);
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private volatile JobRepository.Counts counts = new JobRepository.Counts(JobRepository.SIZE, 0, 0);
    private volatile boolean stopped;

    JobWorker(JobRepository jobs, boolean paused, int intervalMillis) {
        this.jobs = jobs;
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
                counts = jobs.processNext();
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
        String state;
        if (stopped) state = "stopped";
        else if (ready.getCount() > 0) state = "paused";
        else state = current.pending() == 0 ? "done" : "running";
        return "worker=" + state + "\npending=" + current.pending() + "\ncompleted=" + current.completed()
                + "\nfailed=" + current.failed() + "\nlastFailure=" + (current.failed() == 0 ? "none" : "negative_amount");
    }

    @Override
    public void close() {
        stopping.countDown();
        ready.countDown();
        executor.close();
    }
}
