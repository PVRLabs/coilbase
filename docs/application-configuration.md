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

## Manual configuration in Java

You can group settings in a record and define factories such as `development()`,
`testing()` and `production()`. To load deployment overrides directly, read
`System.getProperty` or `System.getenv` in your factories and handle conversion
and validation in Java.

```java
record AppConfig(int port) {
    AppConfig {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("port must be between 0 and 65535");
        }
    }

    static AppConfig development() {
        return new AppConfig(8080);
    }
}
```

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
