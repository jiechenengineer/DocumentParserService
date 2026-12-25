package service;

import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOnePointThreeTest {
    private Element cell(String table,int row,int col,String text) {
        return new Element("#/tables/"+table+"/data/table_cells/"+row+"_"+col,1,text,row,col,null);
    }
    @Test void bankRowsKeepDateDescriptionAmountDirectionAndEvidence() {
        Source source=new Source(1,List.of(cell("0",0,0,"Date"),cell("0",0,1,"Description"),
            cell("0",0,2,"Debits"),cell("0",0,3,"Credits"),cell("0",1,0,"10/17/2026"),
            cell("0",1,1,"POS Grocery"),cell("0",1,2,"12.34"),cell("0",2,0,"10/18/2026"),
            cell("0",2,1,"Payroll"),cell("0",2,3,"99.00")));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,source);
        assertEquals(2,result.transactions().size());
        assertEquals("DEBIT",result.transactions().get(0).direction().value());
        assertEquals("CREDIT",result.transactions().get(1).direction().value());
        assertEquals(0,new BigDecimal("12.34").compareTo(result.transactions().get(0).amount().value()));
        assertNotNull(result.transactions().get(0).amount().evidence().sourceId());
        assertEquals("UNKNOWN",result.assessment().get("status"));
        assertEquals("ROWS_EXTRACTED",result.assessment().get("extractionStatus"));
    }
    @Test void repeatedTableHeaderDoesNotBecomeDuplicateTransaction() {
        Source source=new Source(2,List.of(cell("0",0,0,"Date"),cell("0",0,1,"Description"),cell("0",0,2,"Amount"),
            cell("0",1,0,"2026-01-02"),cell("0",1,1,"Market"),cell("0",1,2,"12.00"),
            cell("0",2,0,"Date"),cell("0",2,1,"Description"),cell("0",2,2,"Amount"),
            cell("0",3,0,"2026-01-03"),cell("0",3,1,"Fuel"),cell("0",3,2,"8.00")));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,source);
        assertEquals(2,result.transactions().size());
        assertEquals("Fuel",result.transactions().get(1).description().value());
    }
    @Test void paystubRowsAreGroupedByExplicitTableSectionAndRetainEvidence() {
        Source source=new Source(1,List.of(cell("1",0,0,"Earnings"),cell("1",0,1,"This Period"),
            cell("1",0,2,"Year to Date"),cell("1",1,0,"Salary"),cell("1",1,1,"1000.00"),cell("1",1,2,"12000.00"),
            cell("1",2,0,"Taxes"),cell("1",3,0,"Description"),cell("1",3,1,"Amount"),cell("1",3,2,"YTD Amount"),
            cell("1",4,0,"Federal tax"),cell("1",4,1,"100.00"),cell("1",4,2,"1200.00")));
        var result=new CollectionExtractor().extract(Type.PAYSTUB,source);
        assertEquals(1,result.earnings().size());
        assertEquals(1,result.deductions().size());
        assertEquals("Federal tax",result.deductions().get(0).get("description").value());
        assertNotNull(result.deductions().get(0).get("amount").evidence());
    }
    @Test void unknownCollectionsStayUnknownAndDoNotImplyAcceptance() {
        var settings=TestData.settings(10,1,0);
        var result=new Assessment(settings,new Grounding()).assess(Type.BANK_STATEMENT,
            new ModelClient.Reply("BANK_STATEMENT",List.of()),new Source(1,List.of(new Element("#/texts/0",1,"statement"))));
        assertEquals("UNKNOWN",result.collectionAssessment().get("status"));
        assertEquals("UNKNOWN",((Map<?,?>)result.trustAssessment().get("signals") instanceof Map<?,?> signals
            ? ((Map<?,?>)signals.get("collectionCompleteness")).get("status") : "BAD"));
        assertEquals(false,result.trustAssessment().get("acceptanceEligible"));
        assertEquals("HUMAN_REVIEW",result.decision().get("action"));
        assertEquals(25,result.trustAssessment().get("applicableWeightCoverage"));
        var validations=(List<Map<String,Object>>)result.trustAssessment().get("validations");
        assertEquals("UNKNOWN",validations.get(2).get("status"));
    }
    @Test void explicitPeriodPairAndFrequencyLabelsRecoverOnlyTheirLabeledValues() {
        Element period=new Element("#/texts/0",1,
            "Pay Period: 2026-05-31 2026-06-14 date: 2026-06-19 Frequency: semi-monthly");
        Source source=new Source(1,List.of(period));
        Grounding grounding=new Grounding();
        List<Proposal> recovered=grounding.complete(Type.PAYSTUB,List.of(),source);
        assertEquals("2026-05-31",grounding.date("startDate",recovered,source).value().toString());
        assertEquals("2026-06-14",grounding.date("endDate",recovered,source).value().toString());
        assertEquals("2026-06-19",grounding.date("payDate",recovered,source).value().toString());
        assertEquals("semi-monthly",grounding.string("payFrequency",recovered,source).value());
        Source unlabeled=new Source(1,List.of(new Element("#/texts/0",1,"2026-05-31 2026-06-14")));
        assertTrue(EvidenceSupport.recoverAll("startDate",unlabeled).isEmpty());
    }
}
