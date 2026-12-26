# OCR and layout robustness

A single authored synthetic paystub was evaluated in native form and as controlled variations. Raster variants were rendered using PDFBox at the listed DPI and embedded as JPEG images. Java image transforms applied rotation, shear, contrast reduction and JPEG quality changes. Native layout variants changed font size, row spacing, columns, borders, page size and page count.

Native accuracy was 3/3. Across all variants the field outcomes were {'CORRECT': 39, 'ABSTAINED': 3}. Each variant has three expected scalar fields.

| Variant | HTTP | Correct | Incorrect | Abstained |
|---|---:|---:|---:|---:|
| native | 200 | 3 | 0 | 0 |
| raster72 | 200 | 3 | 0 | 0 |
| raster150 | 200 | 3 | 0 | 0 |
| raster300 | 200 | 3 | 0 | 0 |
| jpeg20 | 200 | 3 | 0 | 0 |
| rotate90 | 422 | 0 | 0 | 3 |
| skew4 | 200 | 3 | 0 | 0 |
| lowcontrast | 200 | 3 | 0 | 0 |
| smallfont | 200 | 3 | 0 | 0 |
| tightrows | 200 | 3 | 0 | 0 |
| widecolumns | 200 | 3 | 0 | 0 |
| tableborders | 200 | 3 | 0 | 0 |
| smallpage | 200 | 3 | 0 | 0 |
| multipage | 200 | 3 | 0 | 0 |

A non-200 response is recorded as abstention for this probe, and also shown separately as a processing outcome. A single source cannot establish a reliable failure threshold. The test does not isolate OCR errors from classification or field association errors. No genuine scan or independent OCR transcription was available. See [raw scored results](layout-probe-results.json).

The rotated-page outcome reproduced three times with HTTP 422 and DOCUMENT_TYPE_UNDETERMINED. The preserved [rotated PDF](evidence/rotate90.pdf) is synthetic. This is a failing probe for that layout, with broader OCR robustness still UNKNOWN.
