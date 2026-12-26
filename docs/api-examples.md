# API examples

Base URL in the local Compose setup: `http://127.0.0.1:8080`.

## Parse a bank statement or paystub

The `documentType` part is optional. Omitting it asks the service to classify
the document. Supplying a type does not override contradictory document
evidence.

```bash
curl -i -F 'file=@starter-pack/pdf/bank_04.pdf' \
  -F 'documentType=BANK_STATEMENT' \
  http://127.0.0.1:8080/api/v1/documents/parse

curl -i -F 'file=@starter-pack/pdf/paystub_04.pdf' \
  -F 'documentType=PAYSTUB' \
  http://127.0.0.1:8080/api/v1/documents/parse
```

A completed request returns HTTP 200, a `documentId`, the typed
`extractedDocument`, `trustAssessment`, `decision`, and `processingMetadata`.
Each field includes `value`, `status`, `origin`, `evidence`, `trustScore`, and
`grounding`; an OCR-checked value may also include `ocrAssessment`. A null
public `value` with a non-`EXTRACTED` status means the service did not verify a
usable value. A completed response can still require human review. The exact
field objects are document-dependent; see the OpenAPI schema rather than
relying on a fixed sample value.

## Request outcomes

| Status | Meaning |
| --- | --- |
| `200` | Processing completed. Read `decision.action` and evidence; do not treat HTTP success as automatic acceptance. |
| `400` | Missing/invalid multipart parameter or request header. |
| `409` | Idempotency conflict or stale review revision. |
| `413` | Configured page or request limit exceeded. |
| `415` | Input is not a PDF. |
| `422` | Invalid/encrypted PDF, unusable source, unsupported/undetermined type, or schema mismatch. |
| `503` | Capacity or processing dependency unavailable; no completed decision is returned. |

## Idempotent parse and job status

For a client retry, provide a UUID idempotency key. Reusing the key with the
same file and type replays the existing result; using it for different input
returns HTTP 409.

```bash
curl -i \
  -H 'Idempotency-Key: 6bb4697c-ea2f-4c01-86b6-8d20650b0001' \
  -F 'file=@starter-pack/pdf/bank_04.pdf' \
  -F 'documentType=BANK_STATEMENT' \
  http://127.0.0.1:8080/api/v1/documents/parse

curl -i \
  http://127.0.0.1:8080/api/v1/jobs/6bb4697c-ea2f-4c01-86b6-8d20650b0001
```

## Inspect a completed review

Use the `documentId` from a successful parse:

```bash
DOC_ID='paste-document-id-here'
curl -i "http://127.0.0.1:8080/api/v1/documents/$DOC_ID/review"
curl -i "http://127.0.0.1:8080/api/v1/documents/$DOC_ID/review/original" -o original.pdf
curl -i "http://127.0.0.1:8080/api/v1/documents/$DOC_ID/review/pages/1" -o page-1.png
```

Review decision submissions require a new UUID `Idempotency-Key` and the
current numeric `If-Match` revision returned by the review endpoint. For
example, add a reviewer note that a field is missing:

```bash
curl -i -X POST \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: b9e24046-2c36-4af1-8ad7-87f8140cb001' \
  -H 'If-Match: 0' \
  -d '{"decision":"MISSING","path":"accountHolderName","reviewer":"local-demo"}' \
  "http://127.0.0.1:8080/api/v1/documents/$DOC_ID/review"
```

The lifecycle endpoint requires `START` before `APPROVE`, `CORRECT` or
`REJECT`. Use the revision returned by each successful event as the next
`If-Match` value. `CORRECT` requires a corresponding correction decision, and
`REOPEN` is available only after a terminal review state. These endpoints
record review history; they do not change the original machine extraction.

## Health and API contract

```bash
curl -i http://127.0.0.1:8080/actuator/health
curl -fsS http://127.0.0.1:8080/openapi.yaml
```

The OpenAPI document is served from `src/main/resources/static/openapi.yaml`.
