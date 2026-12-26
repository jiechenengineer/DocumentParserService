package service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;
import static service.Domain.*;

/** Reconcile rejected OCR fragments with independently extracted table rows. */
final class CollectionIntegrity {
    private static final Pattern MONEY=Pattern.compile("(?<![\\d.,])[-+]?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}(?![\\d.,])");
    private static final Pattern SUMMARY=Pattern.compile("(?i)^(?:(?:\\d{1,2}/\\d{1,2}/\\d{2,4}|\\d{4}-\\d{2}-\\d{2}|[a-z]{3,9}\\s+\\d{1,2})\\s*[|:]?\\s*)?(?:opening balance|beginning balance|closing balance|ending balance|total (?:other |card |account )?(?:debits|credits|withdrawals|deposits|amount)|account summary|statement summary)\\b.*");
    private static String normalized(String s) {
        return " "+Objects.toString(s,"").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim()+" ";
    }
    private static boolean startsWithDate(String text,LocalDate date) {
        if(date==null) return false;
        for(String format:List.of("uuuu-MM-dd","M/d/uuuu","M/d/uu","MM/dd/uuuu","MM/dd/uu",
                                  "MMM dd","MMM d","MMMM d","MMMM dd")) {
            String prefix=date.format(DateTimeFormatter.ofPattern(format,Locale.US));
            if(text.regionMatches(true,0,prefix,0,prefix.length()) &&
                (text.length()==prefix.length() || !Character.isDigit(text.charAt(prefix.length())))) return true;
        }
        return false;
    }
    private static String descriptionFragment(String text) {
        String body=Objects.toString(text,"").trim()
            .replaceFirst("(?i)^\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?\\s+","");
        var money=MONEY.matcher(body);
        body=money.replaceAll(" ").replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
        return body;
    }
    private static boolean descriptionSupported(String text,String description) {
        String fragment=normalized(description);
        String candidate=normalized(descriptionFragment(text));
        return !candidate.isBlank() && (candidate.contains(fragment) || fragment.contains(candidate));
    }
    private static double centerY(Element e) { return e.box()==null?Double.NaN:(e.box().top()+e.box().bottom())/2.0; }
    private static boolean spatialRow(List<Element> candidates,Map<String,Element> byId,Transaction tx,int page) {
        if(tx.transactionDate().evidence()==null || tx.description().evidence()==null || tx.amount().evidence()==null) return false;
        for(String id:List.of(tx.transactionDate().evidence().sourceId(),tx.description().evidence().sourceId(),tx.amount().evidence().sourceId())) {
            Element cited=byId.get(id);
            if(cited==null || cited.page()!=page || cited.box()==null) return false;
            boolean aligned=candidates.stream().filter(e->e.box()!=null).anyMatch(e->Math.abs(centerY(e)-centerY(cited))<=8.0);
            if(!aligned) return false;
        }
        return true;
    }
    private static boolean matches(String text,int page,Set<String> sourceIds,List<Element> candidates,
                                   Map<String,Element> byId,Transaction tx) {
        if(tx.transactionDate().value()==null || tx.description().value()==null || tx.amount().value()==null ||
            tx.direction().value()==null || tx.transactionDate().evidence()==null ||
            tx.transactionDate().evidence().page()!=page) return false;
        String description=normalized(tx.description().value());
        boolean sameSource=tx.transactionDate().evidence()!=null && tx.amount().evidence()!=null
            && tx.description().evidence()!=null && sourceIds.contains(tx.transactionDate().evidence().sourceId())
            && sourceIds.contains(tx.amount().evidence().sourceId()) && sourceIds.contains(tx.description().evidence().sourceId());
        boolean citedAmount=tx.amount().evidence()!=null && sourceIds.contains(tx.amount().evidence().sourceId());
        boolean spatial=spatialRow(candidates,byId,tx,page);
        boolean dateMatch=startsWithDate(text,tx.transactionDate().value());
        var check=Pattern.compile("(?i)^check\\s*#?\\s*(\\d{3,})$").matcher(tx.description().value().trim());
        boolean checkReference=check.matches() && Pattern.compile("(?<!\\d)"+check.group(1)+"(?!\\d)").matcher(text).find();
        boolean semantic=descriptionSupported(text,tx.description().value()) || normalized(text).contains(description);
        if(!sameSource && !checkReference && !(semantic && (dateMatch || spatial || citedAmount))) return false;
        var amounts=MONEY.matcher(text);
        while(amounts.find()) {
            try {
                BigDecimal n=new BigDecimal(amounts.group().replace(",","").replace("$","")).abs();
                if(n.compareTo(tx.amount().value().abs())==0) return true;
            } catch(NumberFormatException ignored) { }
        }
        return false;
    }
    /** Assesses source coverage and corroboration without treating a partial match as complete. */
    static Map<String,Object> assess(Source source,List<Transaction> transactions,Map<String,Object> discovery) {
        var byId=new HashMap<String,Element>();
        for(Element e:source.collectionElements()) if(e!=null && e.id()!=null) byId.put(e.id(),e);
        var used=new HashSet<Integer>();
        var findings=new ArrayList<Map<String,Object>>();
        int represented=0,summaries=0,unresolved=0;
        Object rows=discovery.get("rowEvidence");
        if(rows instanceof List<?> list) for(Object item:list) {
            if(!(item instanceof Map<?,?> row)) continue;
            String reason=Objects.toString(row.get("reason"),"");
            if(reason.equals("ROW_ACCEPTED") || reason.equals("CONTINUED_ROW") || reason.equals("DESCRIPTION_CONTINUATION")) continue;
            if(!(row.get("sourceIds") instanceof List<?> ids) || ids.isEmpty()) { unresolved++; continue; }
            var elements=ids.stream().map(id->byId.get(Objects.toString(id,""))).toList();
            if(elements.stream().anyMatch(e->e==null || e.text()==null)) { unresolved++; continue; }
            String text=String.join(" ",elements.stream().map(Element::text).toList()).trim();
            int page=elements.get(0).page();
            if(SUMMARY.matcher(text).matches() || isBalanceByDateSummary(elements,source.collectionElements(),page)) {
                summaries++; findings.add(Map.of("sourceIds",ids,"result","SUMMARY")); continue;
            }
            var matches=new ArrayList<Integer>();
            Set<String> sourceIds=new HashSet<>(); ids.forEach(id->sourceIds.add(Objects.toString(id,"")));
            for(int i=0;i<transactions.size();i++) if(!used.contains(i)
                && matches(text,page,sourceIds,elements,byId,transactions.get(i))) matches.add(i);
            if(matches.size()==1) {
                int i=matches.get(0); used.add(i); represented++;
                findings.add(Map.of("sourceIds",ids,"result","REPRESENTED","transactionIndex",i));
            } else {
                unresolved++; findings.add(Map.of("sourceIds",ids,"result","UNRESOLVED","matchingRows",matches.size()));
            }
        }
        return Map.of("representedCandidates",represented,"summaryCandidates",summaries,
            "unresolvedCandidates",unresolved,"findings",findings);
    }
    private static boolean isBalanceByDateSummary(List<Element> candidates,List<Element> all,int page) {
        if(candidates.stream().map(Element::text).filter(Objects::nonNull).noneMatch(t->MONEY.matcher(t).results().count()>=2)) return false;
        double candidateTop=candidates.stream().filter(e->e.box()!=null).mapToDouble(e->e.box().top()).min().orElse(Double.NaN);
        if(Double.isNaN(candidateTop)) return false;
        return all.stream().filter(e->e!=null && e.page()==page && e.text()!=null && e.box()!=null)
            .anyMatch(e->normalized(e.text()).contains(" balance by date ") && e.box().top()<=candidateTop
                && candidateTop-e.box().bottom()<=60.0);
    }
    private CollectionIntegrity() {}
}
