package service;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.regex.*;
import static service.Domain.*;

/** Finds transaction rows in OCR layout when a table has no usable structure. */
final class TransactionDiscovery {
    private static final Pattern DATE=Pattern.compile("(?<![\\d/])(?:\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}(?:/\\d{4})?)(?![\\d/])");
    private static final Pattern MONEY=Pattern.compile("(?<![\\p{Alnum}/.,])\\(?[-+]?[$£€]?\\s*(?:\\d{1,3}(?:,\\d{3})+\\.\\d{2}|\\d{1,3}(?:\\.\\d{3})+,\\d{2}|\\d+[.,]\\d{2})\\)?-?(?![\\d/.,])");
    private static final Pattern HEADER=Pattern.compile("(?i)\\b(posting date|transaction date|date|narrative|description|details|merchant|debits?|withdrawals?|credits?|deposits?|amount|(?:running |available )?balance)\\b");
    private static final Pattern END=Pattern.compile("(?i)\\b(account summary|statement summary|closing balance|ending balance|total (?:debits|credits|withdrawals|deposits|amount)|payment instructions|balance summary|account number)\\b");
    private record Anchor(String role,double x,Element evidence) {}
    private record Header(int page,List<Anchor> anchors,Element evidence) {}
    private record Signature(LocalDate date,String description,BigDecimal amount,String direction) {}
    private record AmountToken(Element source,String text,double x) {}
    private record Direction(String value,Element evidence) {}
    record Result(List<Transaction> rows,Map<String,Object> diagnostics) {}

    /** Discovers OCR transaction candidates from spatial rows and returns rejected-row diagnostics too. */
    static Result discover(Source source,List<Transaction> existing,LocalDate start,LocalDate end) {
        var byPage=new TreeMap<Integer,List<Element>>();
        for(Element e:source.collectionElements()) if(e!=null && e.id()!=null && e.id().startsWith("#/local_ocr/")
            && e.box()!=null && e.text()!=null && e.confidence()!=null && e.confidence()>=85)
            byPage.computeIfAbsent(e.page(),k->new ArrayList<>()).add(e);
        var added=new ArrayList<Transaction>();
        var findings=new ArrayList<Map<String,Object>>();
        var boundaries=new ArrayList<Map<String,Object>>();
        var represented=new HashMap<String,Integer>();
        for(Transaction t:existing) {
            int page=t.transactionDate().evidence()==null?0:t.transactionDate().evidence().page();
            represented.merge(page+"|"+signature(t),1,Integer::sum);
        }
        Header previous=null;
        int rejected=0,duplicates=0,discovered=0;
        for(var page:byPage.entrySet()) {
            Header header=previous!=null && previous.page()==page.getKey()-1?previous:null;
            boolean inherited=header!=null, active=header!=null;
            int lastAdded=-1;
            double lastY=0, lastHeight=0;
            for(List<Element> line:lines(page.getValue())) {
                String text=String.join(" ",line.stream().map(Element::text).toList());
                List<Anchor> anchors=anchors(line);
                boolean dateHeader=anchors.stream().anyMatch(a->a.role().equals("DATE"));
                boolean descHeader=anchors.stream().anyMatch(a->a.role().equals("DESCRIPTION"));
                boolean moneyHeader=anchors.stream().anyMatch(a->Set.of("DEBIT","CREDIT","AMOUNT").contains(a.role()));
                if(dateHeader && descHeader && moneyHeader) {
                    header=new Header(page.getKey(),anchors,line.get(0)); active=true; inherited=false; discovered++;
                    boundaries.add(Map.of("page",page.getKey(),"startSourceId",line.get(0).id(),"kind","HEADER"));
                    continue;
                }
                if(END.matcher(text).find()) {
                    if(active) boundaries.add(Map.of("page",page.getKey(),"endSourceId",line.get(0).id(),"kind","SECTION_END"));
                    active=false; header=null; inherited=false; continue;
                }
                if(!active || header==null) continue;
                var dates=new ArrayList<Map.Entry<Element,String>>();
                var amounts=new ArrayList<AmountToken>();
                for(Element e:line) {
                    Matcher d=DATE.matcher(e.text()); while(d.find()) dates.add(Map.entry(e,d.group()));
                    String without=DATE.matcher(e.text()).replaceAll(m -> " ".repeat(m.group().length()));
                    Matcher m=MONEY.matcher(without);
                    while(m.find()) {
                        double x=e.box().left()+(e.box().right()-e.box().left())*(m.start()+m.end())/
                            (2.0*Math.max(1,e.text().length()));
                        amounts.add(new AmountToken(e,m.group().trim(),x));
                    }
                }
                if(dates.isEmpty() && amounts.isEmpty()) {
                    if(lastAdded>=0 && line.size()==1 && header!=null) {
                        Element continuation=line.get(0);
                        Anchor desc=header.anchors().stream().filter(a->a.role().equals("DESCRIPTION")
                            && a.evidence().text().trim().matches("(?i)description|narrative|details|merchant"))
                            .findFirst().orElse(null);
                        double gap=mid(continuation.box())-lastY;
                        if(desc!=null && Math.abs(continuation.box().left()-desc.evidence().box().left())<=15
                            && gap>0 && gap<=lastHeight*1.8 && text.matches(".*[\\p{L}].*")
                            && !text.matches("(?i).*(account|statement|page|balance|total|summary|continued).*")) {
                            Transaction old=added.get(lastAdded);
                            Field<String> d=old.description();
                            added.set(lastAdded,new Transaction(old.transactionDate(),
                                new Field<>(d.value()+" "+text,Status.EXTRACTED,Origin.NORMALIZED,d.evidence(),null,100),
                                old.amount(),old.direction()));
                            findings.add(finding(page.getKey(),line,"DESCRIPTION_CONTINUATION"));
                            lastY=mid(continuation.box()); lastHeight=height(continuation.box());
                            continue;
                        }
                    }
                    continue;
                }
                if(dates.size()!=1 || amounts.isEmpty()) {
                    rejected++; findings.add(finding(page.getKey(),line,"AMBIGUOUS_ROW")); continue;
                }
                Element dateSource=dates.get(0).getKey();
                // A single OCR box spanning several numeric columns has no reliable
                // amount position. Use the table path or leave the row unresolved.
                if(amounts.size()>1 && amounts.stream().map(AmountToken::source).distinct().count()==1) {
                    rejected++; findings.add(finding(page.getKey(),line,"UNRESOLVED_COLUMN_GEOMETRY")); continue;
                }
                var choices=new ArrayList<Map.Entry<AmountToken,Direction>>();
                for(AmountToken token:amounts) {
                    Direction dir=direction(header,token,line);
                    if(dir!=null) choices.add(Map.entry(token,dir));
                }
                if(choices.size()!=1) {
                    rejected++; findings.add(finding(page.getKey(),line,"AMBIGUOUS_AMOUNT_COLUMN")); continue;
                }
                AmountToken token=choices.get(0).getKey();
                Direction direction=choices.get(0).getValue();
                Element amountSource=token.source();
                LocalDate date=resolveDate(dates.get(0).getValue(),start,end);
                BigDecimal amount=money(token.text());
                var parts=new ArrayList<Element>();
                var descriptions=new ArrayList<String>();
                for(Element e:line) {
                    String s=DATE.matcher(e.text()).replaceAll(" ");
                    s=MONEY.matcher(s).replaceAll(" ").replaceAll("^[\\s|:]+|[\\s|:]+$","").trim();
                    if(!s.isBlank()) { parts.add(e); descriptions.add(s); }
                }
                String description=String.join(" ",descriptions).trim();
                if(date==null || amount==null || direction==null || parts.size()!=1 ||
                    !description.matches(".*[\\p{L}]{2,}.*") ||
                    description.matches("(?i).*(?:balance|summary|total|payment instructions|page \\d+).*")) {
                    rejected++; findings.add(finding(page.getKey(),line,"UNSUPPORTED_ASSOCIATION")); continue;
                }
                if(direction.value().equals("CREDIT") && amount.signum()<0) {
                    rejected++; findings.add(finding(page.getKey(),line,"CONFLICTING_AMOUNT_SIGN")); continue;
                }
                var row=new Transaction(field(date,dateSource),field(description,parts.get(0)),
                    field(amount,amountSource),field(direction.value(),direction.evidence()));
                String sig=page.getKey()+"|"+signature(row);
                int count=represented.getOrDefault(sig,0);
                if(count>0) { represented.put(sig,count-1); duplicates++; continue; }
                boolean conflict=existing.stream().anyMatch(t -> !signature(t).equals(signature(row)) &&
                    t.transactionDate().evidence()!=null && t.transactionDate().evidence().page()==page.getKey()
                    && Objects.equals(t.transactionDate().value(),date)
                    && (Objects.equals(t.description().value(),description) ||
                        (t.amount().value()!=null && t.amount().value().abs().compareTo(amount.abs())==0)));
                if(conflict) {
                    rejected++; findings.add(finding(page.getKey(),line,"CONFLICTING_OR_DUPLICATE_ROW")); continue;
                }
                added.add(row);
                lastAdded=added.size()-1; lastY=mid(dateSource.box()); lastHeight=height(dateSource.box());
                findings.add(finding(page.getKey(),line,inherited?"CONTINUED_ROW":"ROW_ACCEPTED"));
            }
            previous=active && header!=null ? new Header(page.getKey(),header.anchors(),header.evidence()):null;
        }
        var diagnostic=new LinkedHashMap<String,Object>();
        diagnostic.put("discovered",discovered>0);
        diagnostic.put("headers",discovered);
        diagnostic.put("boundaries",boundaries);
        diagnostic.put("pagesWithOcr",byPage.keySet());
        diagnostic.put("acceptedAdditionalRows",added.size());
        diagnostic.put("rejectedCandidates",rejected);
        diagnostic.put("alreadyRepresentedRows",duplicates);
        diagnostic.put("rowEvidence",findings);
        return new Result(List.copyOf(added),diagnostic);
    }
    private static Map<String,Object> finding(int page,List<Element> line,String reason) {
        return Map.of("page",page,"sourceIds",line.stream().map(Element::id).toList(),"reason",reason);
    }
    private static <T> Field<T> field(T value,Element e) {
        return new Field<>(value,Status.EXTRACTED,Origin.NORMALIZED,new Evidence(e.id(),e.page(),e.text()),null,100);
    }
    private static Signature signature(Transaction t) {
        return new Signature(t.transactionDate().value(),Objects.toString(t.description().value(),"").toLowerCase(Locale.ROOT).trim(),
            t.amount().value()==null?null:t.amount().value().abs().stripTrailingZeros(),t.direction().value());
    }
    private static List<List<Element>> lines(List<Element> elements) {
        var sorted=new ArrayList<>(elements);
        sorted.sort(Comparator.comparingDouble((Element e)->mid(e.box())).thenComparingDouble(e->e.box().left()));
        var lines=new ArrayList<List<Element>>();
        for(Element e:sorted) {
            if(lines.isEmpty() || Math.abs(mid(lines.get(lines.size()-1).get(0).box())-mid(e.box()))>
                Math.max(2,Math.min(height(e.box()),height(lines.get(lines.size()-1).get(0).box()))*.55))
                lines.add(new ArrayList<>());
            lines.get(lines.size()-1).add(e);
        }
        lines.forEach(l->l.sort(Comparator.comparingDouble(e->e.box().left())));
        return lines;
    }
    private static double mid(Box b) { return (b.top()+b.bottom())/2; }
    private static double height(Box b) { return Math.abs(b.bottom()-b.top()); }
    private static List<Anchor> anchors(List<Element> line) {
        var out=new ArrayList<Anchor>();
        for(Element e:line) {
            Matcher m=HEADER.matcher(e.text());
            while(m.find()) {
                String s=m.group(1).toLowerCase(Locale.ROOT);
                String role=s.contains("date")?"DATE":s.matches("narrative|description|details|merchant")?"DESCRIPTION":
                    s.matches("debits?|withdrawals?")?"DEBIT":s.matches("credits?|deposits?")?"CREDIT":
                    s.contains("balance")?"BALANCE":"AMOUNT";
                double x=e.box().left()+(e.box().right()-e.box().left())*(m.start()+m.end())/(2.0*Math.max(1,e.text().length()));
                out.add(new Anchor(role,x,e));
            }
        }
        return out;
    }
    private static Direction direction(Header header,AmountToken token,List<Element> line) {
        var columns=header.anchors().stream().filter(a->Set.of("DEBIT","CREDIT","AMOUNT","BALANCE").contains(a.role())).toList();
        if(columns.isEmpty()) return null;
        Anchor selected;
        if(columns.size()==1) {
            selected=columns.get(0);
            if(Math.abs(selected.x()-token.x())>Math.max(36,height(selected.evidence().box())*5)) return null;
        }
        else {
            double x=token.x();
            var ordered=columns.stream().sorted(Comparator.comparingDouble(a->Math.abs(a.x()-x))).toList();
            double first=Math.abs(ordered.get(0).x()-x), second=Math.abs(ordered.get(1).x()-x);
            double separation=Math.abs(ordered.get(0).x()-ordered.get(1).x());
            if(second-first<8 || first>Math.max(18,separation*.45)) return null;
            selected=ordered.get(0);
        }
        if(selected.role().equals("BALANCE")) return null;
        if(selected.role().equals("DEBIT") || selected.role().equals("CREDIT"))
            return new Direction(selected.role(),selected.evidence());
        String raw=token.text();
        boolean negative=raw.startsWith("-") || raw.endsWith("-") || raw.startsWith("(");
        Direction found=null;
        for(Element e:line) {
            String text=DATE.matcher(e.text()).replaceAll(" ");
            text=MONEY.matcher(text).replaceAll(" ").toLowerCase(Locale.ROOT);
            boolean credit=text.matches(".*\\b(deposit|credit|refund|payroll)\\b.*");
            boolean debit=text.matches(".*\\b(withdrawal|debit|purchase|payment|fee)\\b.*");
            if(credit && debit) return null;
            if(credit || debit) {
                String value=credit?"CREDIT":"DEBIT";
                if(found!=null && !found.value().equals(value)) return null;
                found=new Direction(value,e);
            }
        }
        if(negative) return found!=null && found.value().equals("CREDIT")?null:new Direction("DEBIT",token.source());
        return found;
    }
    private static BigDecimal money(String raw) {
        try {
            String s=raw.replaceAll("[\\s$£€()]","");
            boolean negative=raw.contains("(") || s.endsWith("-");
            if(s.endsWith("-")) s=s.substring(0,s.length()-1);
            if(s.contains(",") && s.contains("."))
                s=s.lastIndexOf(',')>s.lastIndexOf('.')?s.replace(".","").replace(',','.'):s.replace(",","");
            else if(s.contains(",")) s=s.replace(',','.');
            BigDecimal n=new BigDecimal(s);
            return negative?n.abs().negate():n;
        } catch(NumberFormatException ex) { return null; }
    }
    private static LocalDate resolveDate(String text,LocalDate start,LocalDate end) {
        var dates=new HashSet<LocalDate>();
        try {
            if(text.contains("-")) return LocalDate.parse(text);
            String[] p=text.split("/");
            int a=Integer.parseInt(p[0]),b=Integer.parseInt(p[1]);
            List<Integer> years=new ArrayList<>();
            if(p.length==3) years.add(Integer.parseInt(p[2]));
            else if(start!=null && end!=null && end.getYear()-start.getYear()<=1)
                for(int y=start.getYear();y<=end.getYear();y++) years.add(y);
            for(int y:years) for(int[] md:new int[][]{{a,b},{b,a}}) try {
                LocalDate d=LocalDate.of(y,md[0],md[1]);
                if((start==null || !d.isBefore(start)) && (end==null || !d.isAfter(end))) dates.add(d);
            } catch(DateTimeException ignored) { }
        } catch(RuntimeException ignored) { return null; }
        return dates.size()==1?dates.iterator().next():null;
    }
}
