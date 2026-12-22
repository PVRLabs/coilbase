"""Run functional checks and measure fresh application processes, one at a time."""
import http.client
import os
from pathlib import Path
import platform
import re
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parent
NATIVE = sys.argv[1:] == ["native"]
IMAGE = Path("target/smoke")


def process_stats(pid):
    """Return RSS in KiB, thread count and high-water RSS in KiB when available."""
    try:
        if sys.platform == "darwin":
            rss = subprocess.check_output(["ps", "-o", "rss=", "-p", str(pid)])
            threads = subprocess.check_output(["ps", "-M", "-p", str(pid)])
            return int(rss), len(threads.splitlines()) - 1, None
        fields = dict(re.findall(r"^(VmRSS|Threads|VmHWM):\s+(\d+)",
                                 Path(f"/proc/{pid}/status").read_text(), re.M))
        return tuple(int(fields[k]) if k in fields else None for k in ("VmRSS", "Threads", "VmHWM"))
    except (OSError, ValueError, subprocess.SubprocessError):
        return None, None, None


def mib(kib):
    return f"{kib / 1024:.2f}" if kib is not None else "N/A"


def snapshot(command, scenario):
    start = time.monotonic()
    log = Path(f"target/{scenario}.log")
    with log.open("w") as output, subprocess.Popen(
            [*command, scenario], stdin=subprocess.PIPE, stdout=output) as app:
        try:
            while not (ready := re.search(r"^READY (\d+)$", log.read_text(), re.M)):
                if app.poll() is not None or time.monotonic() - start > 60:
                    raise RuntimeError(f"{scenario} failed to start: {log.read_text()}")
                time.sleep(0.01)
            startup = round((time.monotonic() - start) * 1000)
            time.sleep(2)
            idle, before, _ = process_stats(app.pid)
            client = http.client.HTTPConnection("127.0.0.1", int(ready[1]), timeout=5)
            expected = "provider=HikariCP\nstatus=running\n" if scenario == "active" else "status=unsupported"
            for _ in range(50):
                client.request("GET", "/diagnostics/database-pool")
                response = client.getresponse()
                body = response.read().decode()
                if response.status != 200 or not body.startswith(expected):
                    raise RuntimeError(f"{scenario}: HTTP {response.status} {body}")
            post, after, peak = process_stats(app.pid)
            client.close()
            app.stdin.close()
            if app.wait(timeout=10):
                raise RuntimeError(f"{scenario} shutdown failed")
        finally:
            if app.poll() is None:
                app.kill()
    print(f"{scenario} workload: {time.monotonic() - start:.2f}s", flush=True)
    return startup, mib(idle), mib(post), mib(peak), before, after, mib(IMAGE.stat().st_size / 1024 if NATIVE else None)


def main():
    os.chdir(ROOT)
    labels = ["Startup (ms)", "Idle RSS (MiB)", "Post-request RSS (MiB)", "Peak RSS (MiB)",
              "Idle threads", "Post-request threads", "Native executable (MiB)"]
    results = []
    for version, scenarios in [("absent", ["absent"]), ("7.1.0", ["unused", "active"])]:
        subprocess.run(["bash", "smoke.sh", version, *sys.argv[1:]], check=True)
        main_class = "AbsentSmoke" if version == "absent" else "HikariSmoke"
        command = [str(IMAGE)] if NATIVE else ["java", "-cp", "target/classes:" + Path("target/cp").read_text().strip(), main_class]
        for scenario in scenarios:
            values = ["N/A" if v is None else str(v) for v in snapshot(command, scenario)]
            print(f"{scenario}: " + ", ".join(f"{k}={v}" for k, v in zip(labels, values)), flush=True)
            results.append(values)

    version = subprocess.check_output(["java", "-version"], stderr=subprocess.STDOUT, text=True)
    runtime = "Native Image" if NATIVE else "JVM"
    summary = [f"### CoilBase pool snapshots ({runtime})", "",
               f"{platform.system()} {platform.release()} {platform.machine()} · HikariCP 7.1.0 · default runtime options",
               "", "```", version.strip(), "```", "",
               "One launch each, one held H2 connection. Startup to ready, 2 s idle, then 50 sequential "
               "loopback GETs to /diagnostics/database-pool. Peak through last request where available.",
               "", "| Metric | Hikari absent | Hikari unused | Hikari active |", "|---|---:|---:|---:|"]
    for label, values in zip(labels, zip(*results)):
        summary.append(f"| {label} | " + " | ".join(values) + " |")
    report = "\n".join(summary) + "\n"
    print(report)
    if "GITHUB_STEP_SUMMARY" in os.environ:
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as stream:
            stream.write(report)


if __name__ == "__main__":
    main()
