package service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOnePointTwentyOneTest {
    private static Element nativeText(String id,String text,double left,double top,double right,double bottom) {
        return new Element("#/texts/"+id,1,text,null,null,new Box(left,top,right,bottom));
    }
    private static Element cell(String id,String text,int row,int col) {
        return new Element("#/tables/0/data/table_cells/"+id,1,text,row,col,null);
    }
    @Test void labeledOcrDatesAndFrequencyRecoverWithoutModelProposals() {
        var lines=List.of(new Element("#/local_ocr/1/1",1,
            "Pay Period 2026-03-26 to 2026-04-01 Pay Frequency weekly",null,null,new Box(10,30,400,40),96.0),
            new Element("#/local_ocr/1/2",1,"Pay Date 2026-04-06 Check No. 123",null,null,new Box(10,50,400,60),96.0));
        var source=new Source(1,lines);
        var g=new Grounding();
        var proposals=g.complete(Type.PAYSTUB,List.of(),source);
        assertEquals("2026-03-26",g.date("startDate",proposals,source).value().toString());
        assertEquals("2026-04-01",g.date("endDate",proposals,source).value().toString());
        assertEquals("2026-04-06",g.date("payDate",proposals,source).value().toString());
        assertEquals("weekly",g.string("payFrequency",proposals,source).value());
        assertEquals("#/local_ocr/1/2",g.date("payDate",proposals,source).evidence().sourceId());
    }
    @Test void employerHeadingRequiresAdjacentAddressInLeadingBlock() {
        var name=nativeText("0","Example Company",50,740,160,725);
        var address=nativeText("1","12 Main St, Boston, MA 02101",50,720,220,710);
        var employee=nativeText("2","Employee",90,650,150,640);
        var other=nativeText("3","Other Company",300,500,420,490);
        var otherAddress=nativeText("4","44 Elm St, Boston, MA 02102",300,480,460,470);
        var source=new Source(1,List.of(name,address,employee,other,otherAddress));
        var g=new Grounding();var p=g.complete(Type.PAYSTUB,List.of(),source);
        // Two unlabeled organization/address blocks are now ambiguous.
        assertNull(g.string("employerName",p,source).value());
        assertNull(g.string("employerAddress",p,source).value());
        var unambiguous=new Source(1,List.of(name,address,employee));
        var recovered=g.complete(Type.PAYSTUB,List.of(),unambiguous);
        assertEquals("Example Company",g.string("employerName",recovered,unambiguous).value());
        assertEquals(address.text(),g.string("employerAddress",recovered,unambiguous).value());
        assertFalse(EvidenceSupport.supports("employerName",other.text(),other,source));
        assertFalse(EvidenceSupport.supports("employerAddress",otherAddress.text(),otherAddress,source));
    }
    @Test void separateLabelStopsNumericAssociationAndDistantHeaderStillApplies() {
        var cells=List.of(cell("0","Current",0,2),cell("1","YTD",0,3),
            cell("2","Gross Pay",12,0),cell("3","3200.00",12,2),cell("4","36000.00",12,3),
            cell("5","Loan Amt Paid",12,4),cell("6","17.43",12,5));
        var source=new Source(1,cells);
        assertTrue(EvidenceSupport.supports("grossEarningsYtd","36000.00",cells.get(4),source));
        assertFalse(EvidenceSupport.supports("grossEarningsYtd","17.43",cells.get(6),source));
        assertFalse(EvidenceSupport.supports("grossEarnings","36000.00",cells.get(4),source));
    }
    @Test void splitNetLabelRequiresWholeElement() {
        var e=nativeText("0","Net $ 2428.69 Pay",50,400,180,390);
        var source=new Source(1,List.of(e));
        assertEquals("2428.69",EvidenceSupport.recoverAll("netPay",source).get(0).value().replace("$ ",""));
        var prose=nativeText("1","The net $ 2428.69 Pay estimate",50,300,180,290);
        assertFalse(EvidenceSupport.supports("netPay","2428.69",prose,new Source(1,List.of(prose))));
    }
    private static Map<String,Field<?>> deduction(String name,String current,String ytd) {
        var e=new Element("#/tables/0/data/table_cells/0",1,name);
        var row=new LinkedHashMap<String,Field<?>>();
        row.put("description",new Field<>(name,Status.EXTRACTED,Origin.EXPLICIT,new Evidence(e.id(),1,name),null,100));
        row.put("amount",money(current));row.put("yearToDateAmount",money(ytd));return row;
    }
    private static Field<?> money(String value) {
        return new Field<>(value==null?null:new BigDecimal(value),value==null?Status.MISSING:Status.EXTRACTED,
            value==null?null:Origin.NORMALIZED,null,null,0);
    }
    @Test void partialDeductionEnrichmentKeepsExistingValuesAndRejectsConflicts() {
        var row=deduction("State Tax","59.95",null);
        var rows=new ArrayList<>(List.of(row,deduction("Federal Tax","161.08","2094.04")));
        var evidence=new ArrayList<Map<String,Object>>();
        var ocr=new Element("#/local_ocr/1/15",1,"State Tax 59.95 779.35");
        CollectionExtractor.enrichDeduction(rows,"State Tax",new BigDecimal("59.95"),new BigDecimal("779.35"),ocr,evidence);
        assertEquals(new BigDecimal("59.95"),row.get("amount").value());
        assertEquals(new BigDecimal("779.35"),row.get("yearToDateAmount").value());
        assertEquals(ocr.id(),row.get("yearToDateAmount").evidence().sourceId());
        CollectionExtractor.enrichDeduction(rows,"State Tax",new BigDecimal("60.00"),new BigDecimal("800.00"),ocr,evidence);
        assertNull(row.get("yearToDateAmount").value());
        assertEquals(Status.UNSUPPORTED,row.get("yearToDateAmount").status());
        assertTrue(evidence.stream().anyMatch(e->e.get("kind").equals("PAYROLL_OCR_CONFLICT")));
        CollectionExtractor.enrichDeduction(rows,"Other Tax",new BigDecimal("1"),new BigDecimal("2"),ocr,evidence);
        assertEquals(2,rows.size());
    }
    @Test void missingCurrentAndDuplicateOrAmbiguousOcr() {
        var a=deduction("Health Plan",null,"300.00");
        var b=deduction("Health Plan Plus","20.00",null);
        var rows=new ArrayList<>(List.of(a,b));var evidence=new ArrayList<Map<String,Object>>();
        var ocr=new Element("#/local_ocr/1/1",1,"Health Plan 25.00 300.00");
        CollectionExtractor.enrichDeduction(rows,"Health Plan",new BigDecimal("25.00"),new BigDecimal("300.00"),ocr,evidence);
        CollectionExtractor.enrichDeduction(rows,"Health Plan",new BigDecimal("25.00"),new BigDecimal("300.00"),ocr,evidence);
        assertEquals(new BigDecimal("25.00"),a.get("amount").value());
        assertEquals(1,evidence.size());
        assertNull(b.get("yearToDateAmount").value());
        rows.add(deduction("Health Plan",null,"300.00"));
        CollectionExtractor.enrichDeduction(rows,"Health Plan",new BigDecimal("99.00"),null,ocr,evidence);
        assertEquals(new BigDecimal("25.00"),a.get("amount").value());
        assertNull(rows.get(2).get("amount").value());
    }
    @Test void conflictingOcrCannotReplaceTableValue() {
        var row=deduction("State Tax","59.95","779.35");
        var evidence=new ArrayList<Map<String,Object>>();
        CollectionExtractor.enrichDeduction(List.of(row),"State Tax",new BigDecimal("59.95"),new BigDecimal("799.35"),
            new Element("#/local_ocr/1/1",1,"State Tax 59.95 799.35"),evidence);
        assertEquals(new BigDecimal("779.35"),row.get("yearToDateAmount").value());
        assertEquals("PAYROLL_OCR_CONFLICT",evidence.get(0).get("kind"));
    }
    @Test void conflictingOcrReadingsWithdrawOnlyOcrEnrichment() {
        var row=deduction("State Tax","59.95",null);
        var evidence=new ArrayList<Map<String,Object>>();
        var a=new Element("#/local_ocr/1/1",1,"State Tax 59.95 779.35");
        var b=new Element("#/local_ocr/1/2",1,"State Tax 59.95 799.35");
        CollectionExtractor.enrichDeduction(List.of(row),"State Tax",new BigDecimal("59.95"),new BigDecimal("779.35"),a,evidence);
        CollectionExtractor.enrichDeduction(List.of(row),"State Tax",new BigDecimal("59.95"),new BigDecimal("799.35"),b,evidence);
        CollectionExtractor.enrichDeduction(List.of(row),"State Tax",new BigDecimal("59.95"),new BigDecimal("779.35"),a,evidence);
        assertEquals(new BigDecimal("59.95"),row.get("amount").value());
        assertNull(row.get("yearToDateAmount").value());
        assertEquals(Status.UNSUPPORTED,row.get("yearToDateAmount").status());
    }
    @Test void employeeNameBesideLabelCannotBeEmployerHeading() {
        var employee=nativeText("0","Employee",84,663,127,650);
        var name=nativeText("1","Linda Doe",149,663,190,653);
        var address=nativeText("2","201 Ocean St, Bangor, ME 04401",149,643,278,632);
        var source=new Source(1,List.of(employee,name,address));
        assertFalse(EvidenceSupport.supports("employerName","Linda Doe",name,source));
        assertTrue(EvidenceSupport.recoverAll("employerName",source).isEmpty());
    }
    @Test void emptyDeductionListAndWrongPageCannotEnrich() {
        var evidence=new ArrayList<Map<String,Object>>();
        var ocr=new Element("#/local_ocr/2/1",2,"State Tax 1.00 2.00");
        CollectionExtractor.enrichDeduction(new ArrayList<>(),"State Tax",BigDecimal.ONE,BigDecimal.TWO,ocr,evidence);
        var row=deduction("State Tax","1.00",null);
        CollectionExtractor.enrichDeduction(List.of(row),"State Tax",BigDecimal.ONE,BigDecimal.TWO,ocr,evidence);
        assertNull(row.get("yearToDateAmount").value());assertTrue(evidence.isEmpty());
    }
    @TempDir Path dir;
    @Test void reviewUsesRevisionDespiteTimestampAndStorageOrder() throws Exception {
        var json=new ObjectMapper().findAndRegisterModules();var store=new DiagnosticStore(json,dir);
        UUID id=UUID.randomUUID();store.save(id,Map.of("httpStatus",200,"response",Map.of("extractedDocument",Map.of())));
        Path history=dir.resolve(id+".review");Files.createDirectories(history);
        for(int revision:List.of(3,1,2)) {
            String state=switch(revision){case 1->"IN_PROGRESS";case 2->"REOPENED";default->"REJECTED";};
            json.writeValue(history.resolve(revision+".json").toFile(),Map.of("revision",revision,
                "timestamp",revision==1?"2026-01-01T00:00:01Z":"2026-01-01T00:00:00Z",
                "decisionId",UUID.randomUUID(),"reviewState",state,"kind","LIFECYCLE"));
        }
        var controller=TestReviewRepository.controller(store,json);
        assertEquals("REJECTED",((Map<?,?>)controller.review(id)).get("reviewState"));
    }
    @Test void legacyPrefixAndRepeatedRevisionsAreHandled() throws Exception {
        var json=new ObjectMapper().findAndRegisterModules();var store=new DiagnosticStore(json,dir);
        UUID id=UUID.randomUUID();store.save(id,Map.of("httpStatus",200,"response",Map.of("extractedDocument",Map.of())));
        Path history=dir.resolve(id+".review");Files.createDirectories(history);
        json.writeValue(history.resolve("legacy.json").toFile(),Map.of("timestamp","2026-01-01T00:00:00Z",
            "decisionId","legacy","reviewState","IN_PROGRESS","kind","LIFECYCLE"));
        var controller=TestReviewRepository.controller(store,json);
        var request=new ReviewController.Transition(ReviewController.Lifecycle.REJECT,"reviewed","reviewer");
        UUID key=UUID.randomUUID();
        assertEquals(201,controller.transition(id,request,key,1).getStatusCode().value());
        assertEquals(200,controller.transition(id,request,key,1).getStatusCode().value());
        assertEquals("REJECTED",((Map<?,?>)controller.review(id)).get("reviewState"));
        json.writeValue(history.resolve("duplicate.json").toFile(),Map.of("revision",2,"decisionId","duplicate",
            "timestamp",Instant.now().toString(),"reviewState","IN_PROGRESS"));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->controller.review(id));
    }
}
