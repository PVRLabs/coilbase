#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
main=AbsentSmoke
args=(-B)
if [[ $1 != absent ]]; then
    main=HikariSmoke
    args+=("-Dhikari.version=$1")
fi
"${MVN:-mvn}" "${args[@]}" clean compile org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath -Dmdep.outputFile=target/cp
cp="target/classes:$(cat target/cp)"
if [[ ${2:-} == native ]]; then
    java -agentlib:native-image-agent=config-output-dir=target/metadata -cp "$cp" "$main"
    native-image --no-fallback -H:ConfigurationFileDirectories=target/metadata -cp "$cp" "$main" -o target/smoke
    target/smoke
else
    java -cp "$cp" "$main" 2>&1 | tee target/smoke.log
    if [[ $main == HikariSmoke ]]; then
        # One detection failure and one sampling failure across repeated reads.
        test "$(grep -c 'Database pool diagnostics disabled' target/smoke.log)" -eq 2
    fi
fi
if [[ $1 == 7.1.0 && ${2:-} != native ]]; then
    # Fresh process: excluded, disabled and plain JDBC only. Check application
    # classes, never VM-specific initialization order or thread counts.
    java -Xlog:class+init=info:file=target/init.log -cp "$cp" HikariSmoke isolation
    grep 'Initializing ' target/init.log > target/initialized.txt
    grep -q 'pvrlabs/coilbase/jex/PoolDiagnostics' target/initialized.txt
    if grep -E 'pvrlabs/coilbase/jex/HikariPoolDiagnostics|com/zaxxer/hikari/(HikariConfig|HikariDataSource|pool/HikariPool)' target/initialized.txt; then
        echo "Unexpected adapter or HikariCP initialization" >&2
        exit 1
    fi
    # Guard against adding direct scheduling, thread or database work.
    javap -c -p -classpath "$cp" pvrlabs.coilbase.jex.{PoolDiagnostics,HikariPoolDiagnostics} > target/adapter.txt
    if grep -E 'java/lang/Thread|java/util/(Timer|concurrent/(Executors|.*Executor|.*Pool|CompletableFuture))|java/sql/(Connection|Statement|DriverManager)|\.getConnection:' target/adapter.txt; then
        echo "Unexpected work in pool diagnostics" >&2
        exit 1
    fi
fi
