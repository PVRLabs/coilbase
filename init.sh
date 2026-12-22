#!/usr/bin/env bash
set -euo pipefail

readonly COILBASE_VERSION=0.3.0

usage() {
    cat <<'EOF'
Usage: bash init.sh APP_NAME [--package JAVA_PACKAGE] [--group-id MAVEN_GROUP_ID]
       bash init.sh --help

Create APP_NAME in the current directory. The Java package defaults to
com.example, and the Maven group ID defaults to the Java package.
EOF
}

fail() {
    printf 'Error: %s\n' "$1" >&2
    exit 1
}

main() {
    if [[ $# -eq 1 && $1 == --help ]]; then
        usage
        return
    fi

    [[ $# -gt 0 ]] || fail 'An application name is required. Use --help for usage.'
    local app=$1
    shift
    [[ $app =~ ^[a-zA-Z0-9][a-zA-Z0-9_-]*$ ]] ||
        fail 'Use letters, digits, hyphens, or underscores for the application name, starting with a letter or digit.'

    local package=com.example group_id='' package_set=false group_id_set=false
    while [[ $# -gt 0 ]]; do
        case "$1" in
            --package|--group-id)
                [[ $# -ge 2 && -n $2 && $2 != --* ]] || fail "Missing value for $1."
                if [[ $1 == --package ]]; then
                    [[ $package_set == false ]] || fail 'Specify --package only once.'
                    package=$2
                    package_set=true
                else
                    [[ $group_id_set == false ]] || fail 'Specify --group-id only once.'
                    group_id=$2
                    group_id_set=true
                fi
                shift 2
                ;;
            *) fail "Unknown argument: $1" ;;
        esac
    done

    local identifier='[a-zA-Z_$][a-zA-Z0-9_$]*'
    [[ $package =~ ^$identifier(\.$identifier)*$ ]] || fail "Invalid Java package: $package"
    [[ $package != java && $package != java.* ]] || fail "Reserved Java package: $package"
    local segment
    local -a segments
    IFS=. read -r -a segments <<< "$package"
    for segment in "${segments[@]}"; do
        case "$segment" in
            _|abstract|assert|boolean|break|byte|case|catch|char|class|const|continue|default|do|double|\
            else|enum|extends|false|final|finally|float|for|goto|if|implements|import|instanceof|int|\
            interface|long|native|new|null|package|private|protected|public|return|short|static|\
            strictfp|super|switch|synchronized|this|throw|throws|transient|true|try|void|volatile|while)
                fail "Reserved Java package segment: $segment"
                ;;
        esac
    done

    group_id=${group_id:-$package}
    [[ $group_id =~ ^[a-zA-Z0-9_-]+(\.[a-zA-Z0-9_-]+)*$ ]] || fail "Invalid Maven group ID: $group_id"
    [[ ! -e $app && ! -L $app ]] || fail "Destination already exists: $app"

    local package_path=${package//./\/}
    local main_java="$app/src/main/java/$package_path"
    local test_java="$app/src/test/java/$package_path"

    mkdir -- "$app"
    mkdir -p -- "$main_java" "$test_java" "$app/src/main/resources"

    cat > "$app/pom.xml" <<EOF
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>
  <groupId>$group_id</groupId>
  <artifactId>$app</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <properties>
    <maven.compiler.release>21</maven.compiler.release>
    <avaje.http.version>3.13</avaje.http.version>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
  </properties>
  <repositories>
    <repository>
      <id>pvrlabs</id>
      <url>https://pvrlabs.github.io/maven/</url>
    </repository>
  </repositories>
  <dependencies>
    <dependency>
      <groupId>io.avaje</groupId>
      <artifactId>avaje-http-api</artifactId>
      <version>\${avaje.http.version}</version>
      <exclusions>
        <exclusion>
          <groupId>io.avaje</groupId>
          <artifactId>avaje-http-inject-plugin</artifactId>
        </exclusion>
      </exclusions>
    </dependency>
    <!-- The generated adapter has @Singleton metadata; no DI container is used. -->
    <dependency>
      <groupId>jakarta.inject</groupId>
      <artifactId>jakarta.inject-api</artifactId>
      <version>2.0.1</version>
      <scope>provided</scope>
    </dependency>
    <dependency>
      <groupId>xyz.pvrlabs</groupId>
      <artifactId>coilbase-jex</artifactId>
      <version>$COILBASE_VERSION</version>
    </dependency>
    <dependency>
      <groupId>com.zaxxer</groupId>
      <artifactId>HikariCP</artifactId>
      <version>7.1.0</version>
    </dependency>
    <dependency>
      <groupId>com.h2database</groupId>
      <artifactId>h2</artifactId>
      <version>2.5.252</version>
    </dependency>
    <dependency>
      <groupId>org.junit.jupiter</groupId>
      <artifactId>junit-jupiter</artifactId>
      <version>5.13.4</version>
      <scope>test</scope>
    </dependency>
  </dependencies>
  <build>
    <finalName>$app</finalName>
    <plugins>
      <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-compiler-plugin</artifactId>
        <version>3.14.0</version>
        <configuration>
          <parameters>true</parameters>
          <proc>full</proc>
          <annotationProcessorPaths>
            <path>
              <groupId>io.avaje</groupId>
              <artifactId>avaje-http-jex-generator</artifactId>
              <version>\${avaje.http.version}</version>
            </path>
          </annotationProcessorPaths>
        </configuration>
      </plugin>
      <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-surefire-plugin</artifactId>
        <version>3.5.3</version>
      </plugin>
      <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-jar-plugin</artifactId>
        <version>3.4.2</version>
        <configuration>
          <archive>
            <manifest>
              <mainClass>$package.Application</mainClass>
              <addClasspath>true</addClasspath>
              <classpathPrefix>lib/</classpathPrefix>
            </manifest>
          </archive>
        </configuration>
      </plugin>
      <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-dependency-plugin</artifactId>
        <version>3.8.1</version>
        <executions>
          <execution>
            <id>runtime</id>
            <phase>package</phase>
            <goals>
              <goal>copy-dependencies</goal>
            </goals>
            <configuration>
              <includeScope>runtime</includeScope>
              <outputDirectory>\${project.build.directory}/lib</outputDirectory>
            </configuration>
          </execution>
        </executions>
      </plugin>
    </plugins>
  </build>
</project>
EOF

    cat > "$app/.gitignore" <<'EOF'
/target/
EOF

    cat > "$app/README.md" <<EOF
# $app

A CoilBase application with Jex, annotated Avaje HTTP routes, and an in-memory H2
database. The application seeds a greeting when it starts.

## Run locally

Use JDK 21 or later and Maven 3.9 or later.

\`\`\`sh
mvn verify
java -jar target/$app.jar
\`\`\`

In another terminal, call the database-backed endpoint at
http://localhost:8080/greetings.

\`\`\`sh
curl -fsS http://localhost:8080/greetings
\`\`\`

Keep the JAR and its sibling \`lib/\` directory together. Set \`PORT\` to
choose a different HTTP port.

## Next steps

The [Hello CoilBase walkthrough](https://github.com/PVRLabs/coilbase/blob/main/docs/getting-started.md#hello-coilbase-walkthrough)
shows how to wire a service layer and manage transactions.
EOF

    cat > "$main_java/Application.java" <<EOF
package $package;

import com.zaxxer.hikari.HikariDataSource;
import io.avaje.jex.Jex;
import javax.sql.DataSource;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;

public final class Application extends CoilBaseJexApplication {
    @Override
    protected DataSource createPrimaryDataSource() {
        var pool = new HikariDataSource();
        pool.setJdbcUrl("jdbc:h2:mem:greetings");
        pool.setUsername("sa");
        return pool;
    }

    @Override
    protected void registerRoutes(Jex jex) {
        db().executeScriptResource("/schema.sql");
        var repository = new GreetingRepository(db());
        var controller = new GreetingController(repository);
        jex.routing(new GreetingController\$Route(controller));
    }

    public static void main(String[] args) {
        new Application().start();
    }
}
EOF

    cat > "$main_java/GreetingController.java" <<EOF
package $package;

import io.avaje.http.api.Controller;
import io.avaje.http.api.Get;
import java.util.List;

@Controller("/greetings")
public class GreetingController {
    private final GreetingRepository repository;

    public GreetingController(GreetingRepository repository) {
        this.repository = repository;
    }

    @Get
    public List<String> greetings() {
        return repository.findAll();
    }
}
EOF

    cat > "$main_java/GreetingRepository.java" <<EOF
package $package;

import java.util.List;
import pvrlabs.coilbase.RepositoryContext;

public final class GreetingRepository {
    private final RepositoryContext db;

    public GreetingRepository(RepositoryContext db) {
        this.db = db;
    }

    public List<String> findAll() {
        return db.query("SELECT message FROM greetings", query -> query.mapTo(String.class).list());
    }
}
EOF

    cat > "$app/src/main/resources/schema.sql" <<'EOF'
CREATE TABLE greetings (message VARCHAR(200) NOT NULL);
INSERT INTO greetings (message) VALUES ('Hello, CoilBase!');
EOF

    cat > "$test_java/ApplicationTest.java" <<EOF
package $package;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApplicationTest {
    @Test
    void servesGreetingFromDatabase() throws Exception {
        var server = new Application().start(0);
        try (var client = HttpClient.newHttpClient()) {
            var uri = URI.create("http://127.0.0.1:" + server.port() + "/greetings");
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertEquals(200, response.statusCode());
            assertEquals("[\\"Hello, CoilBase!\\"]", response.body());
        } finally {
            server.shutdown();
        }
    }
}
EOF

    cat <<EOF
Created $app.

Build and run:
  cd $app
  mvn verify
  java -jar target/$app.jar

In another terminal:
  curl -fsS http://localhost:8080/greetings
EOF
}

main "$@"
