package service;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOnePointFiveTest {
    private static Element cell(int row,int col,String text) {
        return new Element("#/tables/0/data/table_cells/"+row+"_"+col,1,text,row,col,new Box(col*80,row*20,col*80+70,row*20+12));
    }
    @Test void independentCountsAndAmountsVerifyBankCoverage() {
        var source=new Source(1,List.of(cell(0,0,"2 Deposits and Other Credits"),cell(0,1,"150.00"),
            cell(1,0,"1 Withdrawal"),cell(1,1,"20.00"),cell(2,0,"Date"),cell(2,1,"Description"),
            cell(2,2,"Amount"),cell(3,0,"2026-01-01"),cell(3,1,"Deposit"),cell(3,2,"100.00"),
            cell(4,0,"2026-01-02"),cell(4,1,"Deposit"),cell(4,2,"50.00"),
            cell(5,0,"2026-01-03"),cell(5,1,"Withdrawal"),cell(5,2,"20.00")));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,source);
        assertEquals("COMPLETE",result.assessment().get("status"));
        var truncated=new Source(1,source.elements().stream().filter(e->e.row()!=5).toList());
        assertEquals("INCOMPLETE",new CollectionExtractor().extract(Type.BANK_STATEMENT,truncated).assessment().get("status"));
    }
    @Test void summaryTotalsAreNeverPayrollLineItems() {
        var result=new CollectionExtractor().extract(Type.PAYSTUB,new Source(1,List.of(
            cell(0,0,"Employer Paid Benefits"),cell(1,0,"Description"),cell(1,1,"Amount"),cell(1,2,"YTD"),
            cell(2,0,"Health"),cell(2,1,"20.00"),cell(2,2,"40.00"),
            cell(3,0,"Total:"),cell(3,1,"20.00"),cell(3,2,"40.00"))));
        assertEquals(1,result.contributions().size());
        assertEquals("Health",result.contributions().get(0).get("description").value());
    }
    @Test void benefitInformationDoesNotEstablishEmployerPayment() {
        var result=new CollectionExtractor().extract(Type.PAYSTUB,new Source(1,List.of(
            cell(0,0,"Other Benefits and Information"),cell(0,1,"This Period"),cell(0,2,"YTD"),
            cell(1,0,"Health"),cell(1,1,"20.00"),cell(1,2,"40.00"))));
        assertTrue(result.contributions().isEmpty());
    }
    @Test void runningBalanceCanEstablishDirectionWhenDescriptionIsUnclear() {
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,List.of(
            cell(0,0,"Date"),cell(0,1,"Description"),cell(0,2,"Amount"),cell(0,3,"Balance"),
            cell(1,0,"2026-01-01"),cell(1,1,"Beginning Balance"),cell(1,3,"100.00"),
            cell(2,0,"2026-01-02"),cell(2,1,"Transfer"),cell(2,2,"25.00"),cell(2,3,"75.00"))));
        assertEquals(1,result.transactions().size());
        assertEquals("DEBIT",result.transactions().get(0).direction().value());
    }
    @Test void dayFirstDatesAndCheckNumbersRequireMatchingOcrRow() {
        var elements=List.of(new Element("#/texts/period",1,"Statement Dates: September 7, 2020 - October 7,2020"),
            cell(0,0,"Date"),cell(0,1,"Description"),cell(0,2,"Amount"),
            cell(1,0,"09 Sep"),cell(1,2,"857.96-"));
        var ocr=new ArrayList<Element>(elements);
        ocr.add(new Element("#/local_ocr/1/1",1,"Date Check No. Description Amount Balance",null,null,new Box(0,0,400,10),94.0));
        ocr.add(new Element("#/local_ocr/1/2",1,"Sep 09 6092 857.96- 3,004.47",null,null,new Box(0,20,400,30),94.0));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,elements,ocr));
        assertEquals("2020-09-09",result.transactions().get(0).transactionDate().value().toString());
        assertEquals("Check #6092",result.transactions().get(0).description().value());
        assertEquals("Sep 09 6092 857.96- 3,004.47",result.transactions().get(0).description().evidence().quote());
    }
    @Test void sectionDirectionRequiresMatchingDateAmountAndDescription() {
        var elements=List.of(cell(0,0,"Date"),cell(0,1,"Description"),cell(0,2,"Amount"),
            cell(1,0,"2026-01-02"),cell(1,1,"Treasury transfer"),cell(1,2,"20.00"));
        var ocr=new ArrayList<Element>(elements);
        ocr.add(new Element("#/local_ocr/1/0",1,"Deposits/Credits",null,null,new Box(0,10,400,20),95.0));
        ocr.add(new Element("#/local_ocr/1/1",1,"2026-01-02 Treasury transfer 20.00",null,null,new Box(0,40,400,50),95.0));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,elements,ocr));
        assertEquals("CREDIT",result.transactions().get(0).direction().value());
        assertEquals("#/local_ocr/1/0",result.transactions().get(0).direction().evidence().sourceId());
    }
    @Test void wrappedOcrDescriptionRetainsContinuationEvidence() {
        var lines=List.of(
            new Element("#/local_ocr/1/0",1,"1/8/18 ATM Withdrawal 350 Main St. 200.00 602.11",null,null,new Box(10,10,400,20),96.0),
            new Element("#/local_ocr/1/1",1,"Springfield, GA",null,null,new Box(50,22,150,32),96.0));
        var result=new CollectionExtractor().extract(Type.BANK_STATEMENT,new Source(1,lines));
        assertEquals("ATM Withdrawal 350 Main St. Springfield, GA",result.transactions().get(0).description().value());
        assertFalse(((List<?>)result.assessment().get("supplementalEvidence")).isEmpty());
    }
    @Test void payrollLabelUsesUniqueCorroboratedOcrReadingWithoutChangingAmounts() {
        var cells=List.of(cell(0,0,"Deductions"),cell(1,0,"Description"),cell(1,1,"Amount"),cell(1,2,"YTD"),
            cell(2,0,"UWALI2"),cell(2,1,"5.00"),cell(2,2,"10.00"));
        var lines=new ArrayList<Element>(cells);
        lines.add(new Element("#/local_ocr/1/0",1,"UWAL12 5.00 10.00",null,null,new Box(0,0,200,10),95.0));
        var result=new CollectionExtractor().extract(Type.PAYSTUB,new Source(1,cells,lines));
        assertEquals("UWAL12",result.deductions().get(0).get("description").value());
        assertEquals(new java.math.BigDecimal("5.00"),result.deductions().get(0).get("amount").value());
    }
}
