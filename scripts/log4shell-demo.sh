#!/usr/bin/env bash
# Creates a branch that adds the Log4Shell-vulnerable log4j-core 2.14.1 (CVE-2021-44228,
# CVSS 10.0) to vitals-processor, so you can show the pipeline blocking it at the
# Dependency-Check stage, BEFORE any Docker image is built.
#
#   ./scripts/log4shell-demo.sh && git push -u origin demo/log4shell
#   -> open a pull request -> app-ci fails at "3 · OWASP Dependency-Check"
#   -> close the PR and delete the branch afterwards
set -euo pipefail
cd "$(dirname "$0")/.."

git switch -c demo/log4shell
python3 - <<'PY'
p = "services/vitals-processor/pom.xml"
s = open(p).read()
dep = """    <!-- DEMO ONLY: known-vulnerable library (Log4Shell). The pipeline must block this. -->
    <dependency>
      <groupId>org.apache.logging.log4j</groupId>
      <artifactId>log4j-core</artifactId>
      <version>2.14.1</version>
    </dependency>
"""
s = s.replace("  <dependencies>\n", "  <dependencies>\n" + dep, 1)
open(p, "w").write(s)
PY
git commit -am "demo: add vulnerable log4j-core 2.14.1 (should be blocked by Dependency-Check)"
echo "Branch demo/log4shell ready. Push it and open a pull request."
