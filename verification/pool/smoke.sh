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
# Synthetic runtime credentials used by AbsentSmoke on the JVM and in Native Image.
export SMOKE_DIAGNOSTICS_USER=smoke-diagnostics-operator
export SMOKE_DIAGNOSTICS_PASSWORD=smoke-diagnostics-first
check_auth_logs() {
    local rotated=smoke-diagnostics-restarted
    local first_token rotated_token
    first_token=$(printf '%s:%s' "$SMOKE_DIAGNOSTICS_USER" "$SMOKE_DIAGNOSTICS_PASSWORD" | base64)
    rotated_token=$(printf '%s:%s' "$SMOKE_DIAGNOSTICS_USER" "$rotated" | base64)
    if grep -Fq -e "$SMOKE_DIAGNOSTICS_USER" -e "$SMOKE_DIAGNOSTICS_PASSWORD" -e "$rotated" \
        -e "$first_token" -e "$rotated_token" target/smoke.log target/rotated.log; then
        echo "Unexpected credential in smoke logs" >&2
        exit 1
    fi
}

if [[ ${2:-} == native ]]; then
    java -agentlib:native-image-agent=config-output-dir=target/metadata -cp "$cp" "$main"
    native-image --no-fallback -H:ConfigurationFileDirectories=target/metadata -cp "$cp" "$main" -o target/smoke
    run=(target/smoke)
else
    run=(java -cp "$cp" "$main")
fi
"${run[@]}" > target/smoke.log 2>&1 || { cat target/smoke.log >&2; exit 1; }
if [[ $main == AbsentSmoke ]]; then
    SMOKE_DIAGNOSTICS_PREVIOUS_PASSWORD=$SMOKE_DIAGNOSTICS_PASSWORD \
        SMOKE_DIAGNOSTICS_PASSWORD=smoke-diagnostics-restarted "${run[@]}" > target/rotated.log 2>&1 \
        || { cat target/rotated.log >&2; exit 1; }
    check_auth_logs
    cat target/rotated.log
elif [[ ${2:-} != native ]]; then
    # One detection failure and one sampling failure across repeated reads.
    test "$(grep -c 'Database pool diagnostics disabled' target/smoke.log)" -eq 2
fi
cat target/smoke.log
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
