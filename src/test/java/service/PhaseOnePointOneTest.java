package service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOnePointOneTest {
    private Source source(String... text) {
        List<Element> elements=new ArrayList<>();
        for(int i=0;i<text.length;i++) elements.add(new Element("#/texts/"+i,1,text[i]));
        return new Source(1,elements);
    }
    private Field<String> institution(Grounding g,Source s,String value,String id) {
        return g.string("institutionName",List.of(new Proposal("institutionName",value,id)),s);
    }
    @Test void regulatoryProseDoesNotLabelInstitutions() {
        var g=new Grounding();
        for(String name:List.of("Pine Federal Credit Union","Atlantic Coast Savings")) {
            var s=source(name+" is a Member FDIC institution. Equal Housing Lender.");
            assertEquals(Status.UNSUPPORTED,institution(g,s,name,"#/texts/0").status());
            assertEquals(Status.UNSUPPORTED,institution(g,s,". Equal Housing Lender.","#/texts/0").status());
            assertTrue(EvidenceSupport.recoverAll("institutionName",s).isEmpty());
        }
    }
    @Test void explicitInstitutionLabelAndUnrelatedValue() {
        var g=new Grounding();
        var s=source("Bank Name: Pine Federal Credit Union","Account Holder: Jane Jones");
        assertEquals(Status.EXTRACTED,institution(g,s,"Pine Federal Credit Union","#/texts/0").status());
        assertEquals(Status.UNSUPPORTED,institution(g,s,"Jane Jones","#/texts/1").status());
    }
    @Test void conflictingInstitutionNamesRetainBothCandidates() {
        var g=new Grounding();
        var s=source("Bank Name: Pine Federal Credit Union","Bank Name: Atlantic Coast Savings");
        var p=g.complete(Type.BANK_STATEMENT,List.of(),s);
        assertEquals(Status.UNSUPPORTED,g.string("institutionName",p,s).status());
        var d=g.diagnostics().get("institutionName");
        assertEquals("CONFLICTING_SUPPORTED_CANDIDATES",d.reason());
        assertEquals(2,d.candidates().size());
    }
    @Test void employerPaidBenefitsHeadingIsNotAnEmployerName() {
        var g=new Grounding();
        assertEquals(Status.UNSUPPORTED,g.string("employerName",List.of(
            new Proposal("employerName","Paid Benefits","#/texts/0")),source("Employer Paid Benefits")).status());
        assertEquals(Status.UNSUPPORTED,g.string("employerName",List.of(
            new Proposal("employerName","Paid Benefits","#/texts/0")),source("Employer: Paid Benefits")).status());
        assertEquals("Acme Corp",g.string("employerName",List.of(
            new Proposal("employerName","Acme Corp","#/texts/0")),source("Employer: Acme Corp")).value());
    }
    @Test void modelCannotHideAnotherExplicitInstitutionCandidate() {
        var g=new Grounding();
        var s=source("Bank Name: Pine Federal Credit Union","Bank Name: Atlantic Coast Savings");
        var p=g.complete(Type.BANK_STATEMENT,List.of(
            new Proposal("institutionName","Pine Federal Credit Union","#/texts/0")),s);
        assertEquals(Status.UNSUPPORTED,g.string("institutionName",p,s).status());
        assertEquals("CONFLICTING_SUPPORTED_CANDIDATES",g.diagnostics().get("institutionName").reason());
    }
    @Test void labelsAndTableCoordinatesDistinguishEmployerAndEmployee() {
        var s=new Source(1,List.of(
            new Element("#/tables/0/data/table_cells/0",1,"Company Name",0,0,null),
            new Element("#/tables/0/data/table_cells/1",1,"University of Florida",0,1,null),
            new Element("#/tables/0/data/table_cells/2",1,"Employee",1,0,null),
            new Element("#/tables/0/data/table_cells/3",1,"John Deer",1,1,null)));
        var g=new Grounding();
        var p=List.of(new Proposal("employeeName","University of Florida","#/tables/0/data/table_cells/1"),
            new Proposal("employeeName","John Deer","#/tables/0/data/table_cells/3"));
        assertEquals("John Deer",g.string("employeeName",p,s).value());
        assertEquals(2,g.diagnostics().get("employeeName").candidates().size());
        assertNotNull(g.diagnostics().get("employeeName").candidates().get(0).rejectionReason());
        assertEquals(Status.UNSUPPORTED,g.string("employerName",List.of(
            new Proposal("employerName","John Deer","#/tables/0/data/table_cells/3")),s).status());
    }
    @Test void conflictingValidPeopleAreNotArbitrarilySelected() {
        var g=new Grounding();
        var s=source("Employee: Jane Jones","Employee: Mary Jones");
        var p=g.complete(Type.PAYSTUB,List.of(),s);
        assertEquals(Status.UNSUPPORTED,g.string("employeeName",p,s).status());
        assertEquals("CONFLICTING_SUPPORTED_CANDIDATES",g.diagnostics().get("employeeName").reason());
    }
    @Test void addedOcrDigitIsNeverVerified() {
        // The supplied paystub_02 image shows Net Pay $678.81.
        assertTrue(Files.isRegularFile(Path.of("starter-pack/documents/paystub_02.png")));
        var g=new Grounding(NumericVerifier.fromPages(Map.of(1,"Net Pay: $678.81")));
        var s=source("Net Pay: 8678.81");
        var f=g.money("netPay",List.of(new Proposal("netPay","8678.81","#/texts/0")),s);
        assertEquals(Status.UNREADABLE,f.status());
        assertNull(f.value());
        assertEquals(new BigDecimal("8678.81"),f.ocrAssessment().normalizedValue());
        assertEquals("8678.81",f.ocrAssessment().rawText());
        assertTrue(f.ocrAssessment().indicators().contains("POSSIBLE_DIGIT_ADDITION"));
        assertEquals("#/texts/0",f.evidence().sourceId());
    }
    @Test void substitutionAndUnavailableReferenceRequireReview() {
        var s=source("Net Pay: 678.91");
        var p=List.of(new Proposal("netPay","678.91","#/texts/0"));
        var g=new Grounding(NumericVerifier.fromPages(Map.of(1,"Net Pay: $678.81")));
        assertTrue(g.money("netPay",p,s).ocrAssessment().indicators().contains("POSSIBLE_DIGIT_SUBSTITUTION"));
        assertEquals(Status.UNREADABLE,new Grounding().money("netPay",p,s).status());
        var verified=new Grounding(NumericVerifier.fromPages(Map.of(1,"Net Pay: $678.91")));
        assertEquals(Status.EXTRACTED,verified.money("netPay",p,s).status());
    }
    @Test void allDevelopmentClassificationSnapshots() throws Exception {
        var json=new ObjectMapper();
        var root=json.readTree(getClass().getResourceAsStream("/classification-ocr-snapshots.json"));
        assertEquals(12,root.size());
        var classifier=new DocumentClassifier();
        var names=root.fieldNames();
        while(names.hasNext()) {
            String name=names.next();
            List<Element> elements=new ArrayList<>();
            for(var n:root.path(name)) elements.add(new Element(n.path("id").asText(),n.path("page").asInt(),n.path("text").asText()));
            var result=classifier.classify(new Source(1,elements));
            if(name.equals("bank_02") || name.equals("paystub_01"))
                assertEquals(DocumentClassifier.Outcome.AMBIGUOUS,result.outcome(),name);
            else assertEquals(name.startsWith("bank")?Type.BANK_STATEMENT:Type.PAYSTUB,result.type(),name);
        }
    }
    @Test @EnabledIfEnvironmentVariable(named="PARSER_OCR_EXECUTABLE",matches=".+")
    void independentlyReadActualPaystubImage() throws Exception {
        byte[] pdf=Files.readAllBytes(Path.of("starter-pack/pdf/paystub_02.pdf"));
        var check=NumericVerifier.forPdf(pdf);
        var result=check.verify("netPay","8678.81",new BigDecimal("8678.81"),new Element("#/texts/7",1,"8678.81"));
        assertNotEquals("VERIFIED",result.verification());
        assertTrue(result.indicators().contains("OCR_NUMERIC_MISMATCH"),result.toString());
    }
}
