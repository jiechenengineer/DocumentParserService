package service;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class GroundingTest {
    private final Grounding grounding=TestData.grounding();
    private final Source source=new Source(1,List.of(new Element("t1",1,"Gross Pay $1,234.50")));
    @Test void normalizesPrintedAmount() {
        var f=grounding.money("grossEarnings",List.of(new Proposal("grossEarnings","$1,234.50","t1")),source);
        assertEquals("1234.50",f.value().toPlainString());
        assertEquals(Status.EXTRACTED,f.status());
        assertEquals("t1",f.evidence().sourceId());
    }
    @Test void rejectsUnprintedValue() {
        var f=grounding.money("grossEarnings",List.of(new Proposal("grossEarnings","999","t1")),source);
        assertNull(f.value());
        assertEquals(Status.UNSUPPORTED,f.status());
    }
    @Test void missingIsNotZero() {
        var f=grounding.money("grossEarnings",List.of(),source);
        assertNull(f.value());
        assertEquals(Status.MISSING,f.status());
    }
}
