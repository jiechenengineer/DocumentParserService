package service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOnePointEightTest {
    private Element cell(String id,String text,int row,int col) {
        return new Element("#/tables/0/data/table_cells/"+id,1,text,row,col,
            new Box(col*100,row*20,col*100+80,row*20+10));
    }
    @Test void ytdOnlyAndVerticalLabelsCannotVerifyCurrentPay() {
        var s=new Source(1,List.of(cell("0","YTD ($)",0,4),cell("1","Gross Earnings",1,0),
            cell("2","15760.10",1,4),cell("3","Net Pay",3,4),cell("4","234,225.00",4,4)));
        assertFalse(EvidenceSupport.supports("grossEarnings","15760.10",s.elements().get(2),s));
        assertTrue(EvidenceSupport.supports("grossEarningsYtd","15760.10",s.elements().get(2),s));
        assertFalse(EvidenceSupport.supports("netPay","234,225.00",s.elements().get(4),s));
    }
    @Test void currentAndYtdRequireTheirOwnColumns() {
        var s=new Source(1,List.of(cell("0","This Pay Period",0,2),cell("1","Year ToDate",0,4),
            cell("2","Net Pay",1,0),cell("3","6281.00",1,2),cell("4","234225.00",1,4)));
        assertTrue(EvidenceSupport.supports("netPay","6281.00",s.elements().get(3),s));
        assertFalse(EvidenceSupport.supports("netPay","234225.00",s.elements().get(4),s));
        assertTrue(EvidenceSupport.supports("netPayYtd","234225.00",s.elements().get(4),s));
    }
    @Test void explicitYtdPrefixCannotBeReadAsCurrent() {
        var e=new Element("#/texts/0",1,"YTD Gross Earnings: 15760.10");
        var s=new Source(1,List.of(e));
        assertFalse(EvidenceSupport.supports("grossEarnings","15760.10",e,s));
        assertTrue(EvidenceSupport.supports("grossEarningsYtd","15760.10",e,s));
    }
    @Test void priorPayrollErrorsRemainRejectedEvenWhenOcrReadsTheAmount() {
        for(String[] example:List.of(new String[]{"netPay","234225.00"},
                new String[]{"grossEarnings","15760.10"},new String[]{"grossEarnings","15760.10"})) {
            String label=example[0].equals("netPay")?"Net Pay":"Gross Earnings";
            boolean vertical=example[0].equals("netPay");
            var s=new Source(1,List.of(cell("0",vertical?"Year ToDate":"YTD ($)",0,4),cell("1",label,1,vertical?4:0),
                cell("2",example[1],vertical?2:1,4)));
            var g=new Grounding(NumericVerifier.fromPages(Map.of(1,example[1])));
            assertEquals(Status.UNSUPPORTED,g.money(example[0],
                List.of(new Proposal(example[0],example[1],s.elements().get(2).id())),s).status());
        }
    }
    private <T> Field<T> field(T value,String id) {
        return new Field<>(value,Status.EXTRACTED,Origin.EXPLICIT,new Evidence(id,1,"source"),null,100);
    }
    @Test void representedOcrDoesNotHideUnresolvedRows() {
        var tx=new Transaction(field(LocalDate.of(2025,1,5),"date"),field("Market","desc"),
            field(new BigDecimal("12.50"),"amount"),field("DEBIT","direction"));
        var s=new Source(1,List.of(new Element("a",1,"2025-01-05 Market 12.50 87.50"),
            new Element("b",1,"2025-01-06 Library 7.25"),new Element("c",1,"Total debits 19.75")));
        var discovery=Map.<String,Object>of("rowEvidence",List.of(
            Map.of("reason","AMBIGUOUS_ROW","sourceIds",List.of("a")),
            Map.of("reason","AMBIGUOUS_ROW","sourceIds",List.of("b")),
            Map.of("reason","AMBIGUOUS_ROW","sourceIds",List.of("c"))));
        var result=CollectionIntegrity.assess(s,List.of(tx),discovery);
        assertEquals(1,result.get("representedCandidates"));
        assertEquals(1,result.get("unresolvedCandidates"));
        assertEquals(1,result.get("summaryCandidates"));
    }
    @Test void signedBalanceRequiresSameRowOcrCorroboration() {
        var cells=List.of(cell("0","Date",0,0),cell("1","Description",0,1),cell("2","Debits",0,2),
            cell("3","Balance",0,3),cell("4","2026-01-01",1,0),cell("5","Opening Balance",1,1),
            cell("6","20.00",1,3),cell("7","2026-01-02",2,0),cell("8","Market",2,1),
            cell("9","30.00",2,2),cell("10","10.00",2,3));
        var all=new ArrayList<>(cells);
        all.add(new Element("#/local_ocr/1/1",1,"2026-01-02 Market 30.00 -10.00",null,null,null,95.0));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,cells,all));
        assertEquals(0,result.assessment().get("runningBalanceConflicts"));
        assertFalse(((List<?>)result.assessment().get("supplementalEvidence")).isEmpty());
    }
    @Test void partialDateRequiresUniqueRowEvidenceAndStatementPeriod() {
        var cells=List.of(new Element("#/texts/0",1,"Statement Dates: September 7, 2020 October 7, 2020"),
            cell("0","Date",0,0),cell("1","Description",0,1),cell("2","Debits",0,2),
            cell("3","24",1,0),cell("4","Utility payment",1,1),cell("5","403.75",1,2));
        var all=new ArrayList<>(cells);
        all.add(new Element("#/local_ocr/1/1",1,"Sep 24 Utility payment 403.75",null,null,null,95.0));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,cells,all));
        assertEquals(1,result.transactions().size());
        assertEquals(LocalDate.of(2020,9,24),result.transactions().get(0).transactionDate().value());
    }
    @Test void missingFinancialEvidenceNeverBecomesVerified() {
        var assessment=new Assessment(TestData.settings(10,1,0),new Grounding()).assess(Type.PAYSTUB,
            new ModelClient.Reply("PAYSTUB",List.of()),new Source(1,List.of(new Element("#/texts/0",1,"Pay statement"))));
        var integrity=(Map<?,?>)assessment.trustAssessment().get("dataIntegrity");
        var fields=(Map<?,?>)integrity.get("financialFields");
        assertEquals("UNVERIFIED",((Map<?,?>)fields.get("grossEarnings")).get("verificationStatus"));
        assertEquals("UNVERIFIED",integrity.get("collectionVerification"));
    }
}
