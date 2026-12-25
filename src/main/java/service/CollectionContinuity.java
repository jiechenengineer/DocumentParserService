package service;

import java.util.*;
import static service.Domain.*;

/** Checks for source rows left outside the extracted transaction set at table boundaries. */
final class CollectionContinuity {
    private record RowKey(String table,int page,int row) {}
    private record Columns(int date,int description,Set<Integer> amounts) {}
    private static final String DATE="(?i)(?:\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?|[a-z]{3,9} \\d{1,2}(?:,? \\d{4})?)";
    private static final String MONEY="[-+]?\\s*\\$?\\s*(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}-?";
    private static String key(String s) { return s==null?"":s.trim().toLowerCase(Locale.ROOT); }

    static List<Map<String,Object>> possibleGaps(Source source,List<Transaction> transactions) {
        var represented=new HashSet<String>();
        for(Transaction t:transactions) if(t.transactionDate()!=null && t.transactionDate().evidence()!=null)
            represented.add(t.transactionDate().evidence().sourceId());
        var rows=new LinkedHashMap<RowKey,Map<Integer,Element>>();
        for(Element e:source.elements()) {
            if(e==null || e.id()==null || e.row()==null || e.column()==null) continue;
            int cut=e.id().indexOf("/data/table_cells/");
            if(cut<1) continue;
            var k=new RowKey(e.id().substring(0,cut),e.page(),e.row());
            rows.computeIfAbsent(k,x->new TreeMap<>()).put(e.column(),e);
        }
        var headers=new HashMap<RowKey,Columns>();
        for(var entry:rows.entrySet()) {
            Integer date=null,description=null; var amounts=new HashSet<Integer>();
            for(var cell:entry.getValue().entrySet()) {
                String s=key(cell.getValue().text());
                if(s.matches("date|transaction date")) date=cell.getKey();
                if(s.matches("description|details|transaction")) description=cell.getKey();
                if(s.matches("debits?|credits?|withdrawals?|deposits?|amount")) amounts.add(cell.getKey());
            }
            if(date!=null && description!=null && !amounts.isEmpty())
                headers.put(entry.getKey(),new Columns(date,description,Set.copyOf(amounts)));
        }
        var gaps=new ArrayList<Map<String,Object>>();
        for(var entry:rows.entrySet()) {
            RowKey row=entry.getKey();
            Columns columns=null; boolean continuation=false; int best=-1;
            for(var h:headers.entrySet()) {
                RowKey head=h.getKey();
                if(head.table().equals(row.table()) && head.page()==row.page() && head.row()<row.row()
                    && head.row()>best) { columns=h.getValue(); best=head.row(); }
            }
            if(columns==null) {
                // A separate headerless table on the next page is only a candidate for review.
                for(var h:headers.entrySet()) if(h.getKey().page()==row.page()-1) {
                    Columns c=h.getValue(); var cells=entry.getValue();
                    if(cells.containsKey(c.date()) && cells.containsKey(c.description())
                        && c.amounts().stream().anyMatch(i->cells.containsKey(i) &&
                            key(cells.get(i).text()).matches(MONEY))) {
                        if(columns!=null && !columns.equals(c)) { columns=null; break; }
                        columns=c; continuation=true;
                    }
                }
            }
            if(columns==null) continue;
            var cells=entry.getValue(); Element date=cells.get(columns.date()), desc=cells.get(columns.description());
            if(date==null || desc==null || represented.contains(date.id()) ||
                !key(date.text()).matches(DATE) || key(desc.text()).isBlank() ||
                columns.amounts().stream().noneMatch(i->cells.containsKey(i) && key(cells.get(i).text()).matches(MONEY))) continue;
            gaps.add(Map.of("page",row.page(),"tableId",row.table(),"row",row.row(),
                "dateSourceId",date.id(),"descriptionSourceId",desc.id(),
                "reason",continuation?"POSSIBLE_PAGE_CONTINUATION":"UNREPRESENTED_TABLE_ROW"));
        }
        return List.copyOf(gaps);
    }
}
