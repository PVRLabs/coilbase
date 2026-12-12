"""Exercise the Hello CoilBase configuration CLI using the packaged JAR."""

import os
import subprocess
import sys


def launch(jar, *args, options=(), port="0"):
    result = subprocess.run(
        ["java", "-Xlog:class+load=info", *options, "-jar", jar, *args],
        env={**os.environ, "PORT": port, "HELLO_DB_POOL_MAX_SIZE": "4"},
        capture_output=True,
        text=True,
        timeout=10,
    )
    assert "com.zaxxer.hikari.HikariDataSource " not in result.stdout, result
    return result


def main(jar):
    valid = launch(jar, "--check-config", options=("-Dhello.http.port=0",), port="")
    assert valid.returncode == 0 and not valid.stderr, valid

    invalid = launch(jar, "--check-config", port="fixture-sensitive-port")
    assert invalid.returncode != 0, invalid
    assert "hello.http.port (PORT): expected an integer from 0 to 65535" in invalid.stderr, invalid
    assert "fixture-sensitive-port" not in invalid.stderr, invalid

    for args in (("--check-confg",), ("--check-config", "extra"), ("extra", "--check-config")):
        rejected = launch(jar, *args)
        assert rejected.returncode == 2, rejected
        assert rejected.stderr.strip() == "Usage: java -jar hello-coilbase.jar [--check-config]", rejected

    print("Packaged Hello configuration preflight passed")


if __name__ == "__main__":
    main(sys.argv[1])
