#!/usr/bin/env bash
# Run after the full evaluation with scripts/phase124_local_stack.sh active.
set -u
cd "$(dirname "$0")/.."
export JAVA_HOME="${PHASE124_JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
export PATH="$JAVA_HOME/bin:$PATH"
export PARSER_BASE_URL=http://127.0.0.1:18090
export PARSER_DIAGNOSTICS_DIR="$PWD/target/phase124-store"
export PYTHONDONTWRITEBYTECODE=1
out=docs/evaluations/phase-1.24
run_check() {
  name="$1"; shift
  "$@" >"$out/$name.log" 2>&1
  code=$?
  echo "$code" >"$out/$name.exit"
  echo "$name: $code"
}
while [ ! -f "$out/container-full-evaluation.exit" ]; do sleep 5; done
if [ -f target/evaluation-report.json ]; then
  cp target/evaluation-report.json "$out/development-evaluation-report.json"
  run_check evidence python3 scripts/phase124_evidence.py
  run_check reference-score python3 scripts/phase124_reference_score.py
else
  echo "Evaluation report unavailable; reference scoring blocked." >&2
fi
run_check live-integration mvn -B -o -Dmaven.repo.local=/private/tmp/phase1-m2 -Pintegration verify
while [ ! -f "$out/concurrency-java21-rerun.exit" ]; do sleep 5; done
run_check operations-java21 python3 scripts/phase124_operations.py
run_check supplementary python3 scripts/phase123_payslips.py --output "$out/supplementary-tesseract-results.json"
run_check negative python3 scripts/phase123_probes.py --set negative --output "$out/negative-tesseract-results.json"
run_check layout python3 scripts/phase123_probes.py --set layout --output "$out/layout-tesseract-results.json"
