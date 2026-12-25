package service;

import java.util.*;
import java.math.BigDecimal;
import java.time.LocalDate;

public final class Domain {
    private Domain() {}
    public enum Type { BANK_STATEMENT, PAYSTUB }
    public enum Status { EXTRACTED, MISSING, UNREADABLE, UNSUPPORTED }
    public enum Origin { EXPLICIT, NORMALIZED, DERIVED }
    public enum Action { ACCEPT, HUMAN_REVIEW, RETRY, REJECT }
    public record Box(double left, double top, double right, double bottom) {}
    public record Element(String id, int page, String text, Integer row, Integer column, Box box,Double confidence) {
        public Element(String id,int page,String text,Integer row,Integer column,Box box) {
            this(id,page,text,row,column,box,null);
        }
        public Element(String id,int page,String text) { this(id,page,text,null,null,null,null); }
    }
    public record Source(int pages, List<Element> elements, List<Element> collectionElements) {
        public Source(int pages,List<Element> elements) { this(pages,elements,elements); }
    }
    public record Proposal(String path, String value, String sourceId) {}
    public record Evidence(String sourceId, int page, String quote) {}
    public record OcrAssessment(String rawText, Object normalizedValue, String verification,
                                List<String> indicators, String referenceText, Integer page, String sourceId) {}
    public record Field<T>(T value, Status status, Origin origin, Evidence evidence,
                           Double trustScore, double grounding, OcrAssessment ocrAssessment) {
        public Field(T value,Status status,Origin origin,Evidence evidence,Double trustScore,double grounding) {
            this(value,status,origin,evidence,trustScore,grounding,null);
        }
    }
    public record Transaction(Field<LocalDate> transactionDate, Field<String> description,
                              Field<BigDecimal> amount, Field<String> direction) {}
    public record Collections(List<Transaction> transactions,
                              List<Map<String,Field<?>>> otherEarnings,
                              List<Map<String,Field<?>>> deductions,
                              List<Map<String,Field<?>>> employerContributions,
                              Map<String,Object> assessment) {}
    public record Bank(Field<String> accountHolderName, Field<String> institutionName,
                       Field<String> accountType, Field<String> currencyCode,
                       Field<LocalDate> startDate, Field<LocalDate> endDate,
                       Field<BigDecimal> beginningBalance, Field<BigDecimal> endingBalance,
                       Field<BigDecimal> totalCredits, Field<BigDecimal> totalDebits,
                       List<Transaction> transactions) {}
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
