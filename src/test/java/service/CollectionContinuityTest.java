package service;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static service.Domain.*;

class CollectionContinuityTest {
    private Element cell(String table,int page,int row,int col,String text) {
        return new Element("#/tables/"+table+"/data/table_cells/"+row+"-"+col,page,text,row,col,null);
    }
    @Test void detectsUnrepresentedHeaderlessContinuationWithoutInventingRows() {
        var cells=List.of(cell("a",1,0,0,"Date"),cell("a",1,0,1,"Description"),cell("a",1,0,2,"Debit"),
            cell("a",1,1,0,"04/03/2025"),cell("a",1,1,1,"Fare"),cell("a",1,1,2,"10.00"),
            cell("b",2,0,0,"04/04/2025"),cell("b",2,0,1,"Fare"),cell("b",2,0,2,"20.00"));
        var date=new Field<>(java.time.LocalDate.parse("2025-04-03"),Status.EXTRACTED,Origin.EXPLICIT,
            new Evidence(cells.get(3).id(),1,"04/03/2025"),null,100);
        var row=new Transaction(date,null,null,null);
        var gaps=CollectionContinuity.possibleGaps(new Source(2,cells),List.of(row));
        assertEquals(1,gaps.size());
        assertEquals("POSSIBLE_PAGE_CONTINUATION",gaps.get(0).get("reason"));
        assertEquals(2,gaps.get(0).get("page"));
    }
    @Test void unrelatedTablesDoNotImplyTransactionGaps() {
        var cells=List.of(cell("a",1,0,0,"Date"),cell("a",1,0,1,"Notes"),
            cell("a",1,1,0,"04/03/2025"),cell("a",1,1,1,"10.00"));
        assertTrue(CollectionContinuity.possibleGaps(new Source(1,cells),List.of()).isEmpty());
    }
}
