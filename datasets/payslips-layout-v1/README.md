# Payslips layout evaluation data

This is an auxiliary corpus of anonymized payslip text and layout annotations from
[the Payslips project](https://github.com/buthaya/payslips), revision
ec64d17fa94d876b1834760594340a058dac5106. The upstream MIT license is included.
The upstream project credits Benno Uthayasooriyar, Antoine Ly, Franck Vermet and
Caio Corro, [Training LayoutLM from Scratch for Efficient Named-Entity Recognition
in the Insurance Domain](https://aclanthology.org/2025.finnlp-1.9/).

The compressed JSONL files contain original annotations and source identifiers.
The upstream test split is reserved for final evaluation. The upstream training
split is partitioned by customer group using a deterministic hash for validation.
The manifest records counts and file hashes. The upstream customer groups do not
overlap across these splits. Template identifiers are unavailable, so template
independence cannot be established.

The source contains text and layout, without original page images. The rendering
script produces approximate PDFs from the original word boxes. These are derived
inputs and cannot measure performance on original scans. Source entity labels
cover a subset of payroll scalar fields. The conversion drops ambiguous dates and
unparseable or conflicting values from scored labels and records no transaction
ground truth. No bank statements or independently reviewed transaction boundaries
are available in this corpus. It does not satisfy the real bank holdout gate.

The application container does not include this directory. Evaluation scripts read
labels outside the application and send only rendered PDFs to the parser. The
upstream annotations are expert annotations; no additional local second review
or adjudication has been performed.

Recreate the files from an upstream checkout at the pinned revision:

    python3 scripts/prepare_payslips_phase17.py /path/to/payslips

Render development or validation inputs:

    python3 scripts/render_payslips_phase17.py --split validation

The final split requires an explicit --allow-final flag and does not permit a
sample limit. Evaluate it after freezing the implementation and evaluation rules.
