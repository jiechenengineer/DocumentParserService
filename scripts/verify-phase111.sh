#!/usr/bin/env bash
set -u

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

RUN_ID="$(date -u +%Y%m%dT%H%M%SZ)"
EVIDENCE_DIR="${PHASE111_EVIDENCE_DIR:-target/phase-1.11}"
REPORT="$EVIDENCE_DIR/verification-$RUN_ID.md"
mkdir -p "$EVIDENCE_DIR"
umask 077

cat > "$REPORT" <<EOF
# Phase 1.11 verification run

- Execution timestamp (UTC): $(date -u +%Y-%m-%dT%H:%M:%SZ)
- Repository: $ROOT_DIR
- Git commit: $(git rev-parse HEAD)
- Required Java version: $(cat .java-version)
- Evidence directory: $EVIDENCE_DIR

EOF

run_check() {
  local name="$1"
  local failure_status="FAIL"
  if [ "${2:-}" = "BLOCKED" ]; then
    failure_status="BLOCKED"
    shift 2
  else
    shift
  fi
  local safe_name log_file rc
  safe_name="$(printf '%s' "$name" | tr ' /' '__')"
  log_file="$EVIDENCE_DIR/$RUN_ID-$safe_name.log"
  printf '\n## %s\n\nCommand: `%s`\n\n' "$name" "$*" >> "$REPORT"
  if "$@" > "$log_file" 2>&1; then
    rc=0
  else
    rc=$?
  fi
  if [ "$rc" -eq 0 ]; then
    printf 'Result: **PASS** (exit %s)\n\n' "$rc" >> "$REPORT"
  else
    printf 'Result: **%s** (exit %s)\n\n' "$failure_status" "$rc" >> "$REPORT"
  fi
  printf 'Log: `%s`\n\n```text\n' "$log_file" >> "$REPORT"
  tail -n 40 "$log_file" >> "$REPORT" || true
  printf '\n```\n' >> "$REPORT"
  return "$rc"
}

run_check "Java version" java -version || true
run_check "Maven version" mvn -version || true
run_check "Docker engine access" BLOCKED docker info || true
run_check "Docker Compose services" BLOCKED docker compose ps || true

JAVA_VERSION="$(java -version 2>&1 | sed -n '1s/.*version "\([^"]*\)".*/\1/p')"
JAVA_MAJOR="${JAVA_VERSION%%.*}"
if [ "$JAVA_MAJOR" = "1" ]; then
  JAVA_MAJOR="$(printf '%s' "$JAVA_VERSION" | cut -d. -f2)"
fi

if [ "$JAVA_MAJOR" = "21" ]; then
  run_check "Dependency resolution and compilation" mvn -B -DskipTests test-compile || true
  run_check "Offline Java suite" mvn -B -o test || true
else
  printf '\n## Dependency resolution and compilation\n\nResult: **BLOCKED** — Java 21 required; detected `%s`.\n' "${JAVA_VERSION:-unavailable}" >> "$REPORT"
  printf '\n## Offline Java suite\n\nResult: **BLOCKED** — Java 21 required; detected `%s`.\n' "${JAVA_VERSION:-unavailable}" >> "$REPORT"
fi

if docker info >/dev/null 2>&1; then
  run_check "Live API suite" mvn -B -Pintegration verify || true
  run_check "Development evaluation" mvn -B -Pevaluation verify || true
else
  printf '\n## Live API suite\n\nResult: **BLOCKED** — Docker engine unavailable.\n' >> "$REPORT"
  printf '\n## Development evaluation\n\nResult: **BLOCKED** — Docker engine unavailable.\n' >> "$REPORT"
fi

run_check "Phase 1.8 evaluation checks" python3 scripts/test_phase18_evaluation.py || true
run_check "Phase 1.7 metrics checks" python3 scripts/test_phase17_metrics.py || true
run_check "Runner shell syntax" bash -n scripts/verify-phase111.sh || true
run_check "Git whitespace validation" git diff --check || true

printf '\n## Release invariants\n\n- `bank_01`: retain `INCOMPLETE` until source count discrepancy is resolved.\n- `bank_02`: retain `UNKNOWN` until independent completeness evidence exists.\n- Security owner and assessment: external governance gates; this script does not assign an owner or perform the assessment.\n- Real-world bank corpus: external data gate; this script does not create or relabel evaluation data.\n' >> "$REPORT"

printf 'Verification evidence written to %s\n' "$REPORT"
