package service;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class GroundingExtendedTest {
    private final Grounding g=TestData.grounding();
    private final Source s=new Source(2,List.of(new Element("x",2,"Pay date 2026-01-31"),
        new Element("y",1,"Gross Pay $2,500.00")));

    @Test void dateRetainsEvidenceAndOrigin() {
        var f=g.date("payDate",List.of(new Proposal("payDate","2026-01-31","x")),s);
        assertEquals(LocalDate.of(2026,1,31),f.value());
        assertEquals(Origin.NORMALIZED,f.origin());
        assertEquals(new Evidence("x",2,"Pay date 2026-01-31"),f.evidence());
    }
    @Test void stringIsExplicit() {
        var f=g.string("grossEarnings",List.of(new Proposal("grossEarnings","$2,500.00","y")),s);
        assertEquals(Origin.EXPLICIT,f.origin());
    }
    @Test void invalidDateIsUnsupported() {
        var f=g.date("payDate",List.of(new Proposal("payDate","Gross","y")),s);
        assertEquals(Status.UNSUPPORTED,f.status());
        assertNull(f.value());
    }
    @Test void wrongSourceAndConflictingCandidatesAreUnsupported() {
        assertEquals(Status.UNSUPPORTED,g.money("gross",List.of(new Proposal("gross","$2,500.00","x")),s).status());
        assertEquals(Status.UNSUPPORTED,g.string("x",List.of(new Proposal("x","Gross","y"),
            new Proposal("x","Pay","x")),s).status());
    }
    @Test void nullProposalAndUnrelatedFieldsDoNotProduceValues() {
        var f=g.string("name",Arrays.asList(null,new Proposal("other","Gross","y")),s);
        assertEquals(Status.MISSING,f.status());
        assertNull(f.value());
    }
    @Test void missingReferenceAndBlankValueAreUnsupported() {
        assertEquals(Status.UNSUPPORTED,g.string("x",List.of(new Proposal("x","Gross",null)),s).status());
        assertEquals(Status.UNSUPPORTED,g.string("x",List.of(new Proposal("x"," ","y")),s).status());
    }
}
