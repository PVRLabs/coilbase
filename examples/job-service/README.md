# Job Service

**Availability:** Since 0.2.0.

Use this example to answer “Is the worker making progress?” from outside a
running Jex application. One worker processes six invoices in ID order,
calculating a 10% tax in cents. Each run starts with a fresh in-memory H2
database. No external service is required.

## Run a batch

**Availability:** Unreleased (0.4.1-SNAPSHOT).

In Bash, from the repository root with JDK 21+ and Maven, build the local libraries
and the standalone example. Choose a dedicated password when prompted. Keep the JAR beside its generated `lib/` directory.

```sh
mvn install
mvn -f examples/job-service/pom.xml verify
export JOBS_TOKEN=$(openssl rand -hex 24)
export JOBS_DIAGNOSTICS=true
export JOBS_DIAGNOSTICS_USERNAME=operator
IFS= read -rs -p 'Diagnostics password: ' JOBS_DIAGNOSTICS_PASSWORD
printf '\n'
export JOBS_DIAGNOSTICS_PASSWORD
JOBS_PAUSED=true JOBS_INVALID=3 java -jar examples/job-service/target/job-service.jar &
job_pid=$!
```

Wait for Jex to start. Use the same shell so the token stays available.
The service binds to 127.0.0.1. The worker control and metrics routes
require the Bearer token. Diagnostics use a separate Basic credential pair.
Check public health with `curl -fsS http://127.0.0.1:8080/health`. Open
`http://127.0.0.1:8080/diagnostics` in a browser to get a Basic credential prompt.
Use HTTPS on untrusted hops. See the [application security guide](../../docs/application-security.md)
for multiple API keys and annotation-based controller recipes.

## Troubleshoot a batch

First discover available contributors. The index runs no suppliers.
Read the job counts twice while the worker is paused. Each call to
`jobs_diagnostics` prompts for the password you chose at startup.

```sh
jobs_api() {
  local url="http://127.0.0.1:8080/$1"
  shift
  printf 'Authorization: Bearer %s\n' "$JOBS_TOKEN" |
    curl -fsS -H @- "$url" "$@" || return 1
  printf '\n'
}
jobs_diagnostics() {
  curl -fsS --user "$JOBS_DIAGNOSTICS_USERNAME" "http://127.0.0.1:8080/$1" || return 1
  printf '\n'
}
jobs_diagnostics diagnostics
jobs_diagnostics diagnostics/jobs
sleep 5
jobs_diagnostics diagnostics/jobs
```

Both reads should show the same snapshot.

```text
worker=paused
pending=6
completed=0
failed=0
lastFailure=none
```

All six invoices are waiting. Resume once, then compare snapshots taken
more than one processing interval apart.

```sh
jobs_api worker/resume -X POST
jobs_diagnostics diagnostics/jobs
sleep 5
jobs_diagnostics diagnostics/jobs
sleep 8
jobs_diagnostics diagnostics/jobs
```

At the default interval, expect roughly two completions after five seconds.
The worker continues processing while you enter the password.
A falling pending count confirms progress. Invoice three has a negative amount.
The worker records a failure and continues. Once the batch ends, expect

```text
worker=done
pending=0
completed=5
failed=1
lastFailure=negative_amount
```

The failure code is fixed by the application. It exposes no invoice values,
identifiers or exception text. A finished batch can contain failures.
If `running` persists with unchanged counts, check the configured interval,
then read `jobs_diagnostics diagnostics/database-health` and inspect the service logs.
`stopped` means the worker exited unexpectedly. Counts reflect the last
committed batch state. A cached database sample can lag behind a failure.

Use `jobs_api statlite/metrics` for monitoring. An application status of
`UP` alone cannot establish job progress. Use `jobs_diagnostics diagnostics/all` for
a one-off comparison with JVM, heap and database state. Each section is
collected separately. Avoid polling the combined route.

Stop the process and run the normal scenario with the defaults.

```sh
kill "$job_pid"
wait "$job_pid" || true
java -jar examples/job-service/target/job-service.jar &
job_pid=$!
sleep 15
jobs_diagnostics diagnostics/jobs
kill "$job_pid"
wait "$job_pid" || true
unset JOBS_TOKEN JOBS_DIAGNOSTICS JOBS_DIAGNOSTICS_USERNAME JOBS_DIAGNOSTICS_PASSWORD
```

Expect six completions, zero failures and `lastFailure=none` after startup
and six intervals. Restart to repeat any scenario.

## Settings and lifecycle

| JVM property | Environment | Default and meaning |
| --- | --- | --- |
| `app.port` | `PORT` | 8080, from 1 to 65535 |
| `jobs.token` | `JOBS_TOKEN` | Required nonblank bearer token |
| `jobs.paused` | `JOBS_PAUSED` | false, true waits for POST /worker/resume |
| `jobs.invalid` | `JOBS_INVALID` | 0 for normal input, 1–6 selects one invalid invoice |
| `jobs.intervalMillis` | `JOBS_INTERVAL_MILLIS` | 2000, from 1 to 60000 ms before each job |
| `jobs.diagnostics` | `JOBS_DIAGNOSTICS` | **Availability:** Since 0.4.0. Defaults to false, see [diagnostic settings](../../docs/runtime-diagnostics.md) |
| `jobs.diagnostics.username` | `JOBS_DIAGNOSTICS_USERNAME` | **Availability:** Unreleased (0.4.1-SNAPSHOT). Required when diagnostics are enabled |
| `jobs.diagnostics.password` | `JOBS_DIAGNOSTICS_PASSWORD` | **Availability:** Unreleased (0.4.1-SNAPSHOT). Required when diagnostics are enabled |

[JobApplication](src/main/java/pvrlabs/coilbase/example/jobs/JobApplication.java)
validates settings, enables monitoring and registers the lazy `jobs` contributor.
It starts [JobWorker](src/main/java/pvrlabs/coilbase/example/jobs/JobWorker.java)
only after Jex starts. The worker waits outside transactions.
[JobRepository](src/main/java/pvrlabs/coilbase/example/jobs/JobRepository.java)
reads the next pending invoice, writes its outcome and counts the batch in
one Jdbi transaction. The worker publishes immutable counts after commit.
Diagnostic requests borrow no connections. This design assumes one consumer
and a fixed batch. On shutdown the application releases any wait and joins
the worker before CoilBase closes the pool.

## Check connection pressure

**Availability:** Since 0.3.0.

With the service paused and the authenticated helper above, run
`jobs_diagnostics diagnostics/database-pool`. A healthy database can still have jobs
waiting for connections. Look for repeated positive `waiting` readings with
no idle connections. Compare with `jobs_diagnostics diagnostics/database-health`.
See [pool statuses](../../docs/runtime-diagnostics.md#primary-database-pool).

In one local Temurin 25 run with HikariCP 7.1.0 and two idle connections,
50 sequential authenticated loopback reads per endpoint after 10 warmups
each took a median 0.51 ms for pool statistics and 0.60 ms for cached health
on a reused HTTP connection. These timings include HTTP overhead and say
little about larger pools or concurrent traffic.
