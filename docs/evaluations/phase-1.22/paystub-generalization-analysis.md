# Paystub generalization

Independent locked evaluation is **BLOCKED**. No previously unseen authorized corpus with independently prepared labels was supplied.

A supplementary replay used 30 derived PDFs from 11 customer groups in the previously evaluated Payslips validation split. The upstream annotations are expert labels, but there was no local independent second review. These are rendered text layouts, not original scans. Employer and template identities are unavailable, so customer groups are not a verified employer or layout breakdown.

The mapped fields yielded 6/89 correct, 0 incorrect accepted and 80 withheld on completed requests and 3 on failed requests. Accuracy was 6.74%, coverage 6.74%, and precision 100.00%. The field-level Wilson interval is [0.03126138505292394, 0.1393677608256297]. It ignores within-document and customer correlation.

[Per-document, field and customer-group results](payslip-validation-results.json) cover pay dates, period dates, gross and net where uniquely annotated. Unannotated or conflicting source spans are excluded by the existing conversion and cannot be scored as correct abstentions. Employer names and addresses, frequency, YTD, taxes, deductions and scanned-document accuracy were not measured on this corpus. The split was evaluated in Phase 1.7 and cannot establish fresh generalization or production accuracy.

The replay classified 27/30 PDFs as PAYSTUB and returned 422 for three. Of the 89 eligible fields, 80 were withheld on completed requests and three were on failed requests. Gross pay matched 2/19 and net pay 4/25. Start date matched 0/8, end date 0/18 and pay date 0/19. Only four documents had any correct extracted field. These results warrant investigation of the derived-input and parser pipeline before drawing conclusions about original payroll documents.
