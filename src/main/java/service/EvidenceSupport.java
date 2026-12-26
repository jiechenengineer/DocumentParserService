package service;

import java.util.*;
import java.util.regex.*;
import static service.Domain.*;

/** Conservative association of a printed field label with its value. */
final class EvidenceSupport {
    private static final Map<String,String> LABELS=Map.ofEntries(
        Map.entry("accountHolderName","account holder(?: name)?|account owner"),
        Map.entry("institutionName","institution name|bank name|financial institution"),
        Map.entry("accountType","account type"),
        Map.entry("currencyCode","currency(?: code)?"),
        Map.entry("startDate","(?:pay |statement )?period (?:start|begin|beginning)(?: date)?|start date|begin(?:ning)? date|pay begin date|previous statement balance as of"),
        Map.entry("endDate","(?:pay |statement )?period (?:end|ending)(?: date)?|end date|ending date|pay end date|current statement balance as of|this statement date"),
        Map.entry("beginningBalance","(?:(?:beginning|opening|previous(?: statement)?) balance|balance last statement)"),
        Map.entry("endingBalance","(?:ending|closing|current(?: statement)?) balance"),
        Map.entry("totalCredits","total (?:credits|deposits)|deposits and (?:other )?credits"),
        Map.entry("totalDebits","total (?:debits|withdrawals)|checks and (?:other )?debits"),
        Map.entry("employerName","employer of record|legal employer|employer name|employer"),
        Map.entry("employerAddress","legal employer address|employer address"),
        Map.entry("employeeName","employee name|employee|pay to the order of"),
        Map.entry("payDate","pay\\s*date|check\\s*date|payment\\s*date"),
        Map.entry("payFrequency","pay frequency|frequency"),
        Map.entry("grossEarnings","gross\\s*(?:pay|earnings|wages)|total (?:gross earnings|earnings)"),
        Map.entry("grossEarningsYtd","(?:gross (?:pay|earnings|wages) (?:ytd|year to date)|(?:ytd|year to date) gross (?:pay|earnings|wages))"),
        Map.entry("netPay","net\\s*(?:payment|pay)"),
        Map.entry("netPayYtd","net pay (?:ytd|year to date)|(?:ytd|year to date) net pay")
    );
    static final Set<String> MONEY=Set.of("beginningBalance","endingBalance","totalCredits",
        "totalDebits","grossEarnings","grossEarningsYtd","netPay","netPayYtd");
    private static final Set<String> DATES=Set.of("startDate","endDate","payDate");
    private static final String NUMBER="\\$?\\s*-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{2})?";
    private static final Pattern NUM=Pattern.compile("^"+NUMBER+"$");
    private static final String DATE_TEXT="(?:\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/(?:\\d{4}|\\d{2})|\\d{1,2}-[a-z]{3}-\\d{4}|\\d{1,2} [a-z]{3,9} \\d{4}|[a-z]{3,9} \\d{1,2}, \\d{4})";
    private static final Pattern DATE=Pattern.compile("(?i)"+DATE_TEXT);
    private static final Pattern PROSE=Pattern.compile(
        "\\b(?:member|fdic|housing|lender|questions|call|visit|is|are|statement|address|employee|employer|"
        +"earnings|deductions|taxes|pay|account|number|date|frequency|gross|net)\\b",Pattern.CASE_INSENSITIVE);
    private static final Pattern PERSON=Pattern.compile("[\\p{L}][\\p{L}'’.-]*(?: +[\\p{L}][\\p{L}'’.-]*){1,5}");
    private static final Pattern ORG=Pattern.compile("[\\p{L}][\\p{L} &'’.,-]{2,79}");
    private static final Pattern FREQUENCY=Pattern.compile("weekly|bi-weekly|biweekly|semi-monthly|semimonthly|monthly|annually",Pattern.CASE_INSENSITIVE);
    private static final Set<String> PAY_AMOUNTS=Set.of("grossEarnings","grossEarningsYtd","netPay","netPayYtd");
    private static final Pattern YTD_HEADER=Pattern.compile("(?i)^(?:ytd|year\\s*to\\s*date|total\\s*to\\s*date)(?:\\s*\\([^)]*\\))?$");
    private static final Pattern CURRENT_HEADER=Pattern.compile("(?i)^(?:current|this\\s*pay\\s*period|current\\s*period|this\\s*period)(?:\\s*\\([^)]*\\))?$");
    record Association(boolean supported,String reason,String labelSourceId) {}
    private static Pattern label(String path) {
        String label=LABELS.get(path);
        return label==null ? null : Pattern.compile("^\\s*(?:"+label+")\\s*(?:[:=]\\s*|\\s+|$)(.*)$",
            Pattern.CASE_INSENSITIVE|Pattern.DOTALL);
    }
    private static boolean labelOnly(String path,String text) {
        var p=label(path);
        if(p==null || text==null) return false;
        var m=p.matcher(text.trim());
        return m.matches() && m.group(1).isBlank();
    }
    private static boolean validValue(String path,String value) {
        if(value==null || value.isBlank() || value.length()>120 || value.contains("\n")) return false;
        String v=value.trim();
        if(MONEY.contains(path)) return NUM.matcher(v).matches();
        if(DATES.contains(path)) return DATE.matcher(v).matches();
        if(path.equals("currencyCode")) return v.matches("(?i)USD|CAD|EUR|GBP|AUD|NZD");
        if(path.equals("payFrequency")) return FREQUENCY.matcher(v).matches();
        if(path.equals("accountType")) return v.matches("(?i)checking|savings|current|money market");
        if(path.equals("employerAddress"))
            return v.length()<=120 && v.matches(".*\\d.*") && v.matches("[\\p{L}\\d ,.'#/-]+");
        if(path.equals("employeeName") || path.equals("accountHolderName")) {
            return PERSON.matcher(v).matches() && !PROSE.matcher(v).find()
                && !v.matches("(?i).*\\b(?:inc|corp|llc|bank|union|company|university)\\b.*");
        }
        if(path.equals("institutionName") || path.equals("employerName")) {
            return ORG.matcher(v).matches() && !PROSE.matcher(v).find()
                && !v.matches("(?i).*(?:paid benefits|paid contributions|taxable wages|benefit summary|deduction summary).*")
                && !v.matches(".*[.!?]\\s+.*") && !v.startsWith(".") && !v.endsWith("..");
        }
        return false;
    }
    private static String group(String id) {
        if(id==null) return "";
        int cell=id.indexOf("/data/table_cells/");
        if(id.startsWith("#/local_ocr/")) {
            int last=id.lastIndexOf('/');
            return last>12 ? id.substring(0,last) : id;
        }
        return cell>=0 ? id.substring(0,cell) : id.startsWith("#/texts/") ? "texts" : id;
    }
    private static boolean related(Element label,Element value,List<Element> elements) {
        if(label.page()!=value.page() || !group(label.id()).equals(group(value.id()))) return false;
        if(label.row()!=null && label.column()!=null && value.row()!=null && value.column()!=null) {
            return (label.row().equals(value.row()) && value.column()==label.column()+1)
                || (label.column().equals(value.column()) && value.row()==label.row()+1);
        }
        if(label.box()!=null && value.box()!=null) {
            Box a=label.box(), b=value.box();
            double ah=Math.max(1,Math.abs(a.bottom()-a.top()));
            double bh=Math.max(1,Math.abs(b.bottom()-b.top()));
            // Docling commonly uses bottom-left coordinates. Convert to downward Y.
            double at=Math.min(a.top(),a.bottom()), ab=Math.max(a.top(),a.bottom());
            double bt=Math.min(b.top(),b.bottom()), bb=Math.max(b.top(),b.bottom());
            if(a.top()>a.bottom()) { at=-a.top(); ab=-a.bottom(); }
            if(b.top()>b.bottom()) { bt=-b.top(); bb=-b.bottom(); }
            boolean sameRow=Math.abs((at+ab)/2-(bt+bb)/2)<=Math.max(ah,bh)*0.6;
            boolean toRight=b.left()>=a.right()-3 && b.left()-a.right()<Math.max(ah,bh)*8;
            boolean sameCol=Math.abs(a.left()-b.left())<=Math.max(ah,bh)*1.5;
            boolean below=bt>=ab-2 && bt-ab<Math.max(ah,bh)*2.5;
            return (sameRow && toRight) || (sameCol && below);
        }
        // Older Docling responses may omit geometry. Require consecutive text IDs.
        int i=elements.indexOf(label), j=elements.indexOf(value);
        if(i<0 || j!=i+1 || !group(label.id()).equals("texts")) return false;
        try {
            return Integer.parseInt(value.id().substring(8))==Integer.parseInt(label.id().substring(8))+1;
        } catch(RuntimeException e) { return false; }
    }
    private static final Pattern NEXT_LABEL=Pattern.compile(
        "(?i)\\s+(?=(?:address|employee id|account number|business unit|pay date|check date|pay frequency|"
        +"pay period|company name|net pay|gross pay|gross earnings|bank name|account type|currency)\\s*[:=])");
    private static final Pattern ADDRESS_BOUNDARY=Pattern.compile(
        "(?i)\\s+(?=address\\s+\\d|employee id\\s+\\d)");
    private static List<String> spans(String path,String text) {
        if(text==null) return List.of();
        List<String> out=new ArrayList<>();
        String pattern=LABELS.get(path);
        if(pattern==null) return out;
        if(DATES.contains(path)) {
            String date=DATE_TEXT;
            var pair=Pattern.compile("(?i)^\\s*(?:pay|statement)\\s*period(?:\\s+from)?\\s*[:=]?\\s*("+date+
                ")\\s*(?:to|through|[-–]|\\s+)\\s*("+date+")").matcher(text);
            if(pair.find()) out.add(path.equals("startDate")?pair.group(1):path.equals("endDate")?pair.group(2):"");
            if(path.equals("payDate") && Pattern.compile("(?i)\\bpay\\s+period\\b").matcher(text).find()) {
                var payDate=Pattern.compile("(?i)\\bdate\\s*[:=]\\s*("+date+")").matcher(text);
                if(payDate.find()) out.add(payDate.group(1));
            }
            out.removeIf(String::isBlank);
        }
        if(path.equals("payDate")) {
            String date=DATE_TEXT;
            var m=Pattern.compile("(?i)^\\s*(?:pay\\s*date|check\\s*date|payment\\s*date)\\s*[:=]?\\s*("+date+")(?=\\s|[|]|$)").matcher(text);
            if(m.find()) out.add(m.group(1));
        }
        // Some payroll exports concatenate label words. Accept an unpunctuated
        // label only when it bounds one complete amount on its own line.
        if(path.equals("grossEarnings") || path.equals("netPay")) {
            String compact=path.equals("grossEarnings")?"gross\\s*(?:pay|earnings|wages)":"net\\s*(?:payment|pay)";
            var m=Pattern.compile("(?i)^\\s*(?:"+compact+")\\s*[,=:]?\\s*("+NUMBER+")\\s*[|]?$").matcher(text);
            if(m.matches()) out.add(m.group(1).trim());
        }
        if(path.equals("payFrequency")) {
            var m=Pattern.compile("(?i)\\b(?:pay frequency|frequency)\\s*[:=]?\\s*(weekly|bi-weekly|biweekly|semi-monthly|semimonthly|monthly|annually)\\b").matcher(text);
            while(m.find()) out.add(m.group(1));
        }
        if(path.equals("netPay") || path.equals("netPayYtd")) {
            var m=Pattern.compile("(?i)^\\s*net\\s+("+NUMBER+")\\s+pay\\s*$").matcher(text);
            if(m.matches() && path.equals("netPay")) out.add(m.group(1).trim());
        }
        // Explicit delimiters permit multiple independent fields in a single OCR element.
        var marked=Pattern.compile("(?<![\\p{L}\\d])(?:"+pattern+")\\s*[:=]\\s*",
            Pattern.CASE_INSENSITIVE).matcher(text);
        while(marked.find()) {
            // An organization mentioned in correspondence is not an employer label.
            if(Set.of("employerName","employerAddress").contains(path)
                && !text.substring(0,marked.start()).matches("(?s)(?:.*[;|\\n])?\\s*")) continue;
            if(DATES.contains(path) && text.substring(0,marked.start())
                .matches("(?is).*\\b(?:historical|previous|prior|last|example|sample)\\s*$")) continue;
            if(PAY_AMOUNTS.contains(path) && !path.endsWith("Ytd") &&
                text.substring(0,marked.start()).matches("(?is).*(?:ytd|year\\s*to\\s*date)\\s*$")) continue;
            addSpan(path,text.substring(marked.end()),out);
        }
        // Unpunctuated labels must begin the element. Only bounded value shapes are accepted.
        var initial=label(path).matcher(text.trim());
        if(initial.matches()) {
            String tail=initial.group(1).trim();
            if(!tail.isEmpty() && (MONEY.contains(path) || DATES.contains(path)
                || Set.of("accountType","payFrequency","currencyCode").contains(path)))
                addSpan(path,tail,out);
            if((path.equals("employeeName") || path.equals("accountHolderName"))
                && ADDRESS_BOUNDARY.matcher(tail).find()) {
                String value=ADDRESS_BOUNDARY.split(tail,2)[0].trim();
                if(validValue(path,value)) out.add(value);
            }
        }
        if(path.equals("accountType")) {
            var title=Pattern.compile("(?i)^(?:sample\\s+)?(checking|savings)\\s+account\\s+statement\\s*$").matcher(text.trim());
            if(title.matches()) out.add(title.group(1));
        }
        return out.stream().distinct().toList();
    }
    private static void addSpan(String path,String tail,List<String> out) {
        String value=NEXT_LABEL.split(tail,2)[0].trim();
        if(path.equals("accountType")) {
            var m=Pattern.compile("(?i)^(checking|savings|current|money market)(?:\\s*\\([A-Z]{3}\\))?(?:\\s|$)").matcher(value);
            if(m.find()) out.add(m.group(1));
        } else if(path.equals("payFrequency")) {
            var m=FREQUENCY.matcher(value);
            if(m.lookingAt() && (m.end()==value.length() || Character.isWhitespace(value.charAt(m.end())))) out.add(m.group());
        } else if(MONEY.contains(path)) {
            var m=NUM.matcher(value);
            if(m.matches()) out.add(value);
            else {
                var prefix=Pattern.compile("^("+NUMBER+")(?![\\d.,])(?:\\s+|$)").matcher(value);
                // A second amount without an explicit column label is ambiguous.
                if(prefix.find() && prefix.end()==value.length()) out.add(prefix.group(1).trim());
            }
        } else if(validValue(path,value)) out.add(value);
    }
    private static double top(Box b) { return b.top()>b.bottom() ? -b.top() : b.top(); }
    private static double bottom(Box b) { return b.top()>b.bottom() ? -b.bottom() : b.bottom(); }
    private static boolean sameRow(Element a,Element b) {
        if(a.page()!=b.page() || a.box()==null || b.box()==null) return false;
        Box x=a.box(), y=b.box();
        double h=Math.max(1,Math.max(bottom(x)-top(x),bottom(y)-top(y)));
        return Math.abs((top(x)+bottom(x)-top(y)-bottom(y))/2)<=h*0.55;
    }
    private static boolean columnAligned(Element a,Element b) {
        if(a.box()==null || b.box()==null) return false;
        Box x=a.box(), y=b.box();
        double h=Math.max(1,bottom(y)-top(y));
        double overlap=Math.min(x.right(),y.right())-Math.max(x.left(),y.left());
        return overlap>0 || Math.abs((x.left()+x.right()-y.left()-y.right())/2)<h*1.5;
    }
    private static boolean sameGrid(Element a,Element b) {
        return group(a.id()).equals(group(b.id()))
            || (a.id()!=null && b.id()!=null && !a.id().startsWith("#/") && !b.id().startsWith("#/"));
    }
    private static boolean before(Element a,Element b,double maxGap) {
        if(a.page()!=b.page() || a.box()==null || b.box()==null) return false;
        Box x=a.box(),y=b.box();
        // Keep coordinate systems separate. Docling uses bottom-left coordinates
        // and local OCR uses top-left coordinates.
        boolean ao=a.id().startsWith("#/local_ocr/"), bo=b.id().startsWith("#/local_ocr/");
        if(ao!=bo || !group(a.id()).equals(group(b.id()))) return false;
        double gap=top(y)-bottom(x);
        return gap>=-3 && gap<=maxGap && Math.abs(x.left()-y.left())<=20;
    }
    /** A company heading and postal address preceding the employee block. */
    private static boolean rowAligned(Element a,Element b) {
        return sameRow(a,b) || (a.page()==b.page() && a.row()!=null && a.row().equals(b.row())
            && a.id()!=null && b.id()!=null && group(a.id()).equals(group(b.id())));
    }
    private static List<Proposal> periodColumns(String path,Source source) {
        if(!Set.of("startDate","endDate").contains(path)) return List.of();
        var out=new ArrayList<Proposal>();
        for(Element label:source.elements()) {
            if(label==null || label.text()==null ||
                !label.text().trim().matches("(?i)(?:pay|statement)\\s*period(?:\\s+from)?\\s*[:=]?")) continue;
            // OCR may group the two dates and separator into one cell next
            // to a separately recognized Pay Period label.
            var combined=Pattern.compile("(?i)^\\s*("+DATE_TEXT+")\\s*(?:to|through|[-–])\\s*("+DATE_TEXT+")\\s*$");
            for(Element value:source.elements()) {
                if(value==null || value.text()==null || !related(label,value,source.elements())) continue;
                var pair=combined.matcher(value.text());
                if(pair.matches()) out.add(new Proposal(path,pair.group(path.equals("startDate")?1:2),value.id()));
            }
            var starts=source.elements().stream().filter(e->e!=null && e!=label && e.text()!=null
                && DATE.matcher(e.text().trim()).matches() && related(label,e,source.elements())).toList();
            for(Element first:starts) for(Element to:source.elements()) {
                if(to==null || to.text()==null || !to.text().trim().matches("(?i)(?:to|through|ending)\\s*[:=]?")
                    || !rowAligned(label,to)) continue;
                var ends=source.elements().stream().filter(e->e!=null && e!=first && e.text()!=null
                    && DATE.matcher(e.text().trim()).matches() && related(to,e,source.elements())).toList();
                if(starts.size()==1 && ends.size()==1 && !first.equals(ends.get(0))) {
                    Element value=path.equals("startDate")?first:ends.get(0);
                    out.add(new Proposal(path,value.text().trim(),value.id()));
                }
            }
        }
        return out.stream().distinct().toList();
    }
    private static boolean competingCompanyBlock(Element candidate,Source source) {
        for(Element name:source.elements()) {
            if(name==null || name.equals(candidate) || name.text()==null || name.box()==null ||
                name.text().trim().replaceAll("\\s+"," ").equalsIgnoreCase(candidate.text().trim().replaceAll("\\s+"," ")) ||
                !name.text().trim().matches("(?i).+\\b(?:llc|inc|corp|corporation|company|partners|group|ltd|limited)\\.?")) continue;
            boolean identifiedOtherRole=source.elements().stream().anyMatch(e->e!=null && e.text()!=null
                && rowAligned(e,name) && e.text().matches("(?i).*(?:payroll (?:provider|processor)|processed by|benefits administrator|staffing agency)\\s*[:=]?\\s*"));
            if(identifiedOtherRole) continue;
            if(source.elements().stream().anyMatch(a->a!=null && a.text()!=null &&
                validValue("employerAddress",a.text().trim()) && before(name,a,28))) return true;
        }
        return false;
    }
    private static List<Element> employerHeading(String path,Source source) {
        if(!Set.of("employerName","employerAddress").contains(path)) return List.of();
        List<Element> found=new ArrayList<>();
        for(Element name:source.elements()) {
            if(name==null || name.text()==null || name.box()==null || !validValue("employerName",name.text().trim())) continue;
            if(name.id().startsWith("#/local_ocr/") && (name.confidence()==null || name.confidence()<90)) continue;
            for(Element address:source.elements()) {
                if(address==null || address.text()==null || !validValue("employerAddress",address.text().trim())
                    || !address.text().matches("(?s).*\\d+.*[,]\\s*[\\p{L} .'-]+[,]?\\s+[A-Z]{2}\\s+\\d{5}(?:-\\d{4})?\\s*$")
                    || !before(name,address,28)) continue;
                if(address.id().startsWith("#/local_ocr/") && (address.confidence()==null || address.confidence()<90)) continue;
                // A name explicitly labeled as the employee cannot identify the employer.
                boolean employeeLabel=source.elements().stream().anyMatch(e->e!=null && e!=name
                    && labelOnly("employeeName",e.text()) && related(e,name,source.elements()));
                if(employeeLabel || competingCompanyBlock(name,source)) continue;
                boolean employeeBelow=source.elements().stream().anyMatch(e->e!=null && e.text()!=null
                    && labelOnly("employeeName",e.text()) && before(address,e,150));
                boolean headingBelow=source.elements().stream().anyMatch(e->e!=null && e.text()!=null
                    && e.text().matches("(?i).*\\b(?:earnings|pay) statement\\b.*") && before(address,e,45));
                // A heading pair in the page's leading margin can be unlabeled.
                // Require the name to precede the employee block and remain near
                // the top of its own coordinate system.
                boolean leading=source.elements().stream().filter(e->e!=null && e.page()==name.page()
                    && e.box()!=null && e.id()!=null && group(e.id()).equals(group(name.id())))
                    .noneMatch(e->top(e.box())<top(name.box())-80);
                boolean employeeAbove=source.elements().stream().anyMatch(e->e!=null && e.text()!=null
                    && labelOnly("employeeName",e.text()) && before(e,name,100));
                if(employeeBelow || headingBelow || (leading && !employeeAbove))
                    found.add(path.equals("employerName")?name:address);
            }
        }
        return found.stream().distinct().toList();
    }
    /** Associate a numeric cell with its row label and, for multiple amounts, its column header. */
    private static Association numericGrid(String path,Element value,Source source) {
        if(!MONEY.contains(path)) return null;
        String rowPath=path.equals("grossEarningsYtd")?"grossEarnings":path.equals("netPayYtd")?"netPay":path;
        List<Element> labels=source.elements().stream().filter(e -> e!=null && e!=value
            && (labelOnly(path,e.text()) || labelOnly(rowPath,e.text()))
            && ((sameRow(e,value) && e.box().right()<=value.box().left()+2
                    && sameGrid(e,value))
                || (e.row()!=null && e.column()!=null && value.row()!=null && value.column()!=null
                    && group(e.id()).equals(group(value.id())) && e.page()==value.page()
                    && e.row().equals(value.row()) && e.column()<value.column()))).toList();
        if(labels.size()!=1) return null;
        Element label=labels.get(0);
        // A second printed label starts a new block, even when it shares a row.
        if(label.row()!=null && label.column()!=null && value.column()!=null &&
            source.elements().stream().anyMatch(e->e!=null && e.row()!=null && e.column()!=null
                && group(e.id()).equals(group(label.id())) && e.page()==label.page()
                && e.row().equals(label.row()) && e.column()>label.column() && e.column()<value.column()
                && e.text()!=null && !NUM.matcher(e.text().trim()).matches()
                && !e.text().trim().matches("[$ ]+")))
            return new Association(false,"INTERVENING_ROW_LABEL",null);
        List<Element> amounts=source.elements().stream().filter(e -> e!=null && e.text()!=null
            && sameGrid(e,label) && NUM.matcher(e.text().trim()).matches()
            && ((sameRow(label,e) && e.box().left()>=label.box().right()-2)
                || (label.row()!=null && label.column()!=null && e.row()!=null && e.column()!=null
                    && label.page()==e.page() && label.row().equals(e.row()) && e.column()>label.column()))).toList();
        boolean ytd=path.endsWith("Ytd");
        boolean currentOrYtd=Set.of("grossEarnings","grossEarningsYtd","netPay","netPayYtd").contains(path);
        if(!currentOrYtd && amounts.size()==1 && amounts.get(0).equals(value))
            return new Association(true,"NUMERIC_ROW_LABEL",label.id());
        List<Element> headers=source.elements().stream().filter(e -> e!=null && e.text()!=null && e.page()==value.page()
            && (ytd ? YTD_HEADER.matcher(e.text().trim()).matches()
                    : CURRENT_HEADER.matcher(e.text().trim()).matches())
            && ((e.row()==null && e.box()!=null && value.box()!=null && label.box()!=null && top(e.box())<top(label.box())
                    && sameGrid(e,value)
                    && top(label.box())-bottom(e.box())<300 && columnAligned(e,value))
                || (e.row()!=null && e.column()!=null && value.row()!=null && value.column()!=null
                    && group(e.id()).equals(group(value.id())) && e.column().equals(value.column())
                    && label.row()!=null && e.row()<label.row()
                    && source.elements().stream().noneMatch(h -> h!=null && h.row()!=null && h.column()!=null
                        && h.page()==e.page() && group(h.id()).equals(group(e.id()))
                        && h.column().equals(e.column()) && h.row()>e.row() && h.row()<label.row()
                        && h.text()!=null && (CURRENT_HEADER.matcher(h.text().trim()).matches()
                            || YTD_HEADER.matcher(h.text().trim()).matches()))))).toList();
        if(headers.size()==1 && amounts.contains(value))
            return new Association(true,"NUMERIC_ROW_AND_COLUMN_LABEL",label.id());
        if(currentOrYtd && !ytd && amounts.size()==1 && amounts.get(0).equals(value)) {
            boolean ytdHeader=source.elements().stream().anyMatch(e -> e!=null && e.page()==value.page()
                && e.text()!=null && YTD_HEADER.matcher(e.text().trim()).matches()
                && ((e.box()!=null && label.box()!=null && top(e.box())<top(label.box())
                        && top(label.box())-bottom(e.box())<150)
                    || (e.row()!=null && label.row()!=null && group(e.id()).equals(group(value.id()))
                        && e.row()<label.row() && label.row()-e.row()<=3)));
            return new Association(!ytdHeader,ytdHeader?"YTD_COLUMN_FOR_CURRENT_FIELD":"NUMERIC_ROW_LABEL",
                ytdHeader?null:label.id());
        }
        return new Association(false,"AMBIGUOUS_NUMERIC_COLUMNS",null);
    }
    static Association associate(String path,String value,Element element,Source source) {
        if(!validValue(path,value)) return new Association(false,"INVALID_FIELD_VALUE_FORMAT",null);
        if(element==null || element.text()==null || !element.text().contains(value))
            return new Association(false,"VALUE_NOT_IN_SOURCE",null);
        String text=element.text().trim();
        if(periodColumns(path,source).stream().anyMatch(p->p.sourceId().equals(element.id()) && p.value().equals(value.trim())))
            return new Association(true,"PAY_PERIOD_COLUMN_PAIR",element.id());
        if(employerHeading(path,source).contains(element) && text.equals(value.trim()))
            return new Association(true,"EMPLOYER_HEADING_BLOCK",element.id());
        if(spans(path,text).contains(value.trim()))
            return new Association(true,"EXPLICIT_BOUNDED_LABEL",element.id());
        Pattern p=label(path);
        if(p==null) return new Association(false,"UNKNOWN_FIELD",null);
        var m=p.matcher(text);
        if(m.matches() && m.group(1).trim().equals(value.trim())) {
            boolean nameField=Set.of("employerName","employeeName","institutionName","accountHolderName",
                "employerAddress").contains(path);
            String prefix=text.substring(0,text.length()-value.trim().length()).stripTrailing();
            if(!nameField || prefix.endsWith(":") || prefix.endsWith("="))
                return new Association(true,"SAME_ELEMENT_LABEL",element.id());
        }
        if(!text.equals(value.trim())) return new Association(false,"NO_EXPLICIT_LABEL",null);
        Association grid=numericGrid(path,element,source);
        if(grid!=null) return grid;
        // A nearby label alone cannot establish which payroll column contains the value.
        if(PAY_AMOUNTS.contains(path)) return new Association(false,"PAY_COLUMN_NOT_ESTABLISHED",null);
        List<Element> labels=source.elements().stream().filter(e -> e!=null && labelOnly(path,e.text())
            && related(e,element,source.elements())).toList();
        if(labels.size()!=1) return new Association(false,labels.isEmpty()?"NO_LAYOUT_LABEL":"AMBIGUOUS_LAYOUT_LABEL",null);
        return new Association(true,"LAYOUT_LABEL",labels.get(0).id());
    }
    static boolean supports(String path,String value,Element element,Source source) {
        return associate(path,value,element,source).supported();
    }
    static List<Proposal> recoverAll(String path,Source source) {
        Pattern p=label(path);
        if(p==null) return List.of();
        List<Proposal> found=new ArrayList<>(periodColumns(path,source));
        for(Element e:employerHeading(path,source))
            found.add(new Proposal(path,e.text().trim(),e.id()));
        for(Element e:source.elements()) {
            if(e==null || e.id()==null || e.text()==null) continue;
            if(MONEY.contains(path) && NUM.matcher(e.text().trim()).matches()
                && associate(path,e.text().trim(),e,source).supported())
                found.add(new Proposal(path,e.text().trim(),e.id()));
            for(String value:spans(path,e.text().trim()))
                if(associate(path,value,e,source).supported()) found.add(new Proposal(path,value,e.id()));
            var m=p.matcher(e.text().trim());
            if(m.matches() && !m.group(1).isBlank()) {
                String value=m.group(1).trim();
                if(associate(path,value,e,source).supported()) found.add(new Proposal(path,value,e.id()));
            } else if(labelOnly(path,e.text())) {
                for(Element v:source.elements()) {
                    if(v==null || v==e || v.text()==null || !related(e,v,source.elements())) continue;
                    String value=v.text().trim();
                    if(associate(path,value,v,source).supported()) found.add(new Proposal(path,value,v.id()));
                }
            }
        }
        return found.stream().distinct().toList();
    }
    static Optional<Proposal> recover(String path,Source source) {
        var found=recoverAll(path,source);
        return found.stream().map(Proposal::value).distinct().count()==1 ? found.stream().findFirst() : Optional.empty();
    }
    /** Extract labeled numeric readings from independently obtained page text. */
    static List<String> numericReadings(String path,String pageText) {
        Pattern p=label(path);
        if(p==null || pageText==null) return List.of();
        String[] lines=pageText.split("\\R");
        List<String> result=new ArrayList<>();
        Pattern inline=Pattern.compile("(?<![\\p{L}\\d])(?:"+LABELS.get(path)+")\\s*[:=]\\s*("+NUMBER+")(?![\\d.,])",
            Pattern.CASE_INSENSITIVE);
        for(String line:lines) {
            var m=inline.matcher(line);
            while(m.find()) result.add(m.group(1).trim());
        }
        for(int i=0;i<lines.length;i++) {
            if(MONEY.contains(path)) result.addAll(spans(path,lines[i].trim()));
            var m=p.matcher(lines[i].trim());
            if(!m.matches()) continue;
            String value=m.group(1).trim();
            if(value.isEmpty() && i+1<lines.length) value=lines[i+1].trim();
            if(NUM.matcher(value).matches()) result.add(value);
        }
        return result.stream().distinct().toList();
    }
    /** Establish a consistent numeric date order from another explicitly
     * associated date on every page containing the proposed value. */
    static Optional<String> dateOrder(String path,String raw,Source source) {
        var slash=Pattern.compile("^(\\d{1,2})/(\\d{1,2})/(\\d{4})$");
        var targets=recoverAll(path,source).stream().filter(p->raw.equals(p.value()))
            .map(p->source.elements().stream().filter(e->e!=null && p.sourceId().equals(e.id()))
                .findFirst().orElse(null)).filter(Objects::nonNull).map(Element::page).distinct().toList();
        if(targets.isEmpty() || !slash.matcher(raw).matches()) return Optional.empty();
        Set<String> established=new HashSet<>();
        for(int page:targets) {
            Set<String> orders=new HashSet<>();
            for(String other:DATES) {
                if(other.equals(path)) continue;
                for(Proposal p:recoverAll(other,source)) {
                    if(raw.equals(p.value())) continue;
                    Element e=source.elements().stream().filter(x->x!=null && p.sourceId().equals(x.id())
                        && x.page()==page).findFirst().orElse(null);
                    if(e==null || !associate(other,p.value(),e,source).supported()) continue;
                    var m=slash.matcher(p.value());
                    if(!m.matches()) continue;
                    int a=Integer.parseInt(m.group(1)), b=Integer.parseInt(m.group(2));
                    if(a>12 && a<=31 && b>=1 && b<=12) orders.add("DMY");
                    if(b>12 && b<=31 && a>=1 && a<=12) orders.add("MDY");
                }
            }
            if(orders.size()!=1) return Optional.empty();
            established.addAll(orders);
        }
        return established.size()==1?Optional.of(established.iterator().next()):Optional.empty();
    }
    private EvidenceSupport() {}
}
