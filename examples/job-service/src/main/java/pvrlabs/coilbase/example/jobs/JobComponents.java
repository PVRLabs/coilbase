package pvrlabs.coilbase.example.jobs;

/** The batch owns its worker. CoilBase owns the datasource. */
record JobComponents(JobService service, JobWorker worker) implements AutoCloseable {
    @Override
    public void close() {
        worker.close();
    }
}
