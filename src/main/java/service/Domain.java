package service;

import java.util.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Canonical immutable values shared across extraction, evidence, assessment, and API mapping. */
public final class Domain {
    private Domain() {}
    /** Supported financial document schemas. */
    public enum Type { BANK_STATEMENT, PAYSTUB }
    /** Result of assessing one scalar or collection field. */
    public enum Status { EXTRACTED, MISSING, UNREADABLE, UNSUPPORTED }
    /** How an extracted field value relates to its printed representation. */
    public enum Origin { EXPLICIT, NORMALIZED, DERIVED }
    /** Recommended next action for a completed processing result. */
    public enum Action { ACCEPT, HUMAN_REVIEW, RETRY, REJECT }
    /** Page-space rectangle used for layout-aware evidence association.
     * @param left left edge in PDF page coordinates
     * @param top top edge in PDF page coordinates
     * @param right right edge in PDF page coordinates
     * @param bottom bottom edge in PDF page coordinates
     */
    public record Box(double left, double top, double right, double bottom) {}
    /** One Docling/OCR source element with a stable reference and optional layout metadata.
     * @param id source identifier used by evidence references
     * @param page one-based source page number
     * @param text source text as returned by Docling or OCR
     * @param row table row index when available
     * @param column table column index when available
     * @param box page-space bounding box when available
     * @param confidence OCR confidence when the element came from local OCR
     */
    public record Element(String id, int page, String text, Integer row, Integer column, Box box,Double confidence) {
        public Element(String id,int page,String text,Integer row,Integer column,Box box) {
            this(id,page,text,row,column,box,null);
        }
        public Element(String id,int page,String text) { this(id,page,text,null,null,null,null); }
    }
    /** Document-level source view; collection elements may include additional OCR evidence.
     * @param pages total pages in the PDF
     * @param elements canonical Docling elements used for classification and scalar grounding
     * @param collectionElements source elements available to repeated-row discovery
     */
    public record Source(int pages, List<Element> elements, List<Element> collectionElements) {
        public Source(int pages,List<Element> elements) { this(pages,elements,elements); }
    }
    /** Untrusted model suggestion that must be grounded before use.
     * @param path schema field path
     * @param value proposed value in model text form
     * @param sourceId identifier of the source element claimed to support the proposal
     */
    public record Proposal(String path, String value, String sourceId) {}
    /** Source quote and page retained for a grounded field value.
     * @param sourceId canonical source element identifier
     * @param page one-based page number
     * @param quote source text supporting the mapped value
     */
    public record Evidence(String sourceId, int page, String quote) {}
    /** Raw and normalized numeric reading plus independent OCR verification diagnostics.
     * @param rawText source OCR spelling retained without repair
     * @param normalizedValue parsed numeric representation, when available
     * @param verification result of independent numeric corroboration
     * @param indicators machine-readable uncertainty or mismatch indicators
     * @param referenceText comparison reading from the PDF/image source
     * @param page one-based evidence page, when known
     * @param sourceId source element referenced for the proposed reading
     */
    public record OcrAssessment(String rawText, Object normalizedValue, String verification,
                                List<String> indicators, String referenceText, Integer page, String sourceId) {}
    /** A scalar value together with status, provenance, confidence, and optional OCR diagnostics.
     * @param value mapped value; null unless extraction status permits a verified value
     * @param status extraction result state
     * @param origin relationship between the mapped value and source representation
     * @param evidence supporting source reference, page, and quote
     * @param trustScore field-level trust estimate when available
     * @param grounding evidence-grounding score
     * @param ocrAssessment raw/normalized OCR comparison when numeric verification applies
     */
    public record Field<T>(T value, Status status, Origin origin, Evidence evidence,
                           Double trustScore, double grounding, OcrAssessment ocrAssessment) {
        public Field(T value,Status status,Origin origin,Evidence evidence,Double trustScore,double grounding) {
            this(value,status,origin,evidence,trustScore,grounding,null);
        }
    }
    /** One bank statement transaction with independently evidenced attributes.
     * @param transactionDate grounded posting or transaction date
     * @param description grounded transaction narrative
     * @param amount grounded amount; direction is stored separately
     * @param direction debit/credit classification when supported by layout or source labels
     */
    public record Transaction(Field<LocalDate> transactionDate, Field<String> description,
                              Field<BigDecimal> amount, Field<String> direction) {}
    /** Repeated document-specific rows and their independent collection assessment.
     * @param transactions bank transaction rows
     * @param otherEarnings paystub earnings rows beyond gross summary fields
     * @param deductions paystub deduction rows
     * @param employerContributions employer contribution rows where present
     * @param assessment completeness and reconciliation diagnostics
     */
    public record Collections(List<Transaction> transactions,
                              List<Map<String,Field<?>>> otherEarnings,
                              List<Map<String,Field<?>>> deductions,
                              List<Map<String,Field<?>>> employerContributions,
                              Map<String,Object> assessment) {}
    /** Typed bank statement response model.
     * @param accountHolderName named account holder
     * @param institutionName financial institution
     * @param accountType account product type
     * @param currencyCode currency code printed or reliably normalized from the statement
     * @param startDate statement-period start
     * @param endDate statement-period end
     * @param beginningBalance balance at the start of the statement period
     * @param endingBalance balance at the end of the statement period
     * @param totalCredits statement credit total
     * @param totalDebits statement debit total
     * @param transactions extracted transaction rows
     */
    public record Bank(Field<String> accountHolderName, Field<String> institutionName,
                       Field<String> accountType, Field<String> currencyCode,
                       Field<LocalDate> startDate, Field<LocalDate> endDate,
                       Field<BigDecimal> beginningBalance, Field<BigDecimal> endingBalance,
                       Field<BigDecimal> totalCredits, Field<BigDecimal> totalDebits,
                       List<Transaction> transactions) {}
    /** Typed paystub response model, including repeated earnings and deduction rows.
     * @param employerName employer name when semantically associated with its label
     * @param employerAddress employer mailing address
     * @param employeeName employee name when semantically associated with its label
     * @param currencyCode paystub currency
     * @param startDate pay period start
     * @param endDate pay period end
     * @param payDate payment date
     * @param payFrequency stated payroll frequency
     * @param grossEarnings current-period gross earnings
     * @param grossEarningsYtd year-to-date gross earnings
     * @param netPay current-period take-home pay
     * @param netPayYtd year-to-date net pay
     * @param otherEarnings detailed non-summary earning rows
     * @param deductions detailed deduction rows
     * @param employerContributions employer-paid contribution rows
     */
    public record Paystub(Field<String> employerName, Field<String> employerAddress,
                          Field<String> employeeName, Field<String> currencyCode,
                          Field<LocalDate> startDate, Field<LocalDate> endDate,
                          Field<LocalDate> payDate, Field<String> payFrequency,
                          Field<BigDecimal> grossEarnings, Field<BigDecimal> grossEarningsYtd,
                          Field<BigDecimal> netPay, Field<BigDecimal> netPayYtd,
                          List<Map<String,Field<?>>> otherEarnings,
                          List<Map<String,Field<?>>> deductions,
                          List<Map<String,Field<?>>> employerContributions) {}
}
