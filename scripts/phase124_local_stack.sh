#!/usr/bin/env bash
# Disposable local verification stack. Does not manage shared Docling/Ollama.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${PHASE124_JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
export PATH="$JAVA_HOME/bin:$PATH"
export APP_VERSION=phase-1.24
export GIT_COMMIT="$(git rev-parse HEAD)-phase124-worktree"
export PARSER_DIAGNOSTICS_DIR="$PWD/target/phase124-store"
export REVIEW_JDBC_URL=jdbc:postgresql://localhost:15424/document_parser
export REVIEW_JDBC_USER="${USER}"
export DOCLING_URL=http://127.0.0.1:15001
export OLLAMA_URL=http://127.0.0.1:11434
export PARSER_OCR_EXECUTABLE="$PWD/target/verify-ocr"
test -x "$PARSER_OCR_EXECUTABLE"
pgctl="${PGCTL:-/opt/homebrew/opt/postgresql@17/bin/pg_ctl}"
pgdir="$PWD/target/phase124-pg/data"
logs="$PWD/target/phase124-processes"
test -f target/phase124-app.jar
test -d "$pgdir"
mkdir -p "$logs" "$PARSER_DIAGNOSTICS_DIR"
pids=()
cleanup() {
  for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
  for pid in "${pids[@]}"; do wait "$pid" 2>/dev/null || true; done
  "$pgctl" -D "$pgdir" -w stop >/dev/null 2>&1 || true
}
trap cleanup EXIT
trap 'exit 130' INT TERM
"$pgctl" -D "$pgdir" -l "$logs/postgres.log" -o "-p 15424 -k /private/tmp" -w start
for port in 18087 18088; do
  java -Xmx512m -jar target/phase124-app.jar --server.port="$port" >"$logs/app-$port.log" 2>&1 &
  pids+=("$!")
done
for port in 18087 18088; do
  for attempt in $(seq 1 90); do
    if curl -fsS "http://127.0.0.1:$port/actuator/health" >/dev/null; then break; fi
    sleep 1
  done
  curl -fsS "http://127.0.0.1:$port/actuator/health" >/dev/null
done
echo "Phase 1.24 local stack ready on 18087 and 18088"
wait
