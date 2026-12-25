package service;

import com.fasterxml.jackson.databind.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOnePointTwoTest {
    private static Element element(JsonNode n) {
        JsonNode b=n.path("box");
        Box box=b.isMissingNode() || b.isNull()?null:new Box(b.path("left").asDouble(),b.path("top").asDouble(),
            b.path("right").asDouble(),b.path("bottom").asDouble());
        return new Element(n.path("id").asText(),n.path("page").asInt(),n.path("text").asText(),
            n.path("row").isNumber()?n.path("row").asInt():null,n.path("column").isNumber()?n.path("column").asInt():null,box);
    }
    @TestFactory Stream<DynamicTest> replayEveryPhase11Failure() throws Exception {
        JsonNode root=new ObjectMapper().readTree(getClass().getResourceAsStream("/phase11-failure-replay.json"));
        List<DynamicTest> tests=new ArrayList<>();
        root.fields().forEachRemaining(doc -> doc.getValue().path("fields").fields().forEachRemaining(field ->
            tests.add(DynamicTest.dynamicTest(doc.getKey()+"/"+field.getKey(),()->{
                List<Element> elements=new ArrayList<>();
                doc.getValue().path("elements").forEach(e->elements.add(element(e)));
                Source s=new Source(10,elements);
                List<Proposal> proposals=new ArrayList<>();
                field.getValue().path("candidates").forEach(c->proposals.add(new Proposal(c.path("path").asText(),
                    c.path("value").asText(),c.path("sourceId").asText())));
                String path=field.getKey();
                var g=new Grounding(); // Numeric evidence is unavailable in a replay without the image.
                var completed=g.complete(Type.valueOf(doc.getValue().path("type").asText()),proposals,s);
                Field<?> result=EvidenceSupport.MONEY.contains(path) ? g.money(path,completed,s)
                    : Set.of("startDate","endDate","payDate").contains(path) ? g.date(path,completed,s)
                    : g.string(path,completed,s);
                if(result.status()==Status.EXTRACTED) {
                    String expected=field.getValue().path("expected").asText();
                    if(result.value() instanceof BigDecimal n) assertEquals(0,n.compareTo(new BigDecimal(expected)));
                    else assertEquals(expected.toLowerCase(Locale.ROOT),result.value().toString().toLowerCase(Locale.ROOT));
                }
                assertFalse(g.diagnostics().get(path).candidates().isEmpty());
            }))));
        assertEquals(24,tests.size(),"21 semantic and 3 OCR failures must remain covered");
        return tests.stream();
    }
    private Element at(String id,String text,double x,double y,double w) {
        return new Element(id,1,text,null,null,new Box(x,y,x+w,y+10));
    }
    @Test void currentAndYtdColumnsRequireHeaders() {
        var s=new Source(1,List.of(at("h1","Current",200,10,40),at("h2","YTD",300,10,30),
            at("l","Gross Pay",10,50,50),at("v","123.45",200,50,40),at("y","987.65",300,50,30)));
        assertTrue(EvidenceSupport.supports("grossEarnings","123.45",s.elements().get(3),s));
        assertFalse(EvidenceSupport.supports("grossEarnings","987.65",s.elements().get(4),s));
        assertTrue(EvidenceSupport.supports("grossEarningsYtd","987.65",s.elements().get(4),s));
    }
    @Test void loneYtdCellCannotBecomeCurrentPay() {
        var s=new Source(1,List.of(at("h","YTD",200,10,40),at("l","Net Pay",10,50,50),
            at("v","123.45",200,50,40)));
        assertFalse(EvidenceSupport.supports("netPay","123.45",s.elements().get(2),s));
        assertTrue(EvidenceSupport.supports("netPayYtd","123.45",s.elements().get(2),s));
    }
    @Test void categoricalCaseIsNormalizedWithoutChangingEvidence() {
        var s=sourceForCase("Account Type: CHECKING");
        var g=new Grounding();
        var f=g.string("accountType",List.of(new Proposal("accountType","CHECKING","#/texts/0")),s);
        assertEquals("checking",f.value());
        assertEquals(Origin.NORMALIZED,f.origin());
        assertEquals("Account Type: CHECKING",f.evidence().quote());
    }
    private Source sourceForCase(String text) {
        return new Source(1,List.of(new Element("#/texts/0",1,text)));
    }
    @Test void boundedLabelsAndUnrelatedColumns() {
        var s=new Source(1,List.of(new Element("#/texts/0",1,"Account Type: Checking (USD)"),
            new Element("#/texts/1",1,"Employee Jane Jones Address 679 Congress St")));
        var g=new Grounding();
        assertEquals("checking",g.string("accountType",g.complete(Type.BANK_STATEMENT,List.of(),s),s).value());
        assertEquals("Jane Jones",g.string("employeeName",g.complete(Type.PAYSTUB,List.of(),s),s).value());
    }
    @Test void missingDigitsAndDecimalErrorsNeverCorrect() {
        var e=new Element("#/texts/0",1,"Net Pay: 67.81");
        var s=new Source(1,List.of(e));
        var g=new Grounding(NumericVerifier.fromPages(Map.of(1,"Net Pay: 678.10")));
        var f=g.money("netPay",List.of(new Proposal("netPay","67.81",e.id())),s);
        assertEquals(Status.UNREADABLE,f.status());
        assertTrue(f.ocrAssessment().indicators().contains("POSSIBLE_DIGIT_OMISSION"));
        var decimal=new Grounding(NumericVerifier.fromPages(Map.of(1,"Net Pay: 678.81")));
        var d=decimal.money("netPay",List.of(new Proposal("netPay","67881",e.id())),
            new Source(1,List.of(new Element(e.id(),1,"Net Pay: 67881"))));
        assertEquals(Status.UNREADABLE,d.status());
        assertTrue(d.ocrAssessment().indicators().contains("POSSIBLE_DECIMAL_POINT_ERROR"));
    }
    @Test void imageTitleAloneAndConflictingStructuresAbstain() {
        var classifier=new DocumentClassifier();
        var title=at("#/local_ocr/1/0","Sample Bank Statement",10,10,100);
        var page=new PageOcr.Page(1,600,800,"",List.of(title),"READ");
        assertEquals(DocumentClassifier.Outcome.AMBIGUOUS,classifier.classifyImage(page).outcome());
        var both=new PageOcr.Page(1,600,800,"",List.of(title,
            at("1","Account Number",10,50,100),at("2","Opening Balance",10,70,100),
            at("3","Earnings Statement",10,15,100),at("4","Pay Date",10,90,100),
            at("5","Gross Pay",10,110,100)),"READ");
        assertEquals(DocumentClassifier.Outcome.AMBIGUOUS,classifier.classifyImage(both).outcome());
    }
    @Test @EnabledIfEnvironmentVariable(named="PARSER_OCR_EXECUTABLE",matches=".+")
    void realDegradedImagesHaveStructuralEvidence() throws Exception {
        for(var pair:Map.of("bank_02",Type.BANK_STATEMENT,"paystub_01",Type.PAYSTUB).entrySet()) {
            byte[] pdf=Files.readAllBytes(Path.of("starter-pack/pdf/"+pair.getKey()+".pdf"));
            var page=new PageOcr(pdf).page(1);
            var classification=new DocumentClassifier().classifyImage(page);
            assertEquals(pair.getValue(),classification.type(),classification+" height="+page.height()+" titles="+page.elements().stream()
                .filter(e->e.text().contains("Statement") || e.text().contains("statement")).toList());
        }
    }
}
