# Phase 1.18 environment readiness

Timestamp: 2026-12-25T23:40:47Z UTC.

## Readiness checks

| Requirement | Result | Evidence |
|---|---|---|
| Exact frozen commit | PASS | Detached evaluation worktree HEAD is `0670b8cd5e17142f44ecd447e3674b831edf3dd9`. |
| Current checkout preserved | PASS | Original branch `main` stayed at `c0f44ce712f6caaa1b5ad9fee2f58060d8405d33`; its pre-existing untracked Phase 1.17 audit files were preserved. |
| Java source/test diff empty | PASS | Frozen worktree had no tracked Java production or test diffs. |
| Java 21 active | PASS | Explicit `JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home`; Java 21.0.13.1. `.java-version` is `21` and `pom.xml` sets `<java.version>21</java.version>`. |
| Maven uses Java 21 | PASS | `mvn -version` reported Java 21.0.13.1. |
| Docker available | PASS | OrbStack Docker Engine 29.8.2 and Compose v5.5.0 responded with approval-scoped Docker access. |
| Ollama available | PASS | Local Ollama reported `qwen2.5:1.5b`. |
| Frozen API health | PASS | Actuator returned `{"status":"UP","groups":["liveness","readiness"]}`. |
| Eight source PDF/JSON fingerprints | PASS | Every selected source PDF and label matched the recorded SHA-256 values. |

## Docker layout

The standard Compose attempt built the frozen API image but could not bind Docling at `127.0.0.1:5001`; the existing `documentparserservice-docling-1` already owns that port. The existing API also occupies port 8080. I left those containers running and untouched. A temporary Compose override outside the repository started the frozen API on `127.0.0.1:8081`, pointing it to the existing Docling and local Ollama services. No project Compose file or parser code was edited.

Docker access initially failed in the sandbox. I requested approval-scoped access for Docker commands; the reviewer granted it. No socket permissions were changed and no restriction was bypassed.

## Dataset staging

The frozen commit does not track `starter-pack/`. I created a separate temporary evaluation worktree and copied the eight verified labels and their exact PDF inputs into it. The label directory contained only `bank_03`–`bank_06` and `paystub_03`–`paystub_06`. I also copied `paystub_02.png` solely because an offline unit test asserts that this file exists; it was not in the evaluation label set or submitted to the parser. Four partial labels remained excluded.
