# Verification record 20261226T032603Z

Final serial run used Java 21.0.13.1, Maven 3.10.2, PostgreSQL 17,
Docling v1.0.0 and qwen2.5:1.5b. The local API was built from the final
Phase 1.23 sources. The temporary services were stopped after verification.

- `mvn -B -o -Dmaven.repo.local=/private/tmp/phase1-m2 -Pevaluation verify` — PASS, exit 0.
- `mvn -B -o -Dmaven.repo.local=/private/tmp/phase1-m2 -Pintegration verify` — PASS, exit 0.
- `scripts/phase123_payslips.py` — PASS, exit 0, 29/89 eligible fields correct.
- `scripts/phase123_probes.py --set negative` — PASS, exit 0, 17 correct and 4 correct abstentions.
- `scripts/phase123_probes.py --set layout` — PASS, exit 0, 39 correct and 3 withheld.
- `scripts/phase123_concurrency.py --trials 1000` — PASS, exit 0, two separate processes.
- `scripts/phase123_recovery.py` — PASS, rollback, replay and restart checks.
- `scripts/phase123_integrity.py` — PASS, 360/360.
- `git diff --check` — PASS.

See [final verification](verification-final.md) for limitations and links to
complete logs. Earlier failed and interrupted attempts are preserved separately.
Production remains NO-GO.
