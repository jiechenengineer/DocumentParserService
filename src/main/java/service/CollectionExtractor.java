package service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.DateTimeException;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.MatchResult;
import org.springframework.stereotype.Component;
import static service.Domain.*;

/** Extracts repeated records only from Docling tables with identifiable column headers. */
@Component
class CollectionExtractor {
    record Result(List<Transaction> transactions, List<Map<String,Field<?>>> earnings,
                  List<Map<String,Field<?>>> deductions, List<Map<String,Field<?>>> contributions,
                  Map<String,Object> assessment) {}
    private record Table(String id, List<Element> cells) {}
    private static final Pattern AMOUNT=Pattern.compile("\\$?\\s*-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{2})?-?");
    private static final Pattern TEXT_TX_LINE=Pattern.compile("^(\\d{1,2}/\\d{1,2}/\\d{2,4})\\s+\\|?\\s*(.+)$");
    private static final Pattern TEXT_TX_MONEY=Pattern.compile("(?<![\\p{Alnum}#])-?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}-?(?!\\d)");

    Result extract(Type type, Source source) {
        LocalDate periodStart=periodDate("startDate",source), periodEnd=periodDate("endDate",source);
        var tables=tables(source.elements());
        var transactions=new ArrayList<Transaction>();
        var earnings=new ArrayList<Map<String,Field<?>>>();
        var deductions=new ArrayList<Map<String,Field<?>>>();
        var contributions=new ArrayList<Map<String,Field<?>>>();
        var seenTransactions=new HashSet<String>();
        var seenItems=new HashSet<String>();
        var tableResults=new ArrayList<Map<String,Object>>();
        int recognized=0, malformed=0, unresolvedRows=0, ocrUncertainRows=0;
        for(Table table:tables) {
            if(type==Type.BANK_STATEMENT) {
                var headers=transactionHeaders(table);
                if(headers.isEmpty()) continue;
                recognized++;
                int before=transactions.size();
                for(var header:headers) {
                    for(var row:rows(table,header.row()+1)) {
                        if(isTransactionHeader(row)) continue;
                        Map<Integer,Element> cells=byColumn(row);
                        Element description=cells.get(header.description());
                        Element date=cells.get(header.date());
                        Element debit=cells.get(header.debit());
                        Element credit=cells.get(header.credit());
                        Element amount=cells.get(header.amount());
                        if(description==null || description.text().isBlank()) continue;
                        boolean debitPresent=amount!=null && header.amountKind().equals("DEBIT");
                        boolean creditPresent=amount!=null && header.amountKind().equals("CREDIT");
                        if(debit!=null && isMoney(debit.text())) { amount=debit; debitPresent=true; creditPresent=false; }
                        else if(credit!=null && isMoney(credit.text())) { amount=credit; debitPresent=false; creditPresent=true; }
                        else if(amount!=null && !isMoney(amount.text())) amount=null;
                        if(amount==null) continue;
                        BigDecimal numeric=parseMoney(amount.text());
                        if(numeric==null) { malformed++; continue; }
                        String descriptionText=description.text().toLowerCase(Locale.ROOT);
                        String direction=debitPresent ? "DEBIT" : creditPresent ? "CREDIT" :
                            amount.text().trim().endsWith("-") || amount.text().trim().startsWith("-") ? "DEBIT" :
                            descriptionText.matches(".*\\b(deposit|credit|refund|payroll)\\b.*") ? "CREDIT" :
                            descriptionText.matches(".*\\b(withdrawal|debit|purchase|check|payment|fee)\\b.*") ? "DEBIT" : null;
                        LocalDate parsed=parseDate(date==null?null:date.text(),periodStart,periodEnd);
                        if(parsed==null || direction==null) unresolvedRows++;
                        String signature=(date==null?"":date.text().trim())+"|"+description.text().trim()+"|"+
                            numeric.stripTrailingZeros()+"|"+direction;
                        if(!seenTransactions.add(signature)) continue;
                        transactions.add(new Transaction(field(parsed,parsed==null?Status.UNSUPPORTED:Status.EXTRACTED,date,
                                date==null?null:"TABLE_DATE"),
                            field(description.text().trim(),Status.EXTRACTED,description,"TABLE_DESCRIPTION"),
                            field(numeric,Status.EXTRACTED,amount,"TABLE_AMOUNT"),
                            field(direction,direction==null?Status.UNSUPPORTED:Status.EXTRACTED,amount,"TABLE_DEBIT_CREDIT_COLUMN")));
                    }
                }
                tableResults.add(Map.of("tableId",table.id(),"kind","TRANSACTIONS","rowsExtracted",transactions.size()-before,
                    "status",malformed==0 && unresolvedRows==0?"ASSESSED":"INCOMPLETE"));
            } else {
                var sections=paystubSections(table);
                if(sections.isEmpty()) continue;
                recognized++;
                int before=earnings.size()+deductions.size()+contributions.size();
                for(var section:sections) {
                    for(var row:rows(table,section.headerRow()+1)) {
                        if(row.get(0).row()>=section.endRow()) break;
                        if(isPaystubHeader(row)) continue;
                        Map<Integer,Element> cells=byColumn(row);
                        Element description=cells.get(section.descriptionCol());
                        if(description==null || description.text().isBlank() || isSectionLabel(description.text())
                            || isSummaryRow(description.text())) continue;
                        Element amount=firstMoney(cells.get(section.currentCol()));
                        Element ytd=firstMoney(cells.get(section.ytdCol()));
                        if(amount==null && ytd==null) continue;
                        String signature=section.kind()+"|"+description.text().trim()+"|"+
                            (amount==null?"":amount.text().trim())+"|"+(ytd==null?"":ytd.text().trim());
                        if(!seenItems.add(signature)) continue;
                        Map<String,Field<?>> item=new LinkedHashMap<>();
                        item.put("description",field(description.text().trim(),Status.EXTRACTED,description,"TABLE_DESCRIPTION"));
                        item.put("amount",amount==null?missingMoney():field(parseMoney(amount.text()),Status.EXTRACTED,amount,"TABLE_CURRENT_AMOUNT"));
                        item.put("yearToDateAmount",ytd==null?missingMoney():field(parseMoney(ytd.text()),Status.EXTRACTED,ytd,"TABLE_YTD_AMOUNT"));
                        switch(section.kind()) {
                            case "EARNINGS" -> earnings.add(item);
                            case "DEDUCTIONS" -> deductions.add(item);
                            default -> contributions.add(item);
                        }
                    }
                }
                int after=earnings.size()+deductions.size()+contributions.size();
                tableResults.add(Map.of("tableId",table.id(),"kind","PAYSTUB_LINE_ITEMS","rowsExtracted",after-before,
                    "status",malformed==0?"ASSESSED":"INCOMPLETE"));
            }
        }
        if(type==Type.BANK_STATEMENT && recognized==0) {
            int before=transactions.size();
            int candidateLines=0;
            for(Element element:source.elements()) {
                if(element==null || element.id()==null || !element.id().startsWith("#/local_ocr/")
                    || element.text()==null) continue;
                var match=TEXT_TX_LINE.matcher(element.text().trim());
                if(!match.matches()) continue;
                String dateText=match.group(1), tail=match.group(2).trim();
                var amounts=TEXT_TX_MONEY.matcher(tail); var matches=new ArrayList<MatchResult>();
                while(amounts.find()) matches.add(amounts.toMatchResult());
                if(matches.size()!=2) continue;
                candidateLines++;
                if(element.confidence()==null || element.confidence()<85) {
                    ocrUncertainRows++; unresolvedRows++; continue;
                }
                String description=tail.substring(0,matches.get(0).start()).replace("|","").trim();
                if(description.isBlank() || description.toLowerCase(Locale.ROOT).contains("opening balance")) continue;
                String rawAmount=matches.get(0).group();
                BigDecimal value=parseMoney(rawAmount);
                if(value==null) { malformed++; continue; }
                String lower=description.toLowerCase(Locale.ROOT);
                String direction=rawAmount.trim().startsWith("-") || rawAmount.trim().endsWith("-") ? "DEBIT" :
                    lower.matches(".*\\b(deposit|credit|refund|payroll)\\b.*") ? "CREDIT" :
                    lower.matches(".*\\b(withdrawal|debit|purchase|check|payment|fee)\\b.*") ? "DEBIT" : null;
                LocalDate date=parseDate(dateText,periodStart,periodEnd);
                if(date==null || direction==null) unresolvedRows++;
                String signature=dateText+"|"+description+"|"+value.stripTrailingZeros()+"|"+direction;
                if(!seenTransactions.add(signature)) continue;
                transactions.add(new Transaction(field(date,date==null?Status.UNSUPPORTED:Status.EXTRACTED,element,"OCR_LINE_DATE"),
                    field(description,Status.EXTRACTED,element,"OCR_LINE_DESCRIPTION"),
                    field(value,Status.EXTRACTED,element,"OCR_LINE_AMOUNT"),
                    field(direction,direction==null?Status.UNSUPPORTED:Status.EXTRACTED,element,"OCR_LINE_DESCRIPTION_DIRECTION")));
            }
            if(candidateLines>0) {
                recognized++;
                tableResults.add(Map.of("kind","OCR_TEXT_TRANSACTIONS","rowsExtracted",transactions.size()-before,
                    "status",unresolvedRows==0?"ASSESSED":"INCOMPLETE"));
            }
        }
        boolean applicable=type==Type.BANK_STATEMENT || type==Type.PAYSTUB;
        boolean parsedWithoutKnownErrors=recognized>0 && malformed==0 && unresolvedRows==0;
        String status=!applicable?"NOT_APPLICABLE":recognized==0?"UNKNOWN":malformed>0 || unresolvedRows>0
            ?"INCOMPLETE":"UNKNOWN";
        var assessment=new LinkedHashMap<String,Object>();
        assessment.put("status",status); assessment.put("recognizedTables",recognized);
        assessment.put("extractionStatus",recognized==0?"NO_RECOGNIZED_TABLE":parsedWithoutKnownErrors
            ?"ROWS_EXTRACTED":"ROWS_EXTRACTED_WITH_UNRESOLVED_VALUES");
        assessment.put("malformedAmounts",malformed); assessment.put("unresolvedRows",unresolvedRows);
        assessment.put("ocrUncertainRows",ocrUncertainRows);
        assessment.put("transactionCount",transactions.size()); assessment.put("otherEarningsCount",earnings.size());
        assessment.put("deductionCount",deductions.size()); assessment.put("employerContributionCount",contributions.size());
        assessment.put("tables",List.copyOf(tableResults)); assessment.put("completenessVerified",false);
        assessment.put("completenessLimit","Structured rows are retained with evidence, but table-row and document-level completeness are not independently verified; unstructured line items require review.");
        return new Result(List.copyOf(transactions),List.copyOf(earnings),List.copyOf(deductions),
            List.copyOf(contributions),assessment);
    }

    private record TxHeader(int row,int date,int description,int debit,int credit,int amount,String amountKind) {}
    private record PayHeader(int headerRow,int endRow,int descriptionCol,int currentCol,int ytdCol,String kind) {}
    private static List<Table> tables(List<Element> elements) {
        var groups=new LinkedHashMap<String,List<Element>>();
        for(Element e:elements) if(e!=null && e.row()!=null && e.column()!=null && e.id()!=null) {
            int index=e.id().indexOf("/data/table_cells/");
            if(index>0) groups.computeIfAbsent(e.id().substring(0,index),k->new ArrayList<>()).add(e);
        }
        return groups.entrySet().stream().map(e->new Table(e.getKey(),e.getValue().stream()
            .sorted(Comparator.comparing(Element::page).thenComparing(Element::row).thenComparing(Element::column)).toList())).toList();
    }
    private static List<List<Element>> rows(Table table,int afterRow) {
        var out=new ArrayList<List<Element>>();
        var groups=new TreeMap<Integer,List<Element>>();
        for(Element e:table.cells()) if(e.row()>=afterRow) groups.computeIfAbsent(e.row(),k->new ArrayList<>()).add(e);
        groups.values().forEach(r->out.add(r.stream().sorted(Comparator.comparing(Element::column)).toList()));
        return out;
    }
    private static Map<Integer,Element> byColumn(List<Element> row) {
        var out=new HashMap<Integer,Element>(); row.forEach(e->out.put(e.column(),e)); return out;
    }
    private static String headerKey(String text) { return text==null?"":text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+"," ").trim(); }
    private static List<TxHeader> transactionHeaders(Table table) {
        var out=new ArrayList<TxHeader>();
        var rows=new TreeMap<Integer,List<Element>>(); table.cells().forEach(e->rows.computeIfAbsent(e.row(),k->new ArrayList<>()).add(e));
        for(var entry:rows.entrySet()) {
            Map<Integer,Element> cells=byColumn(entry.getValue()); int date=-1,desc=-1,debit=-1,credit=-1,amount=-1; String kind="";
            for(var cell:cells.entrySet()) { String h=headerKey(cell.getValue().text()); int c=cell.getKey();
                if(h.matches("date|transaction date")) date=c;
                if(h.matches("description|transaction|details")) desc=c;
                if(h.matches("debits?|withdrawals?")) debit=c;
                if(h.matches("credits?|deposits?")) credit=c;
                if(h.matches("amount|transaction amount")) { amount=c; kind="AMOUNT"; }
            }
            if(date>=0 && desc>=0 && (debit>=0 || credit>=0 || amount>=0)) {
                out.add(new TxHeader(entry.getKey(),date,desc,debit,credit,amount,kind));
                for(var cell:cells.entrySet()) {String h=headerKey(cell.getValue().text());
                    if(h.matches("debits?|withdrawals?")) kind="DEBIT";
                    if(h.matches("credits?|deposits?")) kind="CREDIT";}
                out.set(out.size()-1,new TxHeader(entry.getKey(),date,desc,debit,credit,amount,kind));
            }
        }
        return out;
    }
    private static boolean isTransactionHeader(List<Element> row) {
        String text=row.stream().map(Element::text).map(CollectionExtractor::headerKey).reduce("",(a,b)->a+" "+b);
        return text.matches(".*\\bdate\\b.*\\bdescription\\b.*") && text.matches(".*\\b(amount|debits|credits|withdrawals|deposits)\\b.*");
    }
    private static List<PayHeader> paystubSections(Table table) {
        var rows=new TreeMap<Integer,List<Element>>(); table.cells().forEach(e->rows.computeIfAbsent(e.row(),k->new ArrayList<>()).add(e));
        String section=""; var out=new ArrayList<PayHeader>();
        for(var entry:rows.entrySet()) {
            var cells=byColumn(entry.getValue());
            for(Element e:entry.getValue()) if(isSectionLabel(e.text())) section=sectionKind(e.text());
            int desc=-1,current=-1,ytd=-1;
            for(var cell:cells.entrySet()) {String h=headerKey(cell.getValue().text()); int c=cell.getKey();
                if(h.matches("description|earnings|deductions|item|tax")) desc=c;
                if(h.matches("amount|current|this period|current amount")) current=c;
                if(h.matches("ytd|year to date|total to date|ytd amount")) ytd=c;
            }
            if(desc>=0 && (current>=0 || ytd>=0)) out.add(new PayHeader(entry.getKey(),Integer.MAX_VALUE,desc,current,ytd,
                section.isBlank()?"EARNINGS":section));
        }
        for(int i=0;i<out.size();i++) {
            PayHeader h=out.get(i); int end=i+1<out.size()?out.get(i+1).headerRow():Integer.MAX_VALUE;
            out.set(i,new PayHeader(h.headerRow(),end,h.descriptionCol(),h.currentCol(),h.ytdCol(),h.kind()));
        }
        return out;
    }
    private static boolean isPaystubHeader(List<Element> row) {
        String text=row.stream().map(Element::text).map(CollectionExtractor::headerKey).reduce("",(a,b)->a+" "+b);
        return text.matches(".*\\b(description|earnings|deductions)\\b.*") && text.matches(".*\\b(amount|current|ytd|year to date|this period)\\b.*");
    }
    private static boolean isSectionLabel(String text) { return headerKey(text).matches(
        "earnings|deductions|pre tax deductions|pre tax deduction|post tax deductions|post tax deduction|taxes|taxes withheld|contributions|benefits|employer paid benefits|other benefits and information"); }
    private static boolean isSummaryRow(String text) {
        String h=headerKey(text);
        return h.matches("gross pay|net pay|total|total earnings|total deductions|total taxes|paycheck summary|gross earnings|year to date totals");
    }
    private static String sectionKind(String text) { String h=headerKey(text);
        if(h.contains("contribution")||h.contains("benefit")) return "CONTRIBUTIONS";
        if(h.contains("deduction")||h.contains("tax")) return "DEDUCTIONS";
        return "EARNINGS";
    }
    private static boolean isMoney(String text) { return text!=null && AMOUNT.matcher(text.trim()).matches(); }
    private static Element firstMoney(Element e) { return e!=null && isMoney(e.text())?e:null; }
    private static BigDecimal parseMoney(String raw) { if(raw==null) return null; try {
        String s=raw.replace("$","").replace(",","").trim(); boolean trailing=s.endsWith("-");
        if(trailing) s="-"+s.substring(0,s.length()-1); return new BigDecimal(s);
    } catch(NumberFormatException ex) { return null; } }
    private static LocalDate parseDate(String raw,LocalDate periodStart,LocalDate periodEnd) {
        if(raw==null) return null; String s=raw.trim();
        for(DateTimeFormatter f:List.of(DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("M/d/uuuu"),DateTimeFormatter.ofPattern("M/d/uu"),
            DateTimeFormatter.ofPattern("MMM d, uuuu",Locale.US),DateTimeFormatter.ofPattern("MMMM d, uuuu",Locale.US)))
            try { return LocalDate.parse(s,f); } catch(DateTimeParseException ignored) { }
        if(periodStart!=null && periodEnd!=null) {
            var md=Pattern.compile("^(\\d{1,2})/(\\d{1,2})$").matcher(s);
            if(md.matches()) try {
                var monthDay=java.time.MonthDay.of(Integer.parseInt(md.group(1)),Integer.parseInt(md.group(2)));
                LocalDate candidate=monthDay.atYear(periodStart.getYear());
                if(candidate.isBefore(periodStart) && periodEnd.getYear()>periodStart.getYear())
                    candidate=monthDay.atYear(periodEnd.getYear());
                if(!candidate.isBefore(periodStart) && !candidate.isAfter(periodEnd)) return candidate;
            } catch(DateTimeException ignored) { }
        }
        return null;
    }
    private static LocalDate periodDate(String field,Source source) {
        var proposals=EvidenceSupport.recoverAll(field,source);
        if(proposals.size()!=1) return null;
        try { return LocalDate.parse(proposals.get(0).value()); }
        catch(DateTimeParseException ignored) { return null; }
    }
    private static Field<BigDecimal> missingMoney() { return new Field<>(null,Status.MISSING,null,null,null,0); }
    private static <T> Field<T> field(T value,Status status,Element source,String association) {
        return new Field<>(value,status,value==null?null:Origin.EXPLICIT,
            source==null?null:new Evidence(source.id(),source.page(),source.text()),null,value==null?0:100,null);
    }
}
