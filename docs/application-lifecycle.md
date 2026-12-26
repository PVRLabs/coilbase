# Application lifecycle listeners

**Availability:** Unreleased (0.4.1-SNAPSHOT).

In a `CoilBaseJexApplication`, register an `ApplicationLifecycleListener` before calling `start()` or
`start(port)`. Override only the callbacks you need. For example, the
[Job Service](../examples/job-service) starts its worker once HTTP is ready
and waits for it to finish any in-flight transaction before the pool closes.

```java
addLifecycleListener(new ApplicationLifecycleListener() {
    @Override
    public void afterStart() {
        jobs.worker().start();
    }

    @Override
    public void onShutdown() {
        if (jobs != null) jobs.close();
    }
});
```

## Callback order and cleanup

Callbacks run synchronously. Each startup phase follows registration order.

- `beforeStart()` runs after configuration, immediately before Jex starts.
- `afterStart()` runs after Jex starts and any database checks are scheduled.
  HTTP requests can already arrive.
- `onShutdown()` runs once per registration in reverse order, before CoilBase
  closes monitoring and the primary datasource.

A startup failure stops the remaining startup callbacks and shuts down any
started server. All registered listeners receive `onShutdown()`, even if
startup failed before route wiring or `beforeStart()`. The null check above
handles a failure before the application assigned `jobs`. Cleanup continues
if a callback throws. Later failures are suppressed on the first failure.

During failed startup, `start()` rethrows the original failure with cleanup
failures attached. During normal shutdown, Jex 3.7 logs a shutdown hook's
`RuntimeException` and lets `server.shutdown()` return. A normal return
therefore does not guarantee that every cleanup callback succeeded.
Jex's hook exception handler does not catch `Error`.
