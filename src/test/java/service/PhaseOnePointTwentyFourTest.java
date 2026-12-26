package service;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOnePointTwentyFourTest {
    private Source source(String... lines) {
        var elements=new ArrayList<Element>();
        for(int i=0;i<lines.length;i++) elements.add(new Element("#/texts/"+i,1,lines[i]));
        return new Source(1,elements);
    }
    private String date(String field,Source source) {
        var g=new Grounding();
        return Objects.toString(g.date(field,g.complete(Type.PAYSTUB,List.of(),source),source).value(),null);
    }
    @Test void corroboratedDateOrderIsUsedForPayPeriod() {
        assertEquals("2015-04-05",date("endDate",source("Pay Period: 03/30/2015 to 04/05/2015")));
        assertEquals("2004-07-02",date("startDate",source("Pay Period: 07/02/2004 to 07/15/2004","Pay Date: 07/23/2004")));
        assertEquals("2022-05-02",date("startDate",source("Pay Period: 02/05/2022 to 15/05/2022")));
    }
    @Test void ambiguousDatesNeedSamePageUnambiguousLabeledEvidence() {
        assertNull(date("payDate",source("Pay Date: 03/08/2022","Other date: 18/07/2022")));
        assertNull(date("startDate",source("Pay Period: 03/04/2022 to 04/05/2022")));
        assertNull(date("startDate",source("Pay Period: 03/04/2022 to 18/07/2022","Pay Date: 07/23/2022")));
        var s=new Source(2,List.of(new Element("#/texts/0",1,"Pay Date: 03/08/2022"),
            new Element("#/texts/1",2,"Pay Period: 18/07/2022 to 20/07/2022")));
        assertNull(date("payDate",s));
    }
    @Test void separatedPayPeriodLabelSupportsExplicitDatePair() {
        var label=new Element("#/local_ocr/1/11",1,"Pay Period",null,null,new Box(85,170,130,179),100.0);
        var value=new Element("#/local_ocr/1/12",1,"2026-03-26 to 2026-04-01",null,null,new Box(149,170,249,179),100.0);
        var s=new Source(1,List.of(label,value));
        assertEquals("2026-03-26",date("startDate",s));
        assertEquals("2026-04-01",date("endDate",s));
        var unrelated=new Source(2,List.of(label,new Element("#/local_ocr/2/12",2,value.text(),
            null,null,value.box(),100.0)));
        assertNull(date("startDate",unrelated));
    }
    @Test void minorOcrBoxOverlapDoesNotLoseCorroboratingDate() {
        var s=new Source(1,List.of(
            new Element("#/local_ocr/1/0",1,"Period Beginning:",null,null,new Box(461.52,146,559.08,163),100.0),
            new Element("#/local_ocr/1/1",1,"03/30/2015",null,null,new Box(556.92,149,631.44,161),100.0),
            new Element("#/local_ocr/1/2",1,"Period Ending:",null,null,new Box(461.52,162,543.24,178),100.0),
            new Element("#/local_ocr/1/3",1,"04/05/2015",null,null,new Box(572.04,164,631.8,175),100.0)));
        assertEquals("2015-03-30",date("startDate",s));
        assertEquals("2015-04-05",date("endDate",s));
    }
    @Test void compactLabelsRequireOneCompleteAmountAndIndependentReading() {
        var s=source("NetPayment $3208.80","GrossPay: $4342.80","PaymentDate: 05-FEB-2021");
        var g=new Grounding(NumericVerifier.fromPages(Map.of(1,"NetPayment $3208.80\nGrossPay: $4342.80")));
        var proposals=g.complete(Type.PAYSTUB,List.of(),s);
        assertEquals("3208.80",g.money("netPay",proposals,s).value().toString());
        assertEquals("4342.80",g.money("grossEarnings",proposals,s).value().toString());
        assertEquals("2021-02-05",date("payDate",s));
        var ambiguous=source("NetPayment $3208.80 $53953.85","Total Payments $4342.80");
        var no=new Grounding(NumericVerifier.fromPages(Map.of(1,"NetPayment $3208.80 $53953.85")));
        assertNull(no.money("netPay",no.complete(Type.PAYSTUB,List.of(),ambiguous),ambiguous).value());
        assertNull(no.money("grossEarnings",no.complete(Type.PAYSTUB,List.of(),ambiguous),ambiguous).value());
    }
    @Test void compactAmountMismatchIsNeverVerified() {
        var s=source("NetPayment $8678.81");
        var g=new Grounding(NumericVerifier.fromPages(Map.of(1,"NetPayment $678.81")));
        assertNull(g.money("netPay",g.complete(Type.PAYSTUB,List.of(),s),s).value());
    }
    private Element cell(int id,int page,String text,double x,double y) {
        return new Element("#/local_ocr/"+page+"/"+id,page,text,null,null,new Box(x,y,x+24,y+9),100.0);
    }
    private Map<String,Field<?>> deduction() {
        var row=new HashMap<String,Field<?>>();
        row.put("description",new Field<>("State Tax",Status.EXTRACTED,Origin.EXPLICIT,
            new Evidence("#/tables/0/data/table_cells/27",1,"State Tax"),null,100));
        row.put("amount",new Field<>(new java.math.BigDecimal("59.95"),Status.EXTRACTED,Origin.EXPLICIT,
            new Evidence("#/tables/0/data/table_cells/28",1,"59.95"),null,100));
        row.put("yearToDateAmount",new Field<>(null,Status.MISSING,null,null,null,0));
        return row;
    }
    @Test void separatedPayrollCellsRequireExplicitAlignedColumns() {
        var cells=List.of(cell(0,1,"Current",320,100),cell(1,1,"YTD",447,100),
            cell(2,1,"State Tax",49,120),cell(3,1,"59.95",320,120),cell(4,1,"779.35",447,120));
        var row=deduction();var evidence=new ArrayList<Map<String,Object>>();
        CollectionExtractor.enrichSeparatedPayrollColumns(new Source(1,cells),List.of(row),evidence);
        assertEquals(new java.math.BigDecimal("779.35"),row.get("yearToDateAmount").value());
        assertEquals("#/local_ocr/1/4",row.get("yearToDateAmount").evidence().sourceId());
        assertEquals("PAYROLL_ALIGNED_YTD_OCR",evidence.get(0).get("kind"));
    }
    @Test void separatedPayrollCellsAbstainOnConflictOrAmbiguity() {
        var base=List.of(cell(0,1,"Current",320,100),cell(1,1,"YTD",447,100),
            cell(2,1,"State Tax",49,120),cell(3,1,"59.95",320,120),cell(4,1,"779.35",447,120));
        for(var replacement:List.of(cell(3,1,"60.00",320,120),cell(4,2,"779.35",447,120),
            cell(1,1,"Other",447,100),cell(2,1,"Other Tax",49,120))) {
            var cells=new ArrayList<>(base);
            cells.set(replacement.id().endsWith("/3")?3:replacement.id().endsWith("/4")?4:
                replacement.id().endsWith("/1")?1:2,replacement);
            var row=deduction();var evidence=new ArrayList<Map<String,Object>>();
            CollectionExtractor.enrichSeparatedPayrollColumns(new Source(2,cells),List.of(row),evidence);
            assertNull(row.get("yearToDateAmount").value());assertTrue(evidence.isEmpty());
        }
        var duplicate=new ArrayList<>(base);duplicate.add(cell(5,1,"780.35",447,120));
        var row=deduction();
        CollectionExtractor.enrichSeparatedPayrollColumns(new Source(1,duplicate),List.of(row),new ArrayList<>());
        assertNull(row.get("yearToDateAmount").value());
    }
    @Test void mergedOcrCellUsesItsPositionWithoutChoosingTheProposedValue() {
        var box=new Box(298,214,333,223);
        var words=List.of(new PageOcr.Word("36109.92 Loan Amt Paid",100,new Box(298,213,386,224)),
            new PageOcr.Word("17.43",100,new Box(549,213,570,224)));
        var found=NumericVerifier.spatialCellWords(words,box);
        assertEquals(1,found.size());assertEquals("36109.92",found.get(0).text());
        assertTrue(NumericVerifier.spatialCellWords(words,new Box(450,214,485,223)).isEmpty());
        var changed=List.of(new PageOcr.Word("8678.81 Other",100,new Box(298,213,355,224)));
        assertEquals("8678.81",NumericVerifier.spatialCellWords(changed,box).get(0).text());
    }
    @Test void operationalCountersSeparateRejectionsAndUnavailable() {
        var t=new OperationalTelemetry();
        t.record(200,10); t.record(422,20); t.record(503,30);
        assertEquals(new OperationalTelemetry.Snapshot(1,1,1,60),t.snapshot());
    }
}
