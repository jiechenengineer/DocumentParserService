# OCR and layout regression

The 14 preserved synthetic layout PDFs were replayed against the final build.
They cover native text, 72/150/300 DPI rasterization, JPEG compression,
90-degree rotation, skew, low contrast, small font, tight rows, wide columns,
table borders, small page and multiple pages.

The final result was 39 correct field values and three withheld on the rotated
case, matching Phase 1.22. The rotated document returned HTTP 422. The
documented contract does not promise arbitrary rotation support. Controlled
rejection is acceptable for this authored case.

The date changes accept strictly parsed month-name dates and unambiguous
day-first slash dates. A split pay-period pair needs an explicit label and
aligned dates. Different numeric components that are both at most 12 are
ambiguous and are withheld. The [unscored date audit](unscored-date-audit.json)
records why this rule was added.

[Layout results](layout-probe-results.json) record every field. Uneven
illumination and systematic OCR character substitutions were not separately
measured. Existing numeric disagreement tests do not establish broad OCR
robustness. These variants derive from one authored source and do not
represent a general real-scan accuracy estimate.
