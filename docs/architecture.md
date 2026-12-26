# Architecture and design decisions

## System view

```mermaid
flowchart LR
  U[Client uploads one PDF] --> I[DocumentController: validate and bound request]
  I --> D[Docling: text, tables, layout]
  D --> O[Page OCR fallback where needed]
  O --> C[Document classification and schema selection]
  C --> M[Ollama: propose typed scalar fields]
  M --> G[Deterministic grounding and association]
  G --> V[Field, collection, and reconciliation checks]
  V --> R[Assessment and HUMAN_REVIEW decision]
  R --> A[JSON response]
  I -. request diagnostics and original PDF .-> S[Local diagnostic store]
  A --> H[Review API]
  H --> P[PostgreSQL review history]
  H --> S
```

## Request path

1. `DocumentController` accepts one multipart PDF, checks the PDF signature,
   parseability, encryption and page limit, and applies a bounded admission
   semaphore.
2. `DoclingClient` calls the Docling service. Its canonical text/table elements
   retain source IDs and page/layout data. `PageOcr` supplies a local OCR fallback
   for degraded or omitted source content when configured and available.
3. `DocumentClassifier` uses document indicators to select the bank or paystub
   schema. A caller-supplied type is checked against the detected type.
4. `ModelClient` asks local Ollama for extraction proposals. Provider output is
   treated as untrusted and cannot determine evidence validity or the response
   action.
5. `Grounding`, `EvidenceSupport`, `NumericVerifier`, `CollectionExtractor`,
   and `CollectionIntegrity` validate cited source IDs, labels, candidate/value
   association, numeric corroboration, row structure and available collection
   evidence. Conflicts remain withheld rather than being guessed.
6. `Assessment` calculates the current trust signals and `DocumentController`
   returns the extraction, evidence and next action. In this prototype the
   development documents route to `HUMAN_REVIEW`.

## Review path

The machine response is preserved. Review decisions and lifecycle events are
appended as separate PostgreSQL rows, serialized by a per-document revision
lock. `Idempotency-Key` permits safe replay and `If-Match` prevents stale
revision writes. `ReviewController` exposes the review history and the stored
original PDF/page for local inspection.

## Key decisions and trade-offs

- **Docling plus local Ollama:** Docling handles document conversion, while
  Ollama proposes structured values. Keeping deterministic verification in
  Java limits the model's authority. The default model is small and practical
  for a laptop, with lower recall and layout coverage than a larger specialized
  deployment.
- **Evidence-first values:** extracted values retain source IDs, pages and
  excerpts. Ambiguous date order, conflicting candidates and OCR disagreement
  are withheld or routed to review.
- **Conservative completeness:** a set of extracted rows is not automatically
  complete. `bank_01` is `INCOMPLETE`, `bank_02` is `UNKNOWN`; do not promote
  those statuses based only on row count.
- **Synchronous API with bounded concurrency:** this keeps the prototype easy
  to run. Large batches and long-lived jobs are not supported.
- **Local diagnostics and review persistence:** snapshots and uploaded PDFs
  are stored in the configured diagnostic directory so reviewers can inspect
  evidence. Review history is stored in PostgreSQL. These stores need local
  access controls and an explicit retention/deletion plan before use with
  sensitive real documents.

## Boundaries

Supported input is one PDF per request. Supported document types are bank
statements and paystubs. The service does not determine authenticity, fraud,
eligibility or application outcomes. It has no end-user authentication or
review UI. The sample stack binds host ports to loopback; do not expose it on a
shared network. See [API examples](api-examples.md) and the [README](../README.md)
for setup and usage.
