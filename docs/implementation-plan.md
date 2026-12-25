# Implementation plan

The current implementation is an initial vertical slice. It uses PDFBox for PDF inspection, Docling for conversion and an Ollama local chat adapter for proposals. Grounding checks quoted text against canonical elements. The service conservatively returns HUMAN_REVIEW while mandatory assessments are incomplete.

Next steps: preserve table structure and row ownership; extract and assess collections; implement field association and all scoring rubrics, validation and decision precedence; add dependency readiness, deadline propagation, retry policy and chunking; implement annotated evaluation and verify the full stack. No holdout has been supplied.

The model is not authorized to determine scores or decisions. Source text is sent to the configured model endpoint. The configured Ollama endpoint receives document text and element IDs. Run Ollama on the local host to keep inference local.
