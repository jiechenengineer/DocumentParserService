# Phase 1.22 execution

## Baseline

The isolated checkout is `DocumentParserService-phase-1.22` on branch `phase-1.22-validation`. Its Git HEAD is `0670b8cd5e17142f44ecd447e3674b831edf3dd9`. The Phase 1.21 implementation was never committed. The copied Java changes and test are identified by the file hashes in [baseline-manifest.json](baseline-manifest.json), rather than a nonexistent implementation commit. The Phase 1.21 checkout was not edited.

The manifest verifies 27 starter-pack PDF/JSON files, including the 18 files belonging to the eight verified labels, and 262 files across source, fixtures, datasets and historical evidence. The isolated clone preserves historical Phase 1.13–1.21 records copied from the baseline. They remain untracked relative to the older Git HEAD. See [environment output](logs/environment.txt).

## Execution

Java 21.0.13.1 and Maven 3.10.2 were selected explicitly. The local API ran from an immutable copy of the freshly built jar in a separate container on port 18082, with a second instance on 18083 for lifecycle tests. Both used the existing local Docling and Ollama services. The jar digest is recorded in the environment log. No existing application container was stopped or changed.

1. Verified baseline file hashes and staged fixture availability.
2. Ran `mvn -B -Pevaluation verify` against the isolated API.
3. Ran predeclared synthetic financial-field probes, single-instance and two-instance review checks, and controlled layout variations.
4. Replayed the previously exposed Payslips validation split as supplementary evidence. No newly locked independent corpus was supplied.
5. Rescored the verified starter-pack rows and checked historical file integrity.

The first full Maven invocation failed because rebuilding the jar in place disrupted the running local container. The container was restarted with an immutable jar copy and the complete suite was rerun. Both logs are retained. The first lifecycle retry harness run also failed while a host file removal was not yet visible in the container. The rerun waited for an observable read before retrying. Both results are preserved.

## Evidence boundaries

The starter-pack is development-exposed. The Payslips validation split was evaluated in Phase 1.7 and is not a fresh locked test set. Its expert annotations cover only a subset of fields, and the PDFs are rendered from text boxes rather than original scans. No independent bank corpus or authorized security sign-off was supplied. Synthetic probes do not replace independent validation.

The requested security assessment was not performed. Formal security findings and approval remain outstanding. Production remains NO-GO.

## Reproduction

Use Java 21 and the local Docling and Ollama services. The evaluation API must serve the immutable Phase 1.21 jar on port 18082. The two-instance check additionally needs a second copy on 18083 sharing the isolated diagnostic directory. The temporary instances used here were removed after testing.

The original local run used `phase121baseline-api:latest` as a Java 21 and Tesseract runtime with the newly built jar mounted read-only. No source or labels were sent to a remote model. The environment and jar digest are recorded in the log. Set `PARSER_DIAGNOSTICS_DIR` to the host side of the mounted directory when running Maven.

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
export PARSER_BASE_URL=http://127.0.0.1:18082
export PARSER_DIAGNOSTICS_DIR="$PWD/target/phase122-diagnostics"
python3 -B scripts/phase122_integrity.py verify
mvn -B -Pevaluation verify
python3 -B scripts/phase122_reference_score.py
```

The integrity script compares against the preserved Phase 1.21 checkout at the path recorded in the script. The reference scorer expects Maven's `target/evaluation-diagnostics` snapshots. For synthetic probes, first run the corresponding `freeze` command in a clean evaluation copy, then `run`. Existing prediction files prevent accidental overwrites. The Payslips replay likewise uses `scripts/phase122_payslips.py freeze` followed by `run`. The layout freeze uses the Java PDFBox classpath in the completed Surefire report. Archive existing evidence before running any command that writes reports.

```sh
python3 -B scripts/phase122_evaluation.py freeze
python3 -B scripts/phase122_evaluation.py run
python3 -B scripts/phase122_layout.py freeze
python3 -B scripts/phase122_layout.py run
python3 -B scripts/phase122_payslips.py freeze
python3 -B scripts/phase122_payslips.py run
python3 -B scripts/phase122_review_stress.py --store target/phase122-diagnostics --output /tmp/review-stress.json
python3 -B scripts/phase122_review_replicas.py --store target/phase122-diagnostics --output /tmp/review-replicas.json
```

The replica command exits 1 when it observes double acceptance. Functional probes and the supplementary replay retain predictions under `target/`, while the scored outputs and selected synthetic evidence are in this directory. The first literal deduction score and the initial Payslips scoring output are retained. The final deduction scorer applies explicit category aliases, and the final Payslips score separates failed requests from withheld fields. Neither adjustment changed the parser or source labels.
