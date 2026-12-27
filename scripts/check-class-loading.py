"""Run from the built Jex consumer directory via verify-consumers.py."""
from http.client import HTTPConnection
import os
from pathlib import Path
import re
import signal
import subprocess
import time

optional = {
    "pvrlabs.coilbase.jex.JexMonitoring",
    "pvrlabs.coilbase.monitoring.StatLiteMetrics",
    "pvrlabs.coilbase.monitoring.DatabaseHealth",
    "pvrlabs.coilbase.jex.JexDiagnostics",
    "pvrlabs.coilbase.jex.BasicAuth",
    "pvrlabs.coilbase.jex.BearerAuth",
    "pvrlabs.coilbase.jex.AuthorizationHeader",
    "pvrlabs.coilbase.diagnostics.DiagnosticRegistry",
    "pvrlabs.coilbase.jex.JexStaticResources",
    "pvrlabs.coilbase.jex.ApplicationLifecycle",
    "pvrlabs.coilbase.jex.ApplicationLifecycle$Listener",
}

def terminate(signum, frame):
    raise SystemExit(128 + signum)


def wait_for_port(app, path):
    deadline = time.monotonic() + 15
    while app.poll() is None and time.monotonic() < deadline:
        try:
            value = path.read_text()
            # A numeric prefix alone could be a partial write.
            if value.endswith("\n"):
                number = int(value)
                if 0 < number <= 65535:
                    return number
        except (FileNotFoundError, ValueError):
            pass
        time.sleep(0.05)
    raise SystemExit("Hello World failed to publish a valid port")


signal.signal(signal.SIGTERM, terminate)
signal.signal(signal.SIGHUP, terminate)
target = Path("target").resolve()
classpath = str(target / "classes") + os.pathsep + (target / "classpath.txt").read_text().strip()
port = target / "port"
port.unlink(missing_ok=True)
log = target / "classes.log"
log.unlink(missing_ok=True)
print(f"Checking default class loading in {log}", flush=True)
with subprocess.Popen(["java", "-Xlog:class+load=info:file=classes.log", "-cp", classpath,
                       "consumer.HelloWorld"], cwd=target, stdin=subprocess.PIPE) as app:
    try:
        client = HTTPConnection("127.0.0.1", wait_for_port(app, port), timeout=5)
        for path, status in [("/", 200), ("/missing", 404)]:
            client.request("GET", path)
            response = client.getresponse()
            body = response.read()
            if response.status != status or (path == "/" and body != b"Hello World"):
                raise SystemExit(f"Unexpected GET {path} response: {response.status} {body!r}")
        client.close()
        app.communicate(timeout=10)
        if app.returncode:
            raise SystemExit(f"Hello World exited with {app.returncode}")
    finally:
        if app.poll() is None:
            app.kill()
            app.wait()
        port.unlink(missing_ok=True)

if not log.is_file() or not log.stat().st_size:
    raise SystemExit(f"Missing or empty class-loading log: {log}")

loaded = set(re.findall(r"\[class,load\]\s+(\S+)", log.read_text()))
if "pvrlabs.coilbase.jex.CoilBaseJexApplication" not in loaded:
    raise SystemExit(f"Missing application class in {log}")
if loaded & optional:
    raise SystemExit(f"Optional classes loaded by default: {sorted(loaded & optional)}")
