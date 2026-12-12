# Application configuration

Use ordinary Java to choose configuration at the entrypoint, then pass it to
the components that need it. An application can group its settings in a record
and define factories such as `development()`, `testing()` and `production()`.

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

Applications can also read settings directly with `System.getProperty` or
`System.getenv` and handle conversion and validation in their factories.

## Optional property helper

`ConfigProperties` and the Hello CoilBase preflight example are available
in the development branch (`0.1.1-SNAPSHOT`). Release 0.1.0 supports the
plain Java approach above.

`pvrlabs.coilbase.ConfigProperties` in Core resolves and validates values
one at a time. Use `new ConfigProperties()` for system properties, named
environment variables and defaults. Use `new ConfigProperties(overrides)`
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

## Configuration preflight

Hello CoilBase runs the same configuration factory for a deployment check and
normal startup. The check exits before creating a datasource or server. Invalid
configuration exits with an error in either mode.

```sh
java -Dhello.http.port=8081 -jar hello-coilbase.jar --check-config
```

For datasource choices and ownership, see [Database configuration](database-configuration.md).
