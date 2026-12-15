# CoilBase 0.2.1

StatLite monitoring now reports process CPU usage in logical CPU cores when the JVM supports it. The first snapshot omits the metric while establishing a baseline. See the [monitoring guide](https://github.com/PVRLabs/coilbase/blob/0.2.1/docs/statlite-monitoring.md#process-cpu-usage).

This release also adds an initializer for standalone CoilBase applications. See the [README](https://github.com/PVRLabs/coilbase/blob/0.2.1/README.md).

## Upgrading from 0.2.0

Upgrade Core and Jex together to 0.2.1. Existing monitoring integrations automatically expose the new optional metric. StatLite displays CPU usage in cores, which can exceed 1.0.
