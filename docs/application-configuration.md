# Application configuration

Define typed application settings in Java with defaults and validation. Override
them through environment variables or JVM system properties without changing
application code. Load the settings at the entry point and pass them to the
components that need them.

## Optional property helper

**Availability:** Since 0.2.0.

The optional `pvrlabs.coilbase.ConfigProperties` helper in Core looks up, parses,
and validates settings one at a time. Use `new ConfigProperties()` for JVM
system properties, named environment variables and defaults. Use
`new ConfigProperties(overrides)`
when application code needs to supply higher-priority values, such as test
fixtures that avoid changing system properties. The map is keyed by JVM
property name, and the helper takes an immutable snapshot.

The helper checks each source in this order.

1. Application overrides
2. JVM system property
3. Explicitly named environment variable, if a name was supplied
4. Default, if the method accepts one

A present empty value stops lookup. `string` preserves empty text and
`required` rejects missing or blank text. `integer` follows
`Integer.parseInt` without trimming and can enforce inclusive bounds.
`bool` accepts exactly `true` or `false` in lowercase. `matching` uses
`Pattern.matcher(value).matches()` to check the entire string. Pass
`null` for the environment variable name when you only want overrides,
JVM properties and defaults.

Each call validates the selected value and any constrained default. An
invalid value fails at its own priority. Diagnostics identify the property
and expected constraint and omit supplied values and parser details. Use
public names and patterns in the property declarations.

[Hello CoilBase](../examples/hello-coilbase/src/main/java/pvrlabs/coilbase/example/hello/HelloApplication.java)
uses bounded integers for its HTTP port and Hikari pool size. Its direct
constructor supplies local defaults. In
[CoilBase PetClinic](https://github.com/ejboy/coilbase-petclinic), the same
API can replace the lookups in its startup factory while retaining the
record constructor and its database URL and port checks.

```java
static AppConfig fromEnv() {
    var properties = new ConfigProperties();
    return new AppConfig(
            properties.string("petclinic.db.url", "PETCLINIC_DB",
                    "jdbc:h2:mem:petclinic;DB_CLOSE_DELAY=-1"),
            properties.string("petclinic.db.user", "PETCLINIC_DB_USER", ""),
            properties.string("petclinic.db.password", "PETCLINIC_DB_PASSWORD", ""),
            properties.bool("petclinic.secure-cookie", "PETCLINIC_SECURE_COOKIE", true),
            properties.integer("petclinic.port", "PORT", 8080, 0, 65535));
}
```

PetClinic's credentials can be empty and its secure-cookie setting benefits
from strict parsing. Its record still owns any rules involving more than one
setting. Configuration takes effect when the application constructs resources
using the record.

## Application configuration and dependency injection

CoilBase applications can use constructor injection directly. In
[Hello CoilBase](../examples/hello-coilbase/src/main/java/pvrlabs/coilbase/example/hello/HelloApplication.java),
the application creates a repository, passes it to the service and passes
the service to the controller. A local variable is enough to share an instance.

### A configuration class for a feature

**Availability:** Unreleased (0.5.0-SNAPSHOT).

When a test needs to replace one dependency while keeping the rest of the
application intact, give the feature a configuration class.
[Job Service](../examples/job-service/README.md#wiring-and-lifecycle) shows
one way to do this with ordinary Java. The class names are application
conventions. CoilBase does not discover or instantiate them.

[JobConfiguration](../examples/job-service/src/main/java/pvrlabs/coilbase/example/jobs/JobConfiguration.java)
validates the batch settings in its constructor and supplies the HTTP
settings and datasource. The application delegates its `createPrimaryDataSource()`
hook to `configuration.createDataSource()`. Once the database is available, it calls
`configuration.create(db())` once. This method defines which instances are shared.

```java
public final JobComponents create(RepositoryContext db) {
    var repository = jobRepository(db);
    repository.initialize(invalidJob);
    var service = jobService(db, repository);
    var worker = jobWorker(service);
    return new JobComponents(service, worker);
}

protected JobRepository jobRepository(RepositoryContext db) {
    return new JobRepository(db);
}
```

The application calls two public methods at different lifecycle stages.
`createDataSource()` supplies the pool that CoilBase will close. The final
`create(db)` method assembles the batch after the pool is available.
The batch factories are protected so tests can replace individual dependencies
while application code uses the same assembly sequence.

Never call overridable factories from a constructor. A subclass may still
be initializing its own fields.
[TestJobConfiguration](../examples/job-service/src/test/java/pvrlabs/coilbase/example/jobs/TestJobConfiguration.java)
overrides `jobRepository` so a test can pause a real write before commit.
The [shutdown test](../examples/job-service/src/test/java/pvrlabs/coilbase/example/jobs/JobApplicationTest.java)
also overrides `createDataSource()` to observe when the application closes its pool.

Choose the configuration at the entry point. When development and production
differ only in values, use the same class with different property values.
When construction differs, supply a different factory implementation.
CoilBase leaves that choice to the application.

[JobComponents](../examples/job-service/src/main/java/pvrlabs/coilbase/example/jobs/JobComponents.java)
exposes the shared service and worker. Its `close()` waits for the worker
to finish. The application coordinates startup and shutdown with a
[lifecycle listener](application-lifecycle.md). CoilBase closes the primary
datasource after the worker stops.

## Configuration preflight

Because configuration is defined and validated in Java, applications can implement
a configuration check without initializing databases, starting HTTP servers, or
creating other resources.

For example,
[Hello CoilBase](../examples/hello-coilbase/README.md#typed-settings-and-configuration-check)
implements a `--check-config` command-line argument that runs the same
configuration factory used during normal startup and exits after validation.

```sh
java -Dhello.http.port=8081 -jar hello-coilbase.jar --check-config
```

Applications own their command-line argument handling and can adopt this pattern
as needed.

For datasource choices and ownership, see [Database configuration](database-configuration.md).
