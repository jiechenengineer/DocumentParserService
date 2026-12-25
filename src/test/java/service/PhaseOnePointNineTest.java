package service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOnePointNineTest {
    private Element cell(int row,int column,String text) {
        double y=row*20.0;
        return new Element("#/tables/0/data/table_cells/"+(row*10+column),1,text,row,column,
            new Box(column*100,y,column*100+80,y+10));
    }

    @Test void allThreeBank01CheckSummaryRowsAreExtractedIndividually() {
        var sourceElements=List.of(new Element("#/texts/period",1,
                "Previous Statement Balance as of 10/14/18 Current Statement Balance as of 11/15/18"));
        var ocr=List.of(
            new Element("#/local_ocr/1/17",1,"***Checking Transactions***",null,null,new Box(10,80,180,90),96.0),
            new Element("#/local_ocr/1/18",1,"Serial Date Amount",null,null,new Box(10,100,150,110),96.0),
            new Element("#/local_ocr/1/19",1,"101 10/25 17.75",null,null,new Box(10,115,145,125),96.0),
            new Element("#/local_ocr/1/20",1,"102 10/25 9.45",null,null,new Box(10,128,145,138),96.0),
            new Element("#/local_ocr/1/21",1,"103 11/6 18.00",null,null,new Box(10,141,145,151),96.0));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,sourceElements,concat(sourceElements,ocr)));
        assertEquals(3,result.transactions().size());
        assertEquals(List.of("Check #101","Check #102","Check #103"),result.transactions().stream()
            .map(t->t.description().value()).toList());
        assertEquals(List.of(LocalDate.of(2018,10,25),LocalDate.of(2018,10,25),LocalDate.of(2018,11,6)),
            result.transactions().stream().map(t->t.transactionDate().value()).toList());
        assertEquals(List.of(new BigDecimal("17.75"),new BigDecimal("9.45"),new BigDecimal("18.00")),
            result.transactions().stream().map(t->t.amount().value()).toList());
        assertTrue(result.transactions().stream().allMatch(t->t.direction().value().equals("DEBIT")
            && t.amount().evidence().sourceId().startsWith("#/local_ocr/1/")));
    }

    @Test void bank01AssessedFeeContinuationUsesSamePageWithdrawalDateAndItsOwnAmount() {
        var base=List.of(new Element("#/texts/period",1,"Statement Date 11/15/18"),
            cell(0,0,"Date"),cell(0,1,"Description"),cell(0,2,"Debits"),
            cell(1,0,"11/7/18"),cell(1,1,"Withdrawal"),cell(1,2,"20.00"));
        var ocr=List.of(new Element("#/local_ocr/2/10",1,"Fee Assessed",null,null,new Box(105,30,165,40),96.0),
            new Element("#/local_ocr/2/11",1,"By Non-TD Bank 1.50",null,null,new Box(105,43,205,53),96.0));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,base,concat(base,ocr)));
        assertEquals(2,result.transactions().size());
        Transaction fee=result.transactions().stream().filter(t->t.amount().value().compareTo(new BigDecimal("1.50"))==0)
            .findFirst().orElseThrow();
        assertEquals(LocalDate.of(2018,11,7),fee.transactionDate().value());
        assertEquals("Fee Assessed By Non-TD Bank",fee.description().value());
        assertEquals("DEBIT",fee.direction().value());
        assertEquals("#/local_ocr/2/11",fee.amount().evidence().sourceId());
        assertTrue(fee.description().evidence().quote().contains("By Non-TD Bank 1.50"));
    }

    @Test void unrelatedUnlabeledRowsDoNotProduceCheckTransactions() {
        var source=List.of(new Element("#/local_ocr/1/0",1,"Serial Date Amount",null,null,new Box(0,0,100,10),96.0),
            new Element("#/local_ocr/1/1",1,"101 10/25 17.75",null,null,new Box(0,15,100,25),96.0));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,source));
        assertTrue(result.transactions().isEmpty());
    }

    @Test void bank02RowsWithoutIndependentSummaryEvidenceRemainUnverified() {
        var elements=new ArrayList<Element>();
        elements.add(new Element("#/texts/period",1,"January 1 2018 through January 31 2018"));
        elements.add(cell(0,0,"Date")); elements.add(cell(0,1,"Description")); elements.add(cell(0,2,"Debits"));
        for(int i=0;i<8;i++) {
            elements.add(cell(i+1,0,"2018-01-"+String.format("%02d",i+1)));
            elements.add(cell(i+1,1,"Utility withdrawal"));
            elements.add(cell(i+1,2,"10.00"));
        }
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,elements));
        assertEquals(8,result.transactions().size());
        assertEquals("UNKNOWN",result.assessment().get("status"));
        assertFalse((Boolean)result.assessment().get("completenessVerified"));
    }

    @Test void bank01SummaryAmountCannotOverrideItsConflictingDebitCount() {
        var elements=new ArrayList<Element>();
        elements.add(new Element("#/texts/period",1,"Statement period 2018-10-14 through 2018-11-15"));
        elements.add(new Element("#/texts/address",1,"555 Deposit Lane",null,null,new Box(0,0,130,10)));
        elements.add(new Element("#/texts/account-number",1,"1112223339",null,null,new Box(160,0,210,10)));
        elements.add(new Element("#/texts/credit-count",1,"3 Deposits and Other Credits",null,null,new Box(0,10,130,20)));
        elements.add(new Element("#/texts/credit-total",1,"211.50",null,null,new Box(160,10,200,20)));
        elements.add(new Element("#/texts/debit-count",1,"6 Checks and Other Debits",null,null,new Box(0,30,130,40)));
        elements.add(new Element("#/texts/debit-total",1,"149.70",null,null,new Box(160,30,200,40)));
        elements.add(new Element("#/local_ocr/1/summary-credits",1,
            "3 Deposits and Other Credits +211.50",null,null,new Box(0,60,220,70),96.0));
        elements.add(new Element("#/local_ocr/1/summary-debits",1,
            "6 Checks and Other Debits -149.70",null,null,new Box(0,80,220,90),96.0));
        elements.add(cell(0,0,"Date")); elements.add(cell(0,1,"Description"));
        elements.add(cell(0,2,"Debits")); elements.add(cell(0,3,"Credits"));
        String[][] rows={{"2018-10-17","POS Debit", "63.00", ""},
            {"2018-10-21","Deposit", "", "43.25"}, {"2018-10-25","Withdrawal", "20.00", ""},
            {"2018-10-25","Check #101", "17.75", ""}, {"2018-10-25","Check #102", "9.45", ""},
            {"2018-11-05","Deposit", "", "43.25"}, {"2018-11-06","Check #103", "18.00", ""},
            {"2018-11-07","Withdrawal", "20.00", ""}, {"2018-11-07","Fee Assessed By Non-TD Bank", "1.50", ""},
            {"2018-11-12","Deposit", "", "125.00"}};
        for(int i=0;i<rows.length;i++) {
            int row=i+1;
            elements.add(cell(row,0,rows[i][0])); elements.add(cell(row,1,rows[i][1]));
            if(!rows[i][2].isBlank()) elements.add(cell(row,2,rows[i][2]));
            if(!rows[i][3].isBlank()) elements.add(cell(row,3,rows[i][3]));
        }
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,elements));
        assertEquals(10,result.transactions().size());
        var coverage=(Map<?,?>)result.assessment().get("coverage");
        assertEquals("INCOMPLETE",coverage.get("status"));
        assertEquals(6,coverage.get("expectedDebits"));
        assertEquals(7,coverage.get("observedDebits"));
        assertEquals(new BigDecimal("149.70"),coverage.get("expectedDebitAmount"));
        assertEquals(new BigDecimal("149.70"),coverage.get("observedDebitAmount"));
    }

    @Test void sameRowOcrFragmentWithDateSubstitutionIsRepresentedByStructuredRowEvidence() {
        var date=cell(1,0,"2018-11-07"); var description=cell(1,1,"Withdrawal");
        var amount=cell(1,2,"20.00");
        var tx=new Transaction(new Field<>(LocalDate.of(2018,11,7),Status.EXTRACTED,Origin.EXPLICIT,
            new Evidence(date.id(),1,date.text()),null,100),
            new Field<>("Withdrawal",Status.EXTRACTED,Origin.EXPLICIT,new Evidence(description.id(),1,description.text()),null,100),
            new Field<>(new BigDecimal("20.00"),Status.EXTRACTED,Origin.EXPLICIT,new Evidence(amount.id(),1,amount.text()),null,100),
            new Field<>("DEBIT",Status.EXTRACTED,Origin.EXPLICIT,new Evidence(amount.id(),1,amount.text()),null,100));
        var row=new Element("#/local_ocr/2/9",1,"N/7 Withdrawal 20.00",null,null,new Box(10,20,150,30),93.0);
        var source=new Source(1,List.of(date,description,amount),List.of(date,description,amount,row));
        var result=CollectionIntegrity.assess(source,List.of(tx),Map.of("rowEvidence",List.of(
            Map.of("reason","AMBIGUOUS_ROW","sourceIds",List.of(row.id())))));
        assertEquals(1,result.get("representedCandidates"));
        assertEquals(0,result.get("unresolvedCandidates"));
    }

    private static List<Element> concat(List<Element> first,List<Element> second) {
        var all=new ArrayList<Element>(first); all.addAll(second); return List.copyOf(all);
    }
}
