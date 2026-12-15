#!/usr/bin/env bash
set -euo pipefail

init="$(cd "$(dirname "$0")/../.." && pwd)/init.sh"
work_dir=$(mktemp -d)
server_pid=''
trap '
    if [[ -n $server_pid ]]; then
        kill "$server_pid" 2>/dev/null || true
        wait "$server_pid" 2>/dev/null || true
    fi
    rm -rf -- "$work_dir"
' EXIT
cd "$work_dir"

reject() {
    if bash "$init" "$@" > rejection.log 2>&1; then
        printf 'Unexpected success for arguments: %s\n' "$*" >&2
        exit 1
    fi
}

"$init" --help | grep -F 'Usage:'
bash "$init" my-app
grep -Fx '  <groupId>com.example</groupId>' my-app/pom.xml
test -f my-app/src/main/java/com/example/Application.java

bash "$init" custom-app --package com.mycompany.myapp --group-id com.mycompany
grep -Fx '  <groupId>com.mycompany</groupId>' custom-app/pom.xml
grep -Fx 'package com.mycompany.myapp;' custom-app/src/main/java/com/mycompany/myapp/Application.java

cat "$init" | bash -s -- piped-app --package org.example
grep -Fx '  <groupId>org.example</groupId>' piped-app/pom.xml
test -f piped-app/src/main/java/org/example/Application.java

reject
reject '../outside'
reject 'bad name'
reject invalid --package com..example
reject invalid --package com.class
reject invalid --group-id 'bad/group'
reject invalid --unknown
reject invalid --package
reject invalid --group-id --package com.example
test ! -e invalid

mkdir existing
reject existing
test ! -e existing/pom.xml

cd my-app
"${MAVEN:-mvn}" -B -ntp -Dmaven.repo.local="$work_dir/maven-repo" verify

PORT=18080 java -jar target/my-app.jar > server.log 2>&1 &
server_pid=$!
for ((attempt = 0; attempt < 100; attempt++)); do
    kill -0 "$server_pid" 2>/dev/null || break
    if response=$(curl -fsS --max-time 1 http://127.0.0.1:18080/greetings 2>/dev/null); then
        if [[ $response == '["Hello, CoilBase!"]' ]]; then
            printf 'Packaged application returned %s\n' "$response"
            exit 0
        fi
        printf 'Unexpected response: %s\n' "$response" >&2
        break
    fi
    sleep 0.2
done

cat server.log >&2
printf 'Packaged application failed the HTTP smoke test.\n' >&2
exit 1
