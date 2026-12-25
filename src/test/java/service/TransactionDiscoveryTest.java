package service;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class TransactionDiscoveryTest {
    private static Element line(int page,int id,String text,double x,double y,double right) {
        return new Element("#/local_ocr/"+page+"/"+id,page,text,null,null,new Box(x,y,right,y+10),96.0);
    }
    private static Source source(Element... lines) { return new Source(2,List.of(lines)); }
    private static List<Transaction> extract(Source source) {
        return new CollectionExtractor().extract(Type.BANK_STATEMENT,source).transactions();
    }
    @Test void splitColumnsAndContinuationKeepEachRowTogether() {
        var rows=extract(source(
            line(1,0,"Posting date",20,20,90),line(1,1,"Narrative",120,20,190),line(1,2,"Debits",350,20,400),
            line(1,3,"2025-06-03 Market",20,40,185),line(1,4,"12.50",350,40,400),
            line(2,0,"2025-06-04 Library",20,40,185),line(2,1,"7.25",350,40,400)));
        assertEquals(2,rows.size());
        assertEquals("Market",rows.get(0).description().value());
        assertEquals("Library",rows.get(1).description().value());
        assertEquals(2,rows.get(1).amount().evidence().page());
        assertEquals("DEBIT",rows.get(1).direction().value());
    }
    @Test void summaryAndUnalignedAmountsAreNotTransactions() {
        var rows=extract(source(
            line(1,0,"Posting date",20,20,90),line(1,1,"Narrative",120,20,190),line(1,2,"Debits",350,20,400),
            line(1,3,"2025-06-03 Market",20,40,185),line(1,4,"12.50",350,70,400),
            line(1,5,"Account summary",20,90,150),line(1,6,"2025-06-30 Closing balance",20,110,220),
            line(1,7,"800.00",350,110,400)));
        assertTrue(rows.isEmpty());
    }
    @Test void debitCreditAndBalanceColumnsDoNotConfuseAmounts() {
        var rows=extract(source(
            line(1,0,"Date",20,20,60),line(1,1,"Description",100,20,180),
            line(1,2,"Debit",250,20,280),line(1,3,"Credit",350,20,390),line(1,4,"Balance",450,20,500),
            line(1,5,"2025-06-03 Market",20,40,180),line(1,6,"(12.50)",250,40,280),line(1,7,"87.50",450,40,500),
            line(1,8,"2025-06-04 Salary",20,60,180),line(1,9,"100.00",350,60,390),line(1,10,"187.50",450,60,500)));
        assertEquals(2,rows.size());
        assertEquals("DEBIT",rows.get(0).direction().value());
        assertEquals("CREDIT",rows.get(1).direction().value());
        assertEquals(new java.math.BigDecimal("100.00"),rows.get(1).amount().value());
        assertEquals("Credit",rows.get(1).direction().evidence().quote());
    }
    @Test void ambiguousDateAndConflictingCreditAreNotAccepted() {
        var result=TransactionDiscovery.discover(source(
            line(1,0,"Date",20,20,60),line(1,1,"Description",100,20,180),line(1,2,"Credit",350,20,390),
            line(1,3,"03/04/2025 Market",20,40,180),line(1,4,"12.50",350,40,390),
            line(1,5,"2025-06-04 Salary",20,60,180),line(1,6,"(100.00)",350,60,390)),List.of(),null,null);
        assertTrue(result.rows().isEmpty());
        assertEquals(2,result.diagnostics().get("rejectedCandidates"));
    }
    @Test void repeatedIdenticalRowsAtDifferentPositionsRemainDistinct() {
        var rows=extract(source(
            line(1,0,"Date",20,20,60),line(1,1,"Description",100,20,180),line(1,2,"Debit",350,20,390),
            line(1,3,"2025-06-03 Market",20,40,180),line(1,4,"12.50",350,40,390),
            line(1,5,"2025-06-03 Market",20,60,180),line(1,6,"12.50",350,60,390)));
        assertEquals(2,rows.size());
    }
    @Test void signedAmountsAndExplicitDescriptionsSupplyDirection() {
        var rows=extract(source(
            line(1,0,"Date",20,20,60),line(1,1,"Description",100,20,180),line(1,2,"Amount",350,20,390),
            line(1,3,"2025-06-03 Payroll deposit",20,40,200),line(1,4,"€12,50",350,40,390),
            line(1,5,"2025-06-04 Market",20,60,180),line(1,6,"(20.00)",350,60,390)));
        assertEquals(2,rows.size());
        assertEquals("CREDIT",rows.get(0).direction().value());
        assertEquals(new java.math.BigDecimal("12.50"),rows.get(0).amount().value());
        assertEquals("DEBIT",rows.get(1).direction().value());
    }
    @Test void wrappedDescriptionNeedsAdjacentAlignedEvidence() {
        var result=TransactionDiscovery.discover(source(
            line(1,0,"Date",20,20,60),line(1,1,"Description",100,20,180),line(1,2,"Debit",350,20,390),
            line(1,3,"2025-06-03",20,40,90),line(1,4,"Market",100,40,160),line(1,5,"12.50",350,40,390),
            line(1,6,"North branch",100,53,180)),List.of(),null,null);
        assertEquals(1,result.rows().size());
        assertEquals("Market North branch",result.rows().get(0).description().value());
    }
    @Test void negativeAmountCannotOverrideCreditDescription() {
        var result=TransactionDiscovery.discover(source(
            line(1,0,"Date",20,20,60),line(1,1,"Description",100,20,180),line(1,2,"Amount",350,20,390),
            line(1,3,"2025-06-03 Payroll deposit",20,40,200),line(1,4,"-12.50",350,40,390)),
            List.of(),null,null);
        assertTrue(result.rows().isEmpty());
        assertEquals(1,result.diagnostics().get("rejectedCandidates"));
    }
    @Test void repeatedHeaderContinuesWithoutCreatingAnExtraTransaction() {
        var rows=extract(source(
            line(1,0,"Date",20,20,60),line(1,1,"Description",100,20,180),line(1,2,"Debit",350,20,390),
            line(1,3,"2025-06-03 Market",20,40,180),line(1,4,"12.50",350,40,390),
            line(2,0,"Date",20,20,60),line(2,1,"Description",100,20,180),line(2,2,"Debit",350,20,390),
            line(2,3,"2025-06-04 Library",20,40,180),line(2,4,"7.25",350,40,390)));
        assertEquals(List.of("Market","Library"),rows.stream().map(t->t.description().value()).toList());
    }
    @Test void missingDescriptionAndSummaryAmountsAreRejected() {
        var result=TransactionDiscovery.discover(source(
            line(1,0,"Date",20,20,60),line(1,1,"Description",100,20,180),line(1,2,"Debit",350,20,390),
            line(1,3,"2025-06-03",20,40,90),line(1,4,"12.50",350,40,390),
            line(1,5,"2025-06-04 Total debits",20,60,200),line(1,6,"12.50",350,60,390)),
            List.of(),null,null);
        assertTrue(result.rows().isEmpty());
    }
}
