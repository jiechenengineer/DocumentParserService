package service;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.*;
import java.math.BigDecimal;
import static service.Domain.*;

/** Combines grounded scalar fields, extracted collections, reconciliation checks, and the review decision. */
@Component
class Assessment {
    /** Scoring thresholds and reconciliation tolerance supplied by application configuration. */
    private final Settings settings;
    /** Validates model proposals against source evidence before a value enters the response. */
    private final Grounding grounding;
    /** Extracts repeated transaction and payroll line-item records from source layout. */
    private final CollectionExtractor collections;
    Assessment(Settings settings, Grounding g) { this(settings,g,new CollectionExtractor()); }
    @Autowired
    Assessment(Settings settings, Grounding g,CollectionExtractor collections) {
        this.settings=settings; this.grounding=g; this.collections=collections;
    }
    record Result(Object extractedDocument, Map<String,Object> trustAssessment, Map<String,Object> decision,
                  Map<String,Object> collectionAssessment) {}
    /** Builds a typed document result and trust assessment from a classified model reply. */
    Result assess(Type type, ModelClient.Reply reply, Source s) {
        return assess(type,reply,s,grounding);
    }
    /** Performs field grounding, collection extraction, reconciliation, and action selection. */
    Result assess(Type type, ModelClient.Reply reply, Source s, Grounding g) {
        var p=g.complete(type,reply.proposals(),s);
        var collectionResult=collections.extract(type,s);
        Object document;
        List<Field<?>> critical;
        boolean valid=false;
        boolean reconciliationAvailable=false;
        if (type==Type.BANK_STATEMENT) {
            var b=new Bank(g.string("accountHolderName",p,s),g.string("institutionName",p,s),
                g.string("accountType",p,s),g.string("currencyCode",p,s),g.date("startDate",p,s),
                g.date("endDate",p,s),g.money("beginningBalance",p,s),g.money("endingBalance",p,s),
                g.money("totalCredits",p,s),g.money("totalDebits",p,s),collectionResult.transactions());
            document=b;
            critical=List.of(b.accountHolderName(),b.institutionName(),b.currencyCode(),b.startDate(),
                b.endDate(),b.beginningBalance(),b.endingBalance());
            if (b.beginningBalance().value()!=null && b.endingBalance().value()!=null &&
                b.totalCredits().value()!=null && b.totalDebits().value()!=null)
            {
                reconciliationAvailable=true;
                valid=b.beginningBalance().value().add(b.totalCredits().value()).subtract(b.totalDebits().value())
                    .subtract(b.endingBalance().value()).abs().compareTo(settings.tolerance())<=0;
            }
        } else {
            var b=new Paystub(g.string("employerName",p,s),g.string("employerAddress",p,s),
                g.string("employeeName",p,s),g.string("currencyCode",p,s),g.date("startDate",p,s),
                g.date("endDate",p,s),g.date("payDate",p,s),g.string("payFrequency",p,s),
                g.money("grossEarnings",p,s),g.money("grossEarningsYtd",p,s),
                g.money("netPay",p,s),g.money("netPayYtd",p,s),collectionResult.earnings(),
                collectionResult.deductions(),collectionResult.contributions());
            document=b;
            critical=List.of(b.employerName(),b.employeeName(),b.currencyCode(),b.startDate(),
                b.endDate(),b.grossEarnings(),b.netPay());
            // Net pay cannot be reconciled without complete deduction components.
        }
        double grounding=critical.stream().mapToDouble(Field::grounding).average().orElse(0);
        var signals=new LinkedHashMap<String,Object>();
        String[] names={"sourceQuality","evidenceGrounding","extractionConfidence","documentValidity",
            "ambiguityResolution","crossFieldConsistency"};
        boolean consistencyAssessed=type==Type.BANK_STATEMENT && reconciliationAvailable;
        boolean consistent=consistencyAssessed && valid;
        // Unimplemented measurements remain UNKNOWN and prevent automatic acceptance.
        for(int i=0;i<names.length;i++) {
            boolean known=i==1 || (i==5 && consistencyAssessed);
            double signalScore=i==1?grounding:(i==5 && consistencyAssessed?(consistent?100:0):0);
            signals.put(names[i],Map.of("score",signalScore,"status",known?"ASSESSED":"UNKNOWN",
                "configuredWeight",settings.weights().get(i),"effectiveWeight",settings.weights().get(i),
                "mandatoryForAcceptance",true));
        }
        String collectionStatus=String.valueOf(collectionResult.assessment().get("status"));
        boolean collectionAssessed=Set.of("COMPLETE","INCOMPLETE","NOT_APPLICABLE").contains(collectionStatus);
        boolean collectionComplete=collectionStatus.equals("COMPLETE") || collectionStatus.equals("NOT_APPLICABLE");
        signals.put("collectionCompleteness",Map.of("score",collectionAssessed && collectionComplete?100:0,
            "status",collectionAssessed?"ASSESSED":"UNKNOWN","configuredWeight",0,
            "effectiveWeight",0,"mandatoryForAcceptance",true));
        double score=grounding*settings.weights().get(1)/100 +
            (consistencyAssessed?(consistent?settings.weights().get(5):0):0);
        var trust=new LinkedHashMap<String,Object>();
        trust.put("assessmentScope","EXTRACTION_RELIABILITY_ONLY");
        trust.put("limitations",List.of("DOCUMENT_AUTHENTICITY_NOT_VERIFIED","ELIGIBILITY_NOT_ASSESSED"));
        trust.put("overallScore",score); trust.put("applicableWeightCoverage",25+(consistencyAssessed?settings.weights().get(5):0));
        trust.put("acceptanceEligible",false); trust.put("scoringPolicyVersion","partial-1");
        trust.put("signals",signals); trust.put("fieldAssessments",critical);
        var validations=new ArrayList<Map<String,Object>>();
        validations.add(Map.of("rule","balanceOrNetReconciliation",
            "status",reconciliationAvailable ? (valid ? "PASS" : "FAIL") : "UNKNOWN"));
        validations.add(Map.of("rule","collectionCompleteness","status",collectionStatus,
            "details",collectionResult.assessment()));
        validations.add(type==Type.BANK_STATEMENT
            ? bankTransactionReconciliation((Bank)document,collectionResult,collectionStatus)
            : payrollReconciliation((Paystub)document,collectionResult,collectionStatus,s));
        if(type==Type.PAYSTUB) {
            Paystub pay=(Paystub)document;
            validations.add(lineItemReconciliation("earningsToGross",collectionResult.earnings(),pay.grossEarnings().value(),collectionStatus));
            validations.add(lineItemReconciliation("deductionsToReportedTotal",collectionResult.deductions(),
                payrollSummaryAmount(s,"total deductions"),collectionStatus));
            validations.add(lineItemReconciliation("employerContributionsToReportedTotal",collectionResult.contributions(),
                null,collectionStatus));
        }
        trust.put("validations",validations);
        trust.put("dataIntegrity",integrity(document,collectionResult,validations,valid));
        var decision=Map.<String,Object>of("action","HUMAN_REVIEW",
            "reasonCodes",List.of("ASSESSMENT_INCOMPLETE"),"affectedFields",List.of(),
            "explanation","Collection completeness and mandatory signals require review.",
            "nextStep","Review the source and extracted values.");
        return new Result(document,trust,decision,collectionResult.assessment());
    }

    private static Map<String,Object> integrity(Object document,CollectionExtractor.Result collections,
                                                List<Map<String,Object>> validations,boolean balanceValid) {
        boolean complete="COMPLETE".equals(collections.assessment().get("status"));
        var fields=new LinkedHashMap<String,Field<?>>();
        if(document instanceof Bank b) {
            fields.put("beginningBalance",b.beginningBalance()); fields.put("endingBalance",b.endingBalance());
            fields.put("totalCredits",b.totalCredits()); fields.put("totalDebits",b.totalDebits());
        } else if(document instanceof Paystub p) {
            fields.put("grossEarnings",p.grossEarnings()); fields.put("grossEarningsYtd",p.grossEarningsYtd());
            fields.put("netPay",p.netPay()); fields.put("netPayYtd",p.netPayYtd());
        }
        boolean payrollReconciled=validations.stream().anyMatch(v->"payrollGrossLessDeductionsEqualsNet".equals(v.get("rule"))
            && "PASS".equals(v.get("status"))) && validations.stream().anyMatch(v->"earningsToGross".equals(v.get("rule"))
            && "PASS".equals(v.get("status")));
        var values=new LinkedHashMap<String,Object>();
        fields.forEach((name,f)->{
            boolean supported=f.status()==Status.EXTRACTED && f.value()!=null && f.evidence()!=null && f.grounding()>0
                && f.ocrAssessment()!=null && "VERIFIED".equals(f.ocrAssessment().verification());
            boolean reconciled=document instanceof Bank ? complete && balanceValid : complete && payrollReconciled
                && (name.equals("grossEarnings") || name.equals("netPay"));
            values.put(name,Map.of("extractionStatus",f.status().name(),"verificationStatus",
                supported && reconciled?"VERIFIED":"UNVERIFIED"));
        });
        return Map.of("financialFields",values,"collectionVerification",complete?"VERIFIED":"UNVERIFIED",
            "collectionStatus",collections.assessment().get("status"),"scope","SOURCE_AND_RECONCILIATION");
    }

    private Map<String,Object> bankTransactionReconciliation(Bank bank,
            CollectionExtractor.Result collections,String completeness) {
        BigDecimal signed=BigDecimal.ZERO; int usable=0;
        for(Transaction row:collections.transactions()) {
            if(row.amount().value()==null || row.direction().value()==null) continue;
            BigDecimal amount=row.amount().value().abs();
            signed=signed.add("CREDIT".equals(row.direction().value())?amount:amount.negate()); usable++;
        }
        boolean complete="COMPLETE".equals(completeness);
        boolean sufficient=complete && usable==collections.transactions().size()
            && bank.beginningBalance().value()!=null && bank.endingBalance().value()!=null;
        BigDecimal delta=sufficient?bank.beginningBalance().value().add(signed).subtract(bank.endingBalance().value()):null;
        boolean matches=sufficient && delta.abs().compareTo(settings.tolerance())<=0;
        return Map.of("rule","transactionMovementReconciliation","status",!sufficient?"UNKNOWN":matches?"PASS":"FAIL",
            "details",Map.of("usableTransactionRows",usable,"signedTransactionTotal",signed,
                "beginningBalance",Objects.toString(bank.beginningBalance().value(),"UNKNOWN"),
                "endingBalance",Objects.toString(bank.endingBalance().value(),"UNKNOWN"),
                "collectionCompleteness",completeness,
                "delta",Objects.toString(delta,"UNKNOWN"),
                "reason",!sufficient?"Transaction collection and required balances are not verified complete":"Computed from complete signed transaction rows"));
    }

    private Map<String,Object> payrollReconciliation(Paystub paystub,
            CollectionExtractor.Result collections,String completeness,Source source) {
        BigDecimal deductionTotal=BigDecimal.ZERO; int rowsWithAmount=0;
        for(Map<String,Field<?>> item:collections.deductions()) {
            Object value=item.get("amount")==null?null:item.get("amount").value();
            if(value instanceof BigDecimal amount) { deductionTotal=deductionTotal.add(amount); rowsWithAmount++; }
        }
        BigDecimal reportedDeductions=payrollSummaryAmount(source,"total deductions");
        boolean sufficient=reportedDeductions!=null && paystub.grossEarnings().value()!=null && paystub.netPay().value()!=null;
        BigDecimal delta=sufficient?paystub.grossEarnings().value().subtract(reportedDeductions).subtract(paystub.netPay().value()):null;
        boolean matches=sufficient && delta.abs().compareTo(settings.tolerance())<=0;
        return Map.of("rule","payrollGrossLessDeductionsEqualsNet","status",!sufficient?"UNKNOWN":matches?"PASS":"FAIL",
            "details",Map.of("grossPay",Objects.toString(paystub.grossEarnings().value(),"UNKNOWN"),
                "netPay",Objects.toString(paystub.netPay().value(),"UNKNOWN"),
                "reportedDeductions",Objects.toString(reportedDeductions,"UNKNOWN"),
                "knownDeductionSum",deductionTotal,"deductionRowsWithAmounts",rowsWithAmount,
                "deductionRows",collections.deductions().size(),"collectionCompleteness",completeness,
                "delta",Objects.toString(delta,"UNKNOWN"),
                "reason",sufficient?"Compared independently labeled payroll summary amounts":"Required summary amounts are unavailable"));
    }
    private static BigDecimal payrollSummaryAmount(Source source,String label) {
        var rows=new HashMap<String,List<Element>>();
        for(Element e:source.elements()) if(e!=null && e.id()!=null && e.row()!=null && e.column()!=null
            && e.id().contains("/data/table_cells/")) {
            String table=e.id().substring(0,e.id().indexOf("/data/table_cells/"));
            rows.computeIfAbsent(table+":"+e.row(),k->new ArrayList<>()).add(e);
        }
        var values=new HashSet<BigDecimal>();
        for(var row:rows.values()) {
            Element name=row.stream().filter(e->e.text().trim().equalsIgnoreCase(label)).findFirst().orElse(null);
            if(name==null) continue;
            var amounts=row.stream().filter(e->e.column()>name.column() && e.text().trim().matches("\\$?\\s*[\\d,]+\\.\\d{2}"))
                .sorted(Comparator.comparing(Element::column)).toList();
            if(amounts.isEmpty()) continue;
            String prefix=name.id().substring(0,name.id().indexOf("/data/table_cells/"));
            int rowNumber=name.row();
            boolean currentHeader=source.elements().stream().anyMatch(e->e!=null && e.id()!=null && e.id().startsWith(prefix+"/data/table_cells/")
                && e.row()!=null && e.row()<rowNumber && Objects.equals(e.column(),amounts.get(0).column())
                && e.text().trim().matches("(?i)current|this period|current amount"));
            if(currentHeader) try { values.add(new BigDecimal(amounts.get(0).text().replace("$","").replace(",","").trim()).stripTrailingZeros()); }
                catch(NumberFormatException ignored) { }
        }
        return values.size()==1?values.iterator().next():null;
    }
    private Map<String,Object> lineItemReconciliation(String rule,List<Map<String,Field<?>>> rows,
            BigDecimal reported,String completeness) {
        BigDecimal sum=BigDecimal.ZERO; int count=0;
        for(var row:rows) if(row.get("amount")!=null && row.get("amount").value() instanceof BigDecimal amount) {
            sum=sum.add(amount); count++;
        }
        boolean sufficient=reported!=null && count>0 && count==rows.size();
        boolean matches=sufficient && sum.subtract(reported).abs().compareTo(settings.tolerance())<=0;
        String status=!sufficient?"UNKNOWN":matches?"PASS":"COMPLETE".equals(completeness)?"FAIL":"UNKNOWN";
        return Map.of("rule",rule,"status",status,"details",Map.of("knownRowSum",sum,
            "reportedTotal",Objects.toString(reported,"UNKNOWN"),"rowsWithAmount",count,
            "rowCount",rows.size(),"collectionCompleteness",completeness));
    }
}
