package service;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOnePointFourTest {
    @Test void tsvWordParserRetainsConfidenceAndPageCoordinates() {
        String tsv=String.join("\t",List.of("level","page_num","block_num","par_num","line_num","word_num","left","top","width","height","conf","text"))+"\n"
            +String.join("\t",List.of("5","1","1","1","1","1","100","200","60","20","96.7","5168.78"))+"\n";
        var words=PageOcr.parseWords(612,792,1224,1584,tsv);
        assertEquals(1,words.size());
        assertEquals("5168.78",words.get(0).text());
        assertEquals(96.7,words.get(0).confidence(),0.001);
        assertEquals(50,words.get(0).box().left(),0.001);
        assertEquals(100,words.get(0).box().top(),0.001);
    }

    @Test void groupedOcrTransactionConfidenceUsesNumericEvidence() {
        String header=String.join("\t",List.of("level","page_num","block_num","par_num","line_num","word_num","left","top","width","height","conf","text"))+"\n";
        String tsv=header+String.join("\t",List.of("5","1","1","1","1","1","10","10","24","10","48.0","Fee"))+"\n"
            +String.join("\t",List.of("5","1","1","1","1","2","40","10","32","10","93.0","12.34"))+"\n";
        var lines=PageOcr.parse(1,612,792,1224,1584,tsv);
        assertEquals(1,lines.size());
        assertEquals(93.0,lines.get(0).confidence(),0.001);
    }

    @Test void rotatedPageWordCoordinatesMapBackToOriginalDoclingSpace() {
        Box original=PageOcr.rotatedBoxToOriginal(new Box(10,20,30,40),100);
        assertEquals(new Box(20,70,40,90),original);
    }

    @Test void spatialNumericCorroborationIsRestrictedToCitedCell() {
        var words=List.of(new PageOcr.Word("5168.78",96,new Box(50,100,80,110)),
            new PageOcr.Word("41350.24",94,new Box(120,100,155,110)),
            new PageOcr.Word("5168.78",98,new Box(50,200,80,210)));
        var current=NumericVerifier.spatialNumericWords(words,new Box(48,98,84,112));
        assertEquals(List.of("5168.78"),current.stream().map(PageOcr.Word::text).toList());
        assertEquals(List.of("41350.24"),NumericVerifier.spatialNumericWords(words,
            new Box(118,98,160,112)).stream().map(PageOcr.Word::text).toList());
        assertTrue(NumericVerifier.spatialNumericWords(words,null).isEmpty());
    }

    @Test void sevenNewlyUnreadablePaystubAmountsHaveCellLocalOcrCoverage() {
        List<String> values=List.of("5168.78","41350.24","1671.75","21732.75",
            "3282.72","2735.73","38300.22");
        for(int i=0;i<values.size();i++) {
            var word=new PageOcr.Word(values.get(i),91+i%7,new Box(i*50,100,i*50+36,112));
            var associated=NumericVerifier.spatialNumericWords(List.of(word),new Box(i*50-2,98,i*50+38,114));
            assertEquals(List.of(values.get(i)),associated.stream().map(PageOcr.Word::text).toList(),values.get(i));
            assertTrue(associated.get(0).confidence()>=85);
        }
    }

    @Test void lowConfidenceOrDisagreeingNumericReadingsRemainVisible() {
        var words=List.of(new PageOcr.Word("8678.81",61,new Box(10,10,40,20)),
            new PageOcr.Word("678.81",94,new Box(50,10,80,20)));
        assertTrue(NumericVerifier.spatialNumericWords(words,new Box(8,8,42,22)).get(0).confidence()<85);
        assertEquals("678.81",NumericVerifier.spatialNumericWords(words,new Box(48,8,82,22)).get(0).text());
        var disagreement=NumericVerifier.spatialNumericWords(List.of(
            new PageOcr.Word("678.81",94,new Box(10,10,40,20)),
            new PageOcr.Word("8678.81",93,new Box(11,10,42,20))),new Box(8,8,44,22));
        assertEquals(2,disagreement.size());
    }

    @Test void genericAmountDirectionUsesExplicitSignOrDescription() {
        var source=new Source(1,List.of(cell(0,0,"Date"),cell(0,1,"Description"),cell(0,2,"Amount"),
            cell(1,0,"2026-06-01"),cell(1,1,"Payroll deposit"),cell(1,2,"100.00"),
            cell(2,0,"2026-06-02"),cell(2,1,"Utility payment"),cell(2,2,"25.00"),
            cell(3,0,"2026-06-03"),cell(3,1,"Unclear item"),cell(3,2,"12.00")));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,source);
        assertEquals(3,result.transactions().size());
        assertEquals("CREDIT",result.transactions().get(0).direction().value());
        assertEquals("DEBIT",result.transactions().get(1).direction().value());
        assertEquals(Status.UNSUPPORTED,result.transactions().get(2).direction().status());
    }

    @Test void yearlessTransactionDateUsesOnlyGroundedStatementPeriod() {
        var source=new Source(1,List.of(new Element("#/texts/period",1,
                "Statement Period: 2018-10-14 through 2018-11-15"),
            cell(0,0,"Date"),cell(0,1,"Description"),cell(0,2,"Amount"),
            cell(1,0,"11/07"),cell(1,1,"Withdrawal"),cell(1,2,"20.00")));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,source);
        assertEquals(1,result.transactions().size());
        assertEquals("2018-11-07",result.transactions().get(0).transactionDate().value().toString());
    }

    @Test void monthNameTransactionDatesUseExplicitStatementPeriod() {
        var source=new Source(1,List.of(new Element("#/texts/period",1,
                "Last statement: October 1, 2006 This statement: November 2, 2006"),
            cell(0,0,"Date"),cell(0,1,"Description"),cell(0,2,"Withdrawals"),
            cell(1,0,"Oct 03"),cell(1,1,"Check #6768"),cell(1,2,"808.13")));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,source);
        assertEquals("2006-10-03",result.transactions().get(0).transactionDate().value().toString());
    }

    @Test void paystubCombinedDescriptionAmountRowsKeepPayrollCategoriesAndYtd() {
        var elements=List.of(
            cell(0,0,"Employer Paid Benefits"),
            cell(1,0,"Description Amount"),cell(1,1,"YTD Amount"),
            cell(2,0,"FICA ETS 8.88"),cell(2,1,"17.76"),
            cell(3,0,"BCBS BT 295.15"),cell(3,1,"590.30"));
        var result=new CollectionExtractor().extract(Type.PAYSTUB,new Source(1,elements));
        assertEquals(2,result.contributions().size());
        assertEquals("FICA ETS",result.contributions().get(0).get("description").value());
        assertEquals(new java.math.BigDecimal("8.88"),result.contributions().get(0).get("amount").value());
        assertEquals(new java.math.BigDecimal("17.76"),result.contributions().get(0).get("yearToDateAmount").value());
        assertTrue(result.earnings().isEmpty());
        assertTrue(result.deductions().isEmpty());
    }

    @Test void sideBySideEarningsAndBenefitsDoNotBorrowSalaryLabelForContribution() {
        var elements=List.of(cell(0,0,"Earnings"),cell(0,3,"This Period"),cell(0,4,"Year to Date"),
            cell(0,5,"Employer Paid Benefits"),cell(0,6,"This Period"),cell(0,7,"Total to Date"),
            cell(1,0,"Salary"),cell(1,3,"3282.72"),cell(1,5,"36109.92 Group Term Life"),
            cell(1,6,"0.74"),cell(1,7,"8.14"));
        var result=new CollectionExtractor().extract(Type.PAYSTUB,new Source(1,elements));
        assertEquals(1,result.earnings().size());
        assertEquals("Salary",result.earnings().get(0).get("description").value());
        assertEquals(new java.math.BigDecimal("3282.72"),result.earnings().get(0).get("amount").value());
        assertEquals(new java.math.BigDecimal("36109.92"),result.earnings().get(0).get("yearToDateAmount").value());
        assertEquals(1,result.contributions().size());
        assertEquals("Group Term Life",result.contributions().get(0).get("description").value());
        assertEquals(new java.math.BigDecimal("0.74"),result.contributions().get(0).get("amount").value());
        assertEquals(new java.math.BigDecimal("8.14"),result.contributions().get(0).get("yearToDateAmount").value());
    }

    @Test void unstructuredOcrTransactionLinesPreserveRowsDirectionAndEvidence() {
        var source=new Source(1,List.of(
            new Element("#/local_ocr/1/1",1,"1/5/18 Check #123 ABC Insurance 112.89 887.11",null,null,new Box(10,10,500,20),94.0),
            new Element("#/local_ocr/1/2",1,"1/15/18 | ACH Deposit Acme Company Payroll 1,475.13 2,077.24",null,null,new Box(10,22,500,32),92.0)));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,source);
        assertEquals(2,result.transactions().size());
        assertEquals("2018-01-05",result.transactions().get(0).transactionDate().value().toString());
        assertEquals("DEBIT",result.transactions().get(0).direction().value());
        assertEquals("CREDIT",result.transactions().get(1).direction().value());
        assertEquals("#/local_ocr/1/1",result.transactions().get(0).amount().evidence().sourceId());
        assertEquals("UNKNOWN",result.assessment().get("status"));
    }

    @Test void lowConfidenceOcrTransactionLineIsNotExtracted() {
        var source=new Source(1,List.of(new Element("#/local_ocr/1/1",1,
            "1/5/18 Check #123 ABC Insurance 112.89 887.11",null,null,new Box(10,10,500,20),71.0)));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,source);
        assertTrue(result.transactions().isEmpty());
        assertEquals(1,result.assessment().get("ocrUncertainRows"));
        assertEquals("INCOMPLETE",result.assessment().get("status"));
    }

    @Test void payrollReconciliationStaysUnknownWithoutVerifiedCollectionCompleteness() {
        var result=new Assessment(TestData.settings(10,1,0),new Grounding()).assess(Type.PAYSTUB,
            new ModelClient.Reply("PAYSTUB",List.of()),new Source(1,List.of(new Element("#/texts/0",1,"paystub"))));
        var validations=(List<Map<String,Object>>)result.trustAssessment().get("validations");
        assertEquals("UNKNOWN",validations.get(2).get("status"));
        var signals=(Map<?,?>)result.trustAssessment().get("signals");
        assertEquals("UNKNOWN",((Map<?,?>)signals.get("crossFieldConsistency")).get("status"));
        assertEquals(false,result.trustAssessment().get("acceptanceEligible"));
    }

    private static Element cell(int row,int col,String text) {
        return new Element("#/tables/0/data/table_cells/"+row+"_"+col,1,text,row,col,
            new Box(col*100,row*20,col*100+80,row*20+15));
    }
}
