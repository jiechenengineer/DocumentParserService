package service;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class PhaseOnePointTwentyThreeTest {
    @Test void labeledDayFirstPeriodAndPayDate() {
        var source=new Source(1,List.of(new Element("#/texts/1",1,"Pay Period From: 16/05/2022 To 29/05/2022"),
            new Element("#/texts/2",1,"Payment Date: 31-MAY-2022")));
        var g=new Grounding();var p=g.complete(Type.PAYSTUB,List.of(),source);
        assertEquals("2022-05-16",g.date("startDate",p,source).value().toString());
        assertEquals("2022-05-29",g.date("endDate",p,source).value().toString());
        assertEquals("2022-05-31",g.date("payDate",p,source).value().toString());
    }
    @Test void splitPeriodColumnsRequirePairedLabels() {
        var s=new Source(1,List.of(cell(0,"Pay Period From"),cell(1,"16/05/2022"),
            cell(2,"To"),cell(3,"29/05/2022")));
        var g=new Grounding();var p=g.complete(Type.PAYSTUB,List.of(),s);
        assertEquals("2022-05-16",g.date("startDate",p,s).value().toString());
        assertEquals("2022-05-29",g.date("endDate",p,s).value().toString());
        var noEnd=new Source(1,s.elements().subList(0,2));
        assertNull(g.date("startDate",g.complete(Type.PAYSTUB,List.of(),noEnd),noEnd).value());
    }
    private Element cell(int column,String text) {
        return new Element("#/tables/0/data/table_cells/"+column,1,text,0,column,null);
    }
    @Test void historicalDateDoesNotBecomeCurrentPayDate() {
        var s=new Source(1,List.of(new Element("#/texts/0",1,"Pay Date: 2026-04-06"),
            new Element("#/texts/1",1,"Historical pay date: 2025-01-06")));
        var g=new Grounding();var p=g.complete(Type.PAYSTUB,List.of(),s);
        assertEquals("2026-04-06",g.date("payDate",p,s).value().toString());
    }
    @Test void employerRolesRequireExplicitEvidence() {
        var s=new Source(1,List.of(new Element("#/texts/0",1,"Payroll provider: Example Payroll LLC"),
            new Element("#/texts/1",1,"Employer of record: Example Staffing LLC"),
            new Element("#/texts/2",1,"Employee: Jordan Taylor"),
            new Element("#/texts/3",1,"Benefits administrator: Example Benefits LLC"),
            new Element("#/texts/4",1,"Staffing agency: Other Staffing LLC")));
        var g=new Grounding();var p=g.complete(Type.PAYSTUB,List.of(),s);
        assertEquals("Example Staffing LLC",g.string("employerName",p,s).value());
        var unrelated=new Source(1,List.of(new Element("#/texts/0",1,"Company Name: Example Payroll LLC"),
            new Element("#/texts/1",1,"Payroll provider: Example Payroll LLC")));
        assertNull(g.string("employerName",g.complete(Type.PAYSTUB,List.of(),unrelated),unrelated).value());
    }
    @Test void conflictingEmployerLabelsAbstain() {
        var s=new Source(1,List.of(new Element("#/texts/0",1,"Employer: Example One LLC"),
            new Element("#/texts/1",1,"Employer of record: Example Two LLC")));
        var g=new Grounding();var p=g.complete(Type.PAYSTUB,List.of(),s);
        assertEquals(Status.UNSUPPORTED,g.string("employerName",p,s).status());
    }
    @Test void correspondenceAndCorruptedNamesAreNotEmployerEvidence() {
        var g=new Grounding();
        for(String text:List.of("For questions contact employer: Example Company LLC",
            "Former employer: Example Company LLC","Employer: Examp1e LLC",
            "Payroll provider: Example Payroll LLC","Staffing agency: Example Staffing LLC")) {
            var s=new Source(1,List.of(new Element("#/texts/0",1,text)));
            assertNull(g.string("employerName",g.complete(Type.PAYSTUB,List.of(),s),s).value(),text);
        }
    }
    @Test void repeatedIdenticalEmployerHeadingIsNotACompetingIdentity() {
        var s=new Source(1,List.of(
            new Element("#/texts/0",1,"Example Company LLC",null,null,new Box(40,10,140,20)),
            new Element("#/texts/1",1,"12 Main Street, Boston, MA 02101",null,null,new Box(40,21,180,31)),
            new Element("#/texts/2",1,"Example Company LLC",null,null,new Box(40,100,140,110)),
            new Element("#/texts/3",1,"12 Main Street, Boston, MA 02101",null,null,new Box(40,111,180,121))));
        var g=new Grounding(); var proposals=g.complete(Type.PAYSTUB,List.of(),s);
        assertEquals("Example Company LLC",g.string("employerName",proposals,s).value());
    }
    @Test void ambiguousNumericDateOrderIsWithheld() {
        var g=new Grounding();
        for(String date:List.of("03/08/2022","02/05/2022","4/7/2022")) {
            var s=new Source(1,List.of(new Element("#/texts/0",1,"Pay Date: "+date)));
            assertNull(g.date("payDate",g.complete(Type.PAYSTUB,List.of(),s),s).value(),date);
        }
        for(var pair:List.of(List.of("15/05/2022","2022-05-15"),
                             List.of("05/16/2022","2022-05-16"),
                             List.of("05/05/2022","2022-05-05"))) {
            var s=new Source(1,List.of(new Element("#/texts/0",1,"Pay Date: "+pair.get(0))));
            assertEquals(pair.get(1),g.date("payDate",g.complete(Type.PAYSTUB,List.of(),s),s).value().toString());
        }
    }
}
