#!/usr/bin/env python3
"""Stage the complete reactor locally, then test consumers with empty Maven caches."""
import argparse
from pathlib import Path
import json
import sys
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--skip-producer-tests", action="store_true",
                    help="Skip producer test execution during staging after a successful reactor build")
args = parser.parse_args()

root = Path(__file__).resolve().parents[1]
output = root / "target" / "consumer-verification"
output.mkdir(parents=True, exist_ok=True)
run = Path(tempfile.mkdtemp(prefix="run-", dir=output))
staging = run / "repository"
staging.mkdir()
maven = shutil.which("mvn-lite") or shutil.which("mvn")
if not maven:
    raise SystemExit("Maven is required")


def execute(label, args, cwd):
    print(label, flush=True)
    log = run / (label + ".log")
    with log.open("w") as stream:
        result = subprocess.run([maven, *args], cwd=cwd, stdout=stream, stderr=subprocess.STDOUT)
    if result.returncode:
        print(log.read_text())
        raise SystemExit(f"Failed: {label}; evidence: {run}")


# Build the producer in a copy so `clean` cannot remove this run’s evidence.
# Staging writes only to the scratch file repository, with local installation skipped.
producer = run / "producer"
shutil.copytree(root, producer, ignore=shutil.ignore_patterns("target", ".git"))
stage_args = ["clean", "deploy", "-Dmaven.install.skip=true",
              "-DaltDeploymentRepository=verification::" + staging.as_uri()]
if args.skip_producer_tests:
    stage_args.append("-DskipTests")
execute("stage-reactor", stage_args, producer)
for artifact in ("coilbase-parent", "coilbase-core", "coilbase-jex", "coilbase-jex-pac4j"):
    assert list((staging / "xyz/pvrlabs" / artifact).rglob("*.pom")), artifact

ns = {"m": "http://maven.apache.org/POM/4.0.0"}
version = ET.parse(root / "pom.xml").findtext("m:version", namespaces=ns)
jackson_version = ET.parse(producer / "coilbase-jex/pom.xml").findtext("m:properties/m:jackson.version", namespaces=ns)
summary = {}
for module in ("core", "jex", "pac4j"):
    consumer = run / (module + "-consumer")
    shutil.copytree(root / "verification/consumers" / module, consumer)
    cache = run / (module + "-maven-cache")
    assert not cache.exists()
    execute(module + "-consumer", ["-Dmaven.repo.local=" + str(cache),
            "-Dcoilbase.repository=" + staging.as_uri(), "clean", "verify",
            "org.apache.maven.plugins:maven-dependency-plugin:3.8.1:tree",
            "-Dscope=runtime", "-DoutputFile=target/runtime-dependencies.txt"], consumer)
    if module == "jex":
        execute("jex-classpath", ["-Dmaven.repo.local=" + str(cache),
                "-Dcoilbase.repository=" + staging.as_uri(),
                "org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath",
                "-DincludeScope=runtime", "-Dmdep.outputFile=target/classpath.txt"], consumer)
        subprocess.run([sys.executable, root / "scripts/check-class-loading.py"], cwd=consumer, check=True)
    # These consumers have no parent and are outside the producer reactor. Maven
    # must fetch the library parent from the staged repository to resolve them.
    parent = cache / "xyz/pvrlabs/coilbase-parent" / version
    assert any(parent.glob("coilbase-parent-*.pom")), "Library parent was not resolved"
    tree = (consumer / "target/runtime-dependencies.txt").read_text()
    assert "com.zaxxer:HikariCP:" not in tree, tree
    pac4j_dependencies = ("org.pac4j:pac4j-http:", "com.github.ben-manes.caffeine:caffeine:",
                          "xyz.pvrlabs:coilbase-jex-pac4j:")
    if module == "pac4j":
        assert all(dependency in tree for dependency in pac4j_dependencies), tree
    else:
        assert not any(dependency in tree for dependency in ("org.pac4j:", "com.github.ben-manes.caffeine:",
                                                             "xyz.pvrlabs:coilbase-jex-pac4j:")), tree
    if module == "core":
        assert "com.fasterxml.jackson" not in tree and "io.avaje" not in tree, tree
    else:
        assert f"jackson-datatype-jsr310:jar:{jackson_version}:compile" in tree, tree
    reports = [ET.parse(p).getroot() for p in (consumer / "target/surefire-reports").glob("TEST-*.xml")]
    assert reports and all(int(r.get("failures", 0)) + int(r.get("errors", 0)) + int(r.get("skipped", 0)) == 0 for r in reports)
    summary[module] = {"tests": sum(int(r.get("tests", 0)) for r in reports),
                       "parent_resolved": True, "runtime_dependencies": tree}
(run / "summary.json").write_text(json.dumps(summary, indent=2) + "\n")
print(f"PASS: complete local staging, parent resolution, Core and Jex isolation, Jex Java time JSON, and pac4j authentication. Evidence: {run}")
