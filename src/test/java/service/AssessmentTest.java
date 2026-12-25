package service;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class AssessmentTest {
    private final Assessment assessment=new Assessment(TestData.settings(100,2,2),TestData.grounding());
    private List<Proposal> balances(String ending) {
        return List.of(new Proposal("beginningBalance","100.00","a"),
            new Proposal("endingBalance",ending,"b"),new Proposal("totalCredits","50.00","c"),
            new Proposal("totalDebits","10.00","d"));
    }
    private String validation(Assessment.Result result) {
        return (String)((List<Map<String,Object>>)result.trustAssessment().get("validations")).get(0).get("status");
    }
    @Test void bankReconcilesButStillRequiresReview() {
        var r=assessment.assess(Type.BANK_STATEMENT,new ModelClient.Reply("BANK_STATEMENT",balances("140.00")),TestData.source());
        assertInstanceOf(Bank.class,r.extractedDocument());
        assertEquals("PASS",validation(r));
        assertEquals("HUMAN_REVIEW",r.decision().get("action"));
        assertEquals(false,r.trustAssessment().get("acceptanceEligible"));
    }
    @Test void inconsistentBankBalanceFails() {
        var source=new Source(1,List.of(new Element("a",1,"Beginning balance 100.00"),
            new Element("b",1,"Ending balance 141.00"),new Element("c",1,"Total credits 50.00"),
            new Element("d",1,"Total debits 10.00")));
        var r=assessment.assess(Type.BANK_STATEMENT,new ModelClient.Reply("BANK_STATEMENT",balances("141.00")),source);
        assertEquals("FAIL",validation(r));
    }
    @Test void missingValuesRemainUnknown() {
        var r=assessment.assess(Type.BANK_STATEMENT,new ModelClient.Reply("BANK_STATEMENT",List.of()),new Source(1,List.of(new Element("x",1,"Bank Statement"))));
        assertEquals("UNKNOWN",validation(r));
        assertEquals(0.0,r.trustAssessment().get("overallScore"));
    }
    @Test void paystubDoesNotInventDeductionsOrReconciliation() {
        var r=assessment.assess(Type.PAYSTUB,new ModelClient.Reply("PAYSTUB",null),TestData.source());
        var pay=assertInstanceOf(Paystub.class,r.extractedDocument());
        assertNull(pay.netPay().value());
        assertTrue(pay.deductions().isEmpty());
        assertEquals("UNKNOWN",validation(r));
        assertEquals("HUMAN_REVIEW",r.decision().get("action"));
    }
    @Test void signalWeightsMatchConfiguration() {
        var r=assessment.assess(Type.PAYSTUB,new ModelClient.Reply("PAYSTUB",List.of()),TestData.source());
        var signals=(Map<?,?>)r.trustAssessment().get("signals");
        assertEquals(7,signals.size());
        int sum=signals.values().stream().mapToInt(v -> (Integer)((Map<?,?>)v).get("configuredWeight")).sum();
        assertEquals(100,sum);
        assertEquals("UNKNOWN",((Map<?,?>)signals.get("sourceQuality")).get("status"));
        assertEquals("UNKNOWN",((Map<?,?>)signals.get("collectionCompleteness")).get("status"));
        assertEquals(false,r.trustAssessment().get("acceptanceEligible"));
    }
}
