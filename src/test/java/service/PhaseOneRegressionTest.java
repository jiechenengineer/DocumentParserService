package service;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOneRegressionTest {
    private final Grounding grounding=TestData.grounding();
    private final DocumentClassifier classifier=new DocumentClassifier();

    private Source source(String... texts) {
        List<Element> elements=new ArrayList<>();
        for(int i=0;i<texts.length;i++) elements.add(new Element("#/texts/"+i,1,texts[i]));
        return new Source(1,elements);
    }
    private Field<?> amount(String value,String id,Source s) {
        return grounding.money("grossEarnings",List.of(new Proposal("grossEarnings",value,id)),s);
    }
    @Test void correctValueWithValidSource() {
        var f=amount("123.45","#/texts/0",source("Gross Pay: 123.45"));
        assertEquals(Status.EXTRACTED,f.status());
        assertEquals(new Evidence("#/texts/0",1,"Gross Pay: 123.45"),f.evidence());
    }
    @Test void fabricatedIdCannotExtractEvenWhenValueExists() {
        assertEquals(Status.UNSUPPORTED,amount("123.45","#/texts/999",source("Gross Pay: 123.45")).status());
    }
    @Test void wrongValueAtValidIdIsRejected() {
        assertEquals(Status.UNSUPPORTED,amount("999.00","#/texts/0",source("Gross Pay: 123.45")).status());
    }
    @Test void sameValueWrongMeaningIsRejected() {
        assertEquals(Status.UNSUPPORTED,amount("123.45","#/texts/0",source("Net Pay: 123.45")).status());
        assertEquals(Status.UNSUPPORTED,amount("123.45","#/texts/0",source("Gross Pay YTD: 123.45")).status());
    }
    @Test void adjacentLabelMustSharePageAndTable() {
        var s=new Source(2,List.of(new Element("#/tables/0/data/table_cells/0",1,"Gross Pay",0,0,null),
            new Element("#/tables/0/data/table_cells/1",1,"123.45",0,1,null)));
        assertEquals(Status.EXTRACTED,amount("123.45",s.elements().get(1).id(),s).status());
        var wrong=new Source(2,List.of(s.elements().get(0),
            new Element("#/tables/1/data/table_cells/1",1,"123.45")));
        assertEquals(Status.UNSUPPORTED,amount("123.45",wrong.elements().get(1).id(),wrong).status());
        var page=new Source(2,List.of(new Element("#/texts/0",1,"Gross Pay"),
            new Element("#/texts/1",2,"123.45")));
        assertEquals(Status.UNSUPPORTED,amount("123.45","#/texts/1",page).status());
    }
    @Test void recoversOnlyOmittedUnambiguousPrintedFields() {
        var s=source("Gross Pay: 123.45");
        var completed=grounding.complete(Type.PAYSTUB,List.of(),s);
        assertEquals(Status.EXTRACTED,grounding.money("grossEarnings",completed,s).status());
        var invalid=grounding.complete(Type.PAYSTUB,List.of(
            new Proposal("grossEarnings","123.45","fabricated")),s);
        assertEquals(Status.UNSUPPORTED,grounding.money("grossEarnings",invalid,s).status());
        var conflicting=source("Gross Pay: 123.45","Gross Pay: 999.00");
        var candidates=grounding.complete(Type.PAYSTUB,List.of(),conflicting);
        assertEquals(Status.UNSUPPORTED,grounding.money("grossEarnings",candidates,conflicting).status());
        assertEquals(2,grounding.diagnostics().get("grossEarnings").candidates().size());
    }
    @Test void bankAndPaystubIndicators() {
        assertEquals(Type.BANK_STATEMENT,classifier.classify(source("Checking Account Statement","Deposits")).type());
        assertEquals(Type.PAYSTUB,classifier.classify(source("Earnings Statement","Gross Pay","Pay Date")).type());
    }
    @Test void paystub01LowQualityDoesNotGuess() {
        // The development OCR for paystub_01 contained only isolated symbols and digits.
        var c=classifier.classify(source("Jm","1","6","|","8","1 1 1"));
        assertEquals(DocumentClassifier.Outcome.AMBIGUOUS,c.outcome());
        assertNull(c.type());
    }
    @Test void paystub05And06RemainPaystubsDespiteBankOrSparseFields() {
        var p05=source("Acme Corp","Pay to the order of:","Payroll check number:",
            "Bangor Savings Bank","Statement Earnings","Pay Period: 2026-05-31");
        var p06=source("Northeast Grocers Inc","EARNINGS STATEMENT This is not a check",
            "Employee","Linda Doe","Gross Pay","Pay Period","Pay Date");
        assertEquals(Type.PAYSTUB,classifier.classify(p05).type());
        assertEquals(Type.PAYSTUB,classifier.classify(p06).type());
        for(String wrong:List.of("BANK_STATEMENT","OTHER")) {
            assertFalse(classifier.compatible(Type.PAYSTUB,new ModelClient.Reply(wrong,List.of())));
        }
    }
    @Test void incompatibleFieldsCannotBeDiscarded() {
        assertFalse(classifier.compatible(Type.PAYSTUB,new ModelClient.Reply("PAYSTUB",
            List.of(new Proposal("endingBalance","100","#/texts/0")))));
        assertFalse(classifier.compatible(Type.BANK_STATEMENT,new ModelClient.Reply("BANK_STATEMENT",
            List.of(new Proposal("netPay","100","#/texts/0")))));
    }
    @Test void conflictingAndAmbiguousIndicatorsRequireReview() {
        assertEquals(DocumentClassifier.Outcome.AMBIGUOUS,
            classifier.classify(source("Bank Statement","Paystub")).outcome());
        assertEquals(DocumentClassifier.Outcome.AMBIGUOUS,
            classifier.classify(source("Statement","Date","100.00")).outcome());
        assertEquals(DocumentClassifier.Outcome.OTHER,
            classifier.classify(source("Invoice")).outcome());
    }
}
