package service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.DateTimeException;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import org.springframework.stereotype.Component;
import static service.Domain.*;

/** Extracts bank transactions and paystub line items while retaining source evidence and uncertainty. */
@Component
class CollectionExtractor {
    /** Extracted row collections and diagnostics describing their source coverage. */
    record Result(List<Transaction> transactions, List<Map<String,Field<?>>> earnings,
                  List<Map<String,Field<?>>> deductions, List<Map<String,Field<?>>> contributions,
                  Map<String,Object> assessment) {}
    private record Table(String id, List<Element> cells) {}
    private static final Pattern AMOUNT=Pattern.compile("[+-]?\\s*\\$?\\s*(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{2})?\\s*-?");
    private static final Pattern TEXT_TX_LINE=Pattern.compile("^(\\d{1,2}/\\d{1,2}/\\d{2,4})\\s+\\|?\\s*(.+)$");
    private static final Pattern TEXT_TX_MONEY=Pattern.compile("(?<![\\p{Alnum}#])-?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}-?(?!\\d)");

    /** Selects document-specific tables, maps their rows, and computes collection diagnostics. */
    Result extract(Type type, Source source) {
        LocalDate[] period=statementPeriod(source);
        LocalDate periodStart=period[0], periodEnd=period[1];
        var tables=tables(source.elements());
        var transactions=new ArrayList<Transaction>();
        var earnings=new ArrayList<Map<String,Field<?>>>();
        var deductions=new ArrayList<Map<String,Field<?>>>();
        var contributions=new ArrayList<Map<String,Field<?>>>();
        var seenTransactions=new HashSet<String>();
        var seenItems=new HashSet<String>();
        var tableResults=new ArrayList<Map<String,Object>>();
        var balanceChecks=new ArrayList<Map<String,Object>>();
        var balanceDiscrepancies=new ArrayList<Map<String,Object>>();
        var supplementalEvidence=new ArrayList<Map<String,Object>>();
        int recognized=0, malformed=0, unresolvedRows=0, ocrUncertainRows=0, balanceConflicts=0;
        for(Table table:tables) {
            if(type==Type.BANK_STATEMENT) {
                var headers=transactionHeaders(table);
                if(headers.isEmpty()) continue;
                recognized++;
                int before=transactions.size();
                for(var header:headers) {
                    BigDecimal previousBalance=null;
                    Element previousBalanceCell=null;
                    for(var row:rows(table,header.row()+1)) {
                        if(isTransactionHeader(row)) continue;
                        Map<Integer,Element> cells=byColumn(row);
                        Element balanceCell=cells.get(header.balance());
                        BigDecimal balance=balanceCell==null?null:parseMoney(balanceCell.text());
                        Element description=cells.get(header.description());
                        Element date=cells.get(header.date());
                        Element debit=cells.get(header.debit());
                        Element credit=cells.get(header.credit());
                        Element amount=cells.get(header.amount());
                        String recoveredDescription=null;
                        if(description==null || description.text().isBlank()) {
                            RecoveredDescription recovered=checkDescription(source,date,amount==null?debit:amount,periodStart,periodEnd);
                            if(recovered!=null) { description=recovered.evidence(); recoveredDescription=recovered.value(); }
                            else { if(balance!=null) { previousBalance=balance; previousBalanceCell=balanceCell; } continue; }
                        }
                        if(headerKey(description.text()).matches("(beginning|opening) balance")) {
                            if(balance!=null) { previousBalance=balance; previousBalanceCell=balanceCell; }
                            continue;
                        }
                        boolean debitPresent=amount!=null && header.amountKind().equals("DEBIT");
                        boolean creditPresent=amount!=null && header.amountKind().equals("CREDIT");
                        if(debit!=null && isMoney(debit.text())) { amount=debit; debitPresent=true; creditPresent=false; }
                        else if(credit!=null && isMoney(credit.text())) { amount=credit; debitPresent=false; creditPresent=true; }
                        else if(amount!=null && !isMoney(amount.text())) amount=null;
                        if(amount==null) continue;
                        BigDecimal numeric=parseMoney(amount.text());
                        if(numeric==null) { malformed++; continue; }
                        String descriptionValue=recoveredDescription==null?description.text().trim():recoveredDescription;
                        if(recoveredDescription==null) {
                            RecoveredDescription ordered=orderedDescription(source,date,descriptionValue,numeric,periodStart,periodEnd);
                            if(ordered!=null) { descriptionValue=ordered.value(); description=ordered.evidence(); }
                        }
                        if(balance!=null && balanceCell!=null && date!=null) {
                            Element signed=corroboratedBalance(source,date,descriptionValue,numeric,balance,balanceCell);
                            if(signed!=null) {
                                BigDecimal original=balance;
                                balance=lastOcrMoney(signed.text()); balanceCell=signed;
                                supplementalEvidence.add(Map.of("kind","SIGNED_RUNNING_BALANCE",
                                    "tableSourceId",cells.get(header.balance()).id(),"sourceId",signed.id(),
                                    "tableValue",original,"observedValue",balance));
                            }
                        }
                        String descriptionText=descriptionValue.toLowerCase(Locale.ROOT);
                        String direction=debitPresent ? "DEBIT" : creditPresent ? "CREDIT" :
                            amount.text().trim().endsWith("-") || amount.text().trim().startsWith("-") ? "DEBIT" :
                            descriptionText.matches(".*\\b(deposit|credit|refund|payroll)\\b.*") ? "CREDIT" :
                            descriptionText.matches(".*\\b(withdrawal|debit|purchase|check|payment|fee|bill pay|transfer to savings)\\b.*") ? "DEBIT" : null;
                        Element directionEvidence=amount;
                        if(direction==null) {
                            SectionDirection section=sectionDirection(source,date,descriptionValue,amount,periodStart,periodEnd);
                            if(section!=null) { direction=section.direction(); directionEvidence=section.heading(); }
                        }
                        if(previousBalance!=null && balance!=null) {
                            BigDecimal delta=balance.subtract(previousBalance);
                            String balanceDirection=delta.signum()>0?"CREDIT":delta.signum()<0?"DEBIT":null;
                            if(delta.abs().compareTo(numeric.abs())==0 && balanceDirection!=null) {
                                if(direction!=null && !direction.equals(balanceDirection)) { direction=null; unresolvedRows++; }
                                else { direction=balanceDirection; directionEvidence=balanceCell; }
                                balanceChecks.add(Map.of("previousSourceId",previousBalanceCell.id(),"currentSourceId",balanceCell.id(),
                                    "amountSourceId",amount.id(),"delta",delta,"status","PASS"));
                            } else if(delta.signum()!=0) {
                                balanceConflicts++;
                                balanceDiscrepancies.add(Map.of("previousSourceId",previousBalanceCell.id(),
                                    "currentSourceId",balanceCell.id(),"amountSourceId",amount.id(),
                                    "balanceDelta",delta,"transactionAmount",numeric));
                            }
                        }
                        if(balance!=null) { previousBalance=balance; previousBalanceCell=balanceCell; }
                        LocalDate parsed=parseDate(date==null?null:date.text(),periodStart,periodEnd);
                        if(parsed==null && date!=null) {
                            Element corroborated=corroboratedDate(source,date,descriptionValue,numeric);
                            if(corroborated!=null) {
                                var token=Pattern.compile("(?i)^([a-z]{3,9}\\s+\\d{1,2})\\b").matcher(corroborated.text().trim());
                                if(token.find()) parsed=parseDate(token.group(1),periodStart,periodEnd);
                                if(parsed!=null) {
                                    supplementalEvidence.add(Map.of("kind","TRANSACTION_DATE","tableSourceId",date.id(),
                                        "sourceId",corroborated.id(),"date",parsed.toString()));
                                    date=corroborated;
                                }
                            }
                        }
                        if(parsed==null) { unresolvedRows++; continue; }
                        // Preserve a partial row for review when the direction is unknown.
                        if(direction==null) unresolvedRows++;
                        String signature=(date==null?"":date.text().trim())+"|"+descriptionValue+"|"+
                            numeric.stripTrailingZeros()+"|"+direction;
                        if(!seenTransactions.add(signature)) continue;
                        transactions.add(new Transaction(field(parsed,parsed==null?Status.UNSUPPORTED:Status.EXTRACTED,date,
                                date==null?null:"TABLE_DATE"),
                            field(descriptionValue,Status.EXTRACTED,description,"TABLE_DESCRIPTION"),
                            field(numeric,Status.EXTRACTED,amount,"TABLE_AMOUNT"),
                            field(direction,direction==null?Status.UNSUPPORTED:Status.EXTRACTED,directionEvidence,"TABLE_DEBIT_CREDIT_COLUMN")));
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
                    if(section.kind().equals("BENEFIT_INFORMATION")) continue;
                    for(var row:rows(table,section.headerRow()+1)) {
                        if(row.get(0).row()>=section.endRow()) break;
                        if(isPaystubHeader(row)) continue;
                        Map<Integer,Element> cells=byColumn(row);
                        Element descriptionCell=cells.get(section.descriptionCol());
                        if(descriptionCell==null || descriptionCell.text().isBlank() || isSectionLabel(descriptionCell.text())
                            || isSummaryRow(descriptionCell.text())) continue;
                        String descriptionText=section.combinedAmount()?descriptionBeforeTrailingMoney(descriptionCell.text()):
                            parseLeadingMoney(descriptionCell.text())!=null?trailingDescription(descriptionCell.text()):descriptionCell.text().trim();
                        if(descriptionText.isBlank() || isNonFinancialLineItem(descriptionText)) continue;
                        Element amount=section.combinedAmount() && parseTrailingMoney(descriptionCell.text())!=null
                            ?descriptionCell:firstMoney(cells.get(section.currentCol()));
                        Element ytd=firstMoney(cells.get(section.ytdCol()));
                        BigDecimal currentValue=section.combinedAmount()?parseTrailingMoney(descriptionCell.text()):
                            amount==null?null:parseMoney(amount.text());
                        BigDecimal ytdValue=ytd==null?null:parseMoney(ytd.text());
                        if(ytdValue==null) {
                            Element mergedYtd=mergedYtdCell(cells,section);
                            if(mergedYtd!=null) { ytdValue=parseLeadingMoney(mergedYtd.text()); ytd=mergedYtd; }
                        }
                        if(currentValue==null && ytdValue==null) continue;
                        if(currentValue!=null && ytdValue!=null) {
                            RecoveredDescription label=corroboratedPayrollLabel(source,descriptionCell,descriptionText,currentValue,ytdValue);
                            if(label!=null) {
                                supplementalEvidence.add(Map.of("kind","PAYROLL_LABEL_OCR","originalSourceId",descriptionCell.id(),
                                    "originalText",descriptionText,"ocrSourceId",label.evidence().id(),"ocrText",label.evidence().text()));
                                descriptionText=label.value(); descriptionCell=label.evidence();
                            }
                        }
                        String signature=section.kind()+"|"+descriptionText+"|"+
                            Objects.toString(currentValue,"")+"|"+Objects.toString(ytdValue,"");
                        if(!seenItems.add(signature)) continue;
                        Map<String,Field<?>> item=new LinkedHashMap<>();
                        item.put("description",field(descriptionText,Status.EXTRACTED,descriptionCell,"TABLE_DESCRIPTION"));
                        Element currentEvidence=amount==null?descriptionCell:amount;
                        item.put("amount",currentValue==null?missingMoney():field(currentValue,Status.EXTRACTED,currentEvidence,"TABLE_CURRENT_AMOUNT"));
                        Element ytdEvidence=ytd==null?descriptionCell:ytd;
                        item.put("yearToDateAmount",ytdValue==null?missingMoney():field(ytdValue,Status.EXTRACTED,ytdEvidence,"TABLE_YTD_AMOUNT"));
                        switch(section.kind()) {
                            case "EARNINGS" -> earnings.add(item);
                            case "DEDUCTIONS" -> deductions.add(item);
                            case "CONTRIBUTIONS" -> contributions.add(item);
                            default -> { }
                        }
                    }
                }
                int after=earnings.size()+deductions.size()+contributions.size();
                tableResults.add(Map.of("tableId",table.id(),"kind","PAYSTUB_LINE_ITEMS","rowsExtracted",after-before,
                    "status",malformed==0?"ASSESSED":"INCOMPLETE"));
            }
        }
        if(type==Type.BANK_STATEMENT) {
            int checks=extractCheckSummary(tables,source,transactions,seenTransactions,periodStart,periodEnd);
            if(checks>0) tableResults.add(Map.of("kind","CHECK_SUMMARY","rowsExtracted",checks,"status","ASSESSED"));
            int ocrChecks=extractOcrCheckRows(source,transactions,seenTransactions,periodStart,periodEnd);
            if(ocrChecks>0) tableResults.add(Map.of("kind","OCR_CHECK_SUMMARY","rowsExtracted",ocrChecks,"status","ASSESSED"));
            int fees=extractOcrFeeContinuations(source,transactions,seenTransactions);
            if(fees>0) tableResults.add(Map.of("kind","OCR_FEE_CONTINUATIONS","rowsExtracted",fees,"status","ASSESSED"));
        }
        if(type==Type.PAYSTUB) {
            int added=extractOcrPayroll(source,earnings,deductions,contributions,seenItems,supplementalEvidence);
            enrichSeparatedPayrollColumns(source,earnings,supplementalEvidence);
            enrichSeparatedPayrollColumns(source,deductions,supplementalEvidence);
            enrichSeparatedPayrollColumns(source,contributions,supplementalEvidence);
            if(added>0) {
                recognized++;
                tableResults.add(Map.of("kind","OCR_TEXT_PAYROLL","rowsExtracted",added,"status","ASSESSED"));
            }
        }
        if(type==Type.BANK_STATEMENT && recognized==0) {
            int before=transactions.size();
            int candidateLines=0;
            for(Element element:source.collectionElements()) {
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
                Element continuation=wrappedContinuation(source,element);
                if(continuation!=null) {
                    description=description+" "+continuation.text().trim();
                    supplementalEvidence.add(Map.of("kind","WRAPPED_DESCRIPTION","sourceId",element.id(),
                        "continuationSourceId",continuation.id(),"continuationText",continuation.text(),"page",element.page()));
                }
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
        Map<String,Object> transactionDiscovery=Map.of();
        if(type==Type.BANK_STATEMENT) {
            var discovery=TransactionDiscovery.discover(source,transactions,periodStart,periodEnd);
            transactions.addAll(discovery.rows());
            transactionDiscovery=discovery.diagnostics();
        }
        transactions.sort(Comparator.comparing(t->t.transactionDate().value(),Comparator.nullsLast(Comparator.naturalOrder())));
        boolean applicable=type==Type.BANK_STATEMENT || type==Type.PAYSTUB;
        boolean parsedWithoutKnownErrors=recognized>0 && malformed==0 && unresolvedRows==0;
        var coverage=bankCoverage(type,source,transactions);
        var boundaryGaps=type==Type.BANK_STATEMENT?CollectionContinuity.possibleGaps(source,transactions)
            :List.<Map<String,Object>>of();
        var discoveryIntegrity=type==Type.BANK_STATEMENT
            ?CollectionIntegrity.assess(source,transactions,transactionDiscovery):Map.<String,Object>of();
        String status=!applicable?"NOT_APPLICABLE":malformed>0 || unresolvedRows>0 ||
            ((Number)discoveryIntegrity.getOrDefault("unresolvedCandidates",0)).intValue()>0 ||
            "INCOMPLETE".equals(coverage.get("status"))
            ?"INCOMPLETE":balanceConflicts==0 && boundaryGaps.isEmpty() && "COMPLETE".equals(coverage.get("status"))?"COMPLETE":"UNKNOWN";
        var assessment=new LinkedHashMap<String,Object>();
        assessment.put("status",status); assessment.put("recognizedTables",recognized);
        assessment.put("extractionStatus",recognized==0?"NO_RECOGNIZED_TABLE":parsedWithoutKnownErrors
            ?"ROWS_EXTRACTED":"ROWS_EXTRACTED_WITH_UNRESOLVED_VALUES");
        assessment.put("malformedAmounts",malformed); assessment.put("unresolvedRows",unresolvedRows);
        assessment.put("ocrUncertainRows",ocrUncertainRows);
        assessment.put("transactionCount",transactions.size()); assessment.put("otherEarningsCount",earnings.size());
        assessment.put("deductionCount",deductions.size()); assessment.put("employerContributionCount",contributions.size());
        assessment.put("tables",List.copyOf(tableResults)); assessment.put("completenessVerified","COMPLETE".equals(status));
        assessment.put("runningBalanceChecks",List.copyOf(balanceChecks));
        assessment.put("supplementalEvidence",List.copyOf(supplementalEvidence));
        assessment.put("runningBalanceConflicts",balanceConflicts);
        assessment.put("runningBalanceDiscrepancies",List.copyOf(balanceDiscrepancies));
        assessment.put("coverage",coverage);
        assessment.put("possibleUnrepresentedRows",boundaryGaps);
        assessment.put("transactionDiscovery",transactionDiscovery);
        assessment.put("discoveryIntegrity",discoveryIntegrity);
        assessment.put("completenessLimit","Bank coverage requires independent summary counts and amounts. Payroll coverage remains unknown without independent section totals and row counts.");
        return new Result(List.copyOf(transactions),List.copyOf(earnings),List.copyOf(deductions),
            List.copyOf(contributions),assessment);
    }

    private record TxHeader(int row,int date,int description,int debit,int credit,int amount,String amountKind,int balance) {}
    private record PayHeader(int headerRow,int endRow,int descriptionCol,int currentCol,int ytdCol,String kind,boolean combinedAmount) {}
    private record RecoveredDescription(String value,Element evidence) {}
    private static BigDecimal lastOcrMoney(String text) {
        var m=TEXT_TX_MONEY.matcher(text); BigDecimal last=null;
        while(m.find()) last=parseMoney(m.group());
        return last;
    }
    private static Element corroboratedDate(Source source,Element date,String description,BigDecimal amount) {
        if(date.text()==null || !date.text().trim().matches("\\d{1,2}") || amount==null) return null;
        String desc=description.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
        var matches=new ArrayList<Element>();
        for(Element e:source.collectionElements()) {
            if(e==null || e.page()!=date.page() || e.id()==null || !e.id().startsWith("#/local_ocr/")
                || e.confidence()==null || e.confidence()<85 || e.text()==null) continue;
            var token=Pattern.compile("(?i)^[a-z]{3,9}\\s+(\\d{1,2})\\b").matcher(e.text().trim());
            if(!token.find() || Integer.parseInt(token.group(1))!=Integer.parseInt(date.text().trim()) ||
                !e.text().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").contains(desc)) continue;
            var money=TEXT_TX_MONEY.matcher(e.text());
            while(money.find()) {
                BigDecimal n=parseMoney(money.group());
                if(n!=null && n.abs().compareTo(amount.abs())==0) { matches.add(e); break; }
            }
        }
        return matches.size()==1?matches.get(0):null;
    }
    /** Preserve a balance sign only when the same row independently displays both amounts. */
    private static Element corroboratedBalance(Source source,Element date,String description,BigDecimal amount,
                                                BigDecimal tableBalance,Element tableCell) {
        String desc=description.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
        if(desc.length()<4 || date.text()==null) return null;
        var matches=new ArrayList<Element>();
        for(Element e:source.collectionElements()) {
            if(e==null || e.page()!=tableCell.page() || e.id()==null || !e.id().startsWith("#/local_ocr/")
                || e.confidence()==null || e.confidence()<85 || e.text()==null) continue;
            String text=e.text().trim();
            if(!text.regionMatches(true,0,date.text().trim(),0,date.text().trim().length()) ||
                !text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").contains(desc)) continue;
            var m=TEXT_TX_MONEY.matcher(text); var numbers=new ArrayList<BigDecimal>();
            while(m.find()) { BigDecimal n=parseMoney(m.group()); if(n!=null) numbers.add(n); }
            if(numbers.size()!=2 || numbers.get(0).abs().compareTo(amount.abs())!=0) continue;
            BigDecimal observed=numbers.get(1);
            if(observed.abs().compareTo(tableBalance.abs())==0 && observed.signum()!=tableBalance.signum()) matches.add(e);
        }
        return matches.size()==1?matches.get(0):null;
    }
    private static Element wrappedContinuation(Source source,Element line) {
        if(line.box()==null) return null;
        double height=line.box().bottom()-line.box().top(); if(height<=0) return null;
        var next=source.collectionElements().stream().filter(e->e!=null && e.page()==line.page() && e.id()!=null
            && e.id().startsWith("#/local_ocr/") && e.box()!=null && e.box().top()>=line.box().bottom())
            .sorted(Comparator.comparingDouble(e->e.box().top())).findFirst().orElse(null);
        if(next==null || next.confidence()==null || next.confidence()<85 || next.box().top()-line.box().bottom()>height*1.5
            || next.box().left()<line.box().left()+15 || next.box().left()>line.box().left()+180
            || !next.text().trim().matches("[\\p{L}][\\p{L} ,.'’-]{1,70}")) return null;
        return next;
    }
    private static RecoveredDescription corroboratedPayrollLabel(Source source,Element original,String description,
            BigDecimal current,BigDecimal ytd) {
        if(!description.matches("[A-Za-z][A-Za-z0-9]{4,}")) return null;
        Pattern pattern=Pattern.compile("\\b([A-Za-z][A-Za-z0-9]{4,})\\s+(\\d[\\d,]*\\.\\d{2})\\s+(\\d[\\d,]*\\.\\d{2})");
        var matches=new ArrayList<RecoveredDescription>();
        for(Element e:source.collectionElements()) {
            if(e==null || e.page()!=original.page() || e.id()==null || !e.id().startsWith("#/local_ocr/")
                || e.confidence()==null || e.confidence()<85) continue;
            var m=pattern.matcher(e.text());
            while(m.find()) {
                String candidate=m.group(1); if(candidate.length()!=description.length()) continue;
                int differences=0; for(int i=0;i<candidate.length();i++) if(candidate.charAt(i)!=description.charAt(i)) differences++;
                if(differences==1 && parseMoney(m.group(2)).compareTo(current)==0 && parseMoney(m.group(3)).compareTo(ytd)==0)
                    matches.add(new RecoveredDescription(candidate,e));
            }
        }
        return matches.size()==1?matches.get(0):null;
    }
    private static RecoveredDescription orderedDescription(Source source,Element date,String original,BigDecimal amount,
            LocalDate start,LocalDate end) {
        if(date==null) return null;
        LocalDate expected=parseDate(date.text(),start,end); if(expected==null) return null;
        Pattern prefix=Pattern.compile("(?i)^(\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{2,4}|[a-z]{3,9}\\s+\\d{1,2}|\\d{1,2}\\s+[a-z]{3,9})\\s+(.+)$");
        var found=new ArrayList<RecoveredDescription>();
        for(Element line:source.collectionElements()) {
            if(line==null || line.page()!=date.page() || line.id()==null || !line.id().startsWith("#/local_ocr/")
                || line.confidence()==null || line.confidence()<85) continue;
            var m=prefix.matcher(line.text().trim());
            if(!m.matches() || !expected.equals(parseDate(m.group(1),start,end))) continue;
            var money=TEXT_TX_MONEY.matcher(m.group(2)); if(!money.find()) continue;
            BigDecimal reading=parseMoney(money.group());
            if(reading==null || reading.abs().compareTo(amount.abs())!=0) continue;
            String candidate=m.group(2).substring(0,money.start()).trim();
            if(!headerKey(candidate).equals(headerKey(original)) && tokenBag(candidate).equals(tokenBag(original)))
                found.add(new RecoveredDescription(candidate,line));
        }
        return found.size()==1?found.get(0):null;
    }
    private static List<String> tokenBag(String text) {
        return Arrays.stream(headerKey(text).split(" ")).sorted().toList();
    }
    private record SectionDirection(String direction,Element heading) {}
    private static SectionDirection sectionDirection(Source source,Element date,String description,Element amount,
            LocalDate start,LocalDate end) {
        if(date==null || amount==null) return null;
        LocalDate expected=parseDate(date.text(),start,end); BigDecimal money=parseMoney(amount.text());
        if(expected==null || money==null) return null;
        var lines=source.collectionElements().stream().filter(e->e!=null && e.page()==date.page() && e.id()!=null
            && e.id().startsWith("#/local_ocr/") && e.box()!=null && e.text()!=null)
            .sorted(Comparator.comparingDouble(e->e.box().top())).toList();
        Pattern row=Pattern.compile("^(\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{2,4})\\s+(.+)$");
        var matches=new ArrayList<SectionDirection>(); Element heading=null; String direction=null;
        for(Element line:lines) {
            String key=headerKey(line.text());
            if(key.matches("deposits (and other credits|credits)|deposits and other credits|credits")) { heading=line; direction="CREDIT"; continue; }
            if(key.matches("withdrawals (and other debits|deductions)|withdrawals and other debits|other debits|debits")) { heading=line; direction="DEBIT"; continue; }
            if(key.startsWith("total ") || key.startsWith("summary ") || key.equals("account summary")) { heading=null; direction=null; continue; }
            if(heading==null || line.confidence()==null || line.confidence()<85) continue;
            var m=row.matcher(line.text().trim());
            if(!m.matches() || !expected.equals(parseDate(m.group(1),start,end))) continue;
            var numbers=TEXT_TX_MONEY.matcher(m.group(2)); boolean amountMatches=false;
            while(numbers.find()) { BigDecimal n=parseMoney(numbers.group()); if(n!=null && n.abs().compareTo(money.abs())==0) amountMatches=true; }
            String normalized=headerKey(description);
            String lineKey=headerKey(m.group(2));
            long shared=Arrays.stream(normalized.split(" ")).filter(t->t.length()>=4 && lineKey.contains(t)).count();
            if(amountMatches && shared>=2 && line.box().top()-heading.box().top()<300)
                matches.add(new SectionDirection(direction,heading));
        }
        return matches.size()==1?matches.get(0):null;
    }
    private static RecoveredDescription checkDescription(Source source,Element date,Element amount,LocalDate start,LocalDate end) {
        if(date==null || amount==null || !isMoney(amount.text())) return null;
        boolean checkHeader=source.collectionElements().stream().anyMatch(e->e!=null && e.page()==date.page()
            && e.id()!=null && e.id().startsWith("#/local_ocr/") && headerKey(e.text()).contains("check no"));
        if(!checkHeader) return null;
        LocalDate expected=parseDate(date.text(),start,end); BigDecimal value=parseMoney(amount.text());
        if(expected==null || value==null) return null;
        var pattern=Pattern.compile("(?i)^([a-z]{3,9}\\s+\\d{1,2}|\\d{1,2}\\s+[a-z]{3,9})\\s+(\\d{3,})\\s+([+-]?\\d[\\d,]*\\.\\d{2}\\s*-?).*");
        var matches=new ArrayList<RecoveredDescription>();
        for(Element e:source.collectionElements()) if(e!=null && e.page()==date.page() && e.id()!=null
            && e.id().startsWith("#/local_ocr/") && e.confidence()!=null && e.confidence()>=85) {
            var m=pattern.matcher(e.text().trim());
            if(m.matches() && expected.equals(parseDate(m.group(1),start,end))) {
                BigDecimal reading=parseMoney(m.group(3));
                if(reading!=null && reading.abs().compareTo(value.abs())==0)
                    matches.add(new RecoveredDescription("Check #"+m.group(2),e));
            }
        }
        return matches.size()==1?matches.get(0):null;
    }
    private static int extractCheckSummary(List<Table> tables,Source source,List<Transaction> output,
            Set<String> seen,LocalDate start,LocalDate end) {
        Element title=source.elements().stream().filter(e->e!=null && headerKey(e.text()).equals("summary by check number"))
            .findFirst().orElse(null);
        if(title==null) return 0;
        int count=0;
        for(Table table:tables) {
            var headers=rows(table,0);
            if(headers.isEmpty()) continue;
            Element first=headers.get(0).get(0);
            if(first.page()!=title.page() || first.box()==null || title.box()==null
                || Math.abs(first.box().top()-title.box().top())>100) continue;
            var header=byColumn(headers.get(0));
            var groups=new ArrayList<int[]>();
            for(var cell:header.entrySet()) {
                int c=cell.getKey();
                if(headerKey(cell.getValue().text()).equals("number") && header.containsKey(c+1) && header.containsKey(c+2)
                    && headerKey(header.get(c+1).text()).equals("date") && headerKey(header.get(c+2).text()).equals("amount"))
                    groups.add(new int[]{c,c+1,c+2});
            }
            if(groups.isEmpty()) continue;
            for(var row:rows(table,headers.get(0).get(0).row()+1)) {
                var cells=byColumn(row);
                for(int[] group:groups) {
                    Element number=cells.get(group[0]),date=cells.get(group[1]),amount=cells.get(group[2]);
                    if(number==null || date==null || amount==null || !number.text().trim().matches("\\d{3,}\\*?")
                        || !isMoney(amount.text())) continue;
                    LocalDate parsed=parseDate(date.text(),start,end); BigDecimal value=parseMoney(amount.text());
                    if(parsed==null || value==null) continue;
                    String label="Check #"+number.text().trim().replace("*","");
                    if(!seen.add(parsed+"|"+label+"|"+value.stripTrailingZeros()+"|DEBIT")) continue;
                    output.add(new Transaction(field(parsed,Status.EXTRACTED,date,"CHECK_DATE"),
                        field(label,Status.EXTRACTED,number,"CHECK_NUMBER"),field(value.abs(),Status.EXTRACTED,amount,"CHECK_AMOUNT"),
                        field("DEBIT",Status.EXTRACTED,title,"CHECK_SUMMARY_DIRECTION")));
                    count++;
                }
            }
        }
        return count;
    }
    private static int extractOcrCheckRows(Source source,List<Transaction> output,Set<String> seen,
            LocalDate start,LocalDate end) {
        int count=0;
        for(Element header:source.collectionElements()) {
            if(header==null || header.id()==null || !header.id().startsWith("#/local_ocr/")
                || header.text()==null || header.confidence()==null || header.confidence()<75
                || !headerKey(header.text()).equals("serial date amount")) continue;
            boolean inCheckSection=source.collectionElements().stream().anyMatch(e->e!=null && e.page()==header.page()
                && e.id()!=null && e.id().startsWith("#/local_ocr/")
                && headerKey(e.text()).contains("checking transactions") && e.box()!=null && header.box()!=null
                && e.box().top()<=header.box().top() && header.box().top()-e.box().bottom()<=80);
            if(!inCheckSection) continue;
            for(Element row:source.collectionElements()) {
                if(row==null || row.page()!=header.page() || row.id()==null || !row.id().startsWith("#/local_ocr/")
                    || row.text()==null || row.confidence()==null || row.confidence()<85
                    || row.box()==null || header.box()==null || row.box().top()<=header.box().top()
                    || row.box().top()-header.box().bottom()>60) continue;
                var match=Pattern.compile("^(\\d{3,})\\s+(\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?)\\s+([+-]?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2})$")
                    .matcher(row.text().trim());
                if(!match.matches()) continue;
                LocalDate date=parseDate(match.group(2),start,end);
                BigDecimal amount=parseMoney(match.group(3));
                if(date==null || amount==null) continue;
                String description="Check #"+match.group(1);
                String signature=date+"|"+description+"|"+amount.abs().stripTrailingZeros()+"|DEBIT";
                if(!seen.add(signature)) continue;
                output.add(new Transaction(field(date,Status.EXTRACTED,row,"OCR_CHECK_DATE"),
                    field(description,Status.EXTRACTED,row,"OCR_CHECK_SERIAL"),
                    field(amount.abs(),Status.EXTRACTED,row,"OCR_CHECK_AMOUNT"),
                    field("DEBIT",Status.EXTRACTED,header,"OCR_CHECK_SECTION")));
                count++;
            }
        }
        return count;
    }
    private static int extractOcrFeeContinuations(Source source,List<Transaction> output,Set<String> seen) {
        int count=0;
        var elements=source.collectionElements();
        for(Element label:elements) {
            if(label==null || label.id()==null || !label.id().startsWith("#/local_ocr/") || label.text()==null
                || label.confidence()==null || label.confidence()<85 || !headerKey(label.text()).equals("fee assessed")
                || label.box()==null) continue;
            var continuations=elements.stream().filter(e->e!=null && e.page()==label.page() && e.id()!=null
                && e.id().startsWith("#/local_ocr/") && e.text()!=null && e.confidence()!=null && e.confidence()>=85
                && e.box()!=null && e.box().top()>=label.box().top() && e.box().top()-label.box().bottom()<=28
                && e.text().trim().matches("(?i)^by\\s+non[- ]td\\s+bank\\s+[-+]?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}$"))
                .toList();
            if(continuations.size()!=1) continue;
            Element amountLine=continuations.get(0);
            Matcher money=TEXT_TX_MONEY.matcher(amountLine.text());
            if(!money.find()) continue;
            BigDecimal amount=parseMoney(money.group());
            if(amount==null) continue;
            var previous=output.stream().filter(tx->tx.transactionDate().value()!=null
                && tx.transactionDate().evidence()!=null && tx.transactionDate().evidence().page()==label.page()
                && tx.description().value()!=null && tx.description().value().toLowerCase(Locale.ROOT).contains("withdrawal")
                && tx.transactionDate().evidence().sourceId()!=null)
                .filter(tx->{ Element dateElement=elements.stream().filter(e->e!=null && e.id()!=null
                    && e.id().equals(tx.transactionDate().evidence().sourceId())).findFirst().orElse(null);
                    return dateElement!=null && dateElement.box()!=null && dateElement.box().top()<=label.box().top()
                        && label.box().top()-dateElement.box().bottom()<=16; })
                .max(Comparator.comparingDouble(tx->elements.stream().filter(e->e!=null && e.id()!=null
                    && e.id().equals(tx.transactionDate().evidence().sourceId())).findFirst().orElseThrow().box().top()))
                .orElse(null);
            if(previous==null) continue;
            String description=label.text().trim()+" "+amountLine.text().trim().replaceAll("\\s+[-+]?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}$","").trim();
            String signature=previous.transactionDate().value()+"|"+description+"|"+amount.abs().stripTrailingZeros()+"|DEBIT";
            if(!seen.add(signature)) continue;
            var descriptionEvidence=new Evidence(label.id(),label.page(),label.text()+" | "+amountLine.text());
            output.add(new Transaction(previous.transactionDate(),
                new Field<>(description,Status.EXTRACTED,Origin.EXPLICIT,descriptionEvidence,null,100),
                field(amount.abs(),Status.EXTRACTED,amountLine,"OCR_FEE_AMOUNT"),
                field("DEBIT",Status.EXTRACTED,label,"OCR_FEE_LABEL")));
            count++;
        }
        return count;
    }
    private static Map<String,Object> bankCoverage(Type type,Source source,List<Transaction> transactions) {
        var details=new LinkedHashMap<String,Object>();
        details.put("status","UNKNOWN");
        if(type!=Type.BANK_STATEMENT) return details;
        Integer credits=null,debits=null; BigDecimal creditTotal=null,debitTotal=null;
        Pattern countLabel=Pattern.compile("(?i)^(\\d+)\\s+(deposits?|credits?|withdrawals?|debits?|checks?)(?:\\s+and\\s+other\\s+(?:credits?|debits?))?(?:\\s+[-+]?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{2})?\\s*-?)?\\.*$");
        for(Table table:tables(source.elements())) for(var row:rows(table,0)) {
            var cells=byColumn(row); Element label=cells.get(0),value=cells.get(1);
            if(label==null || value==null || !isMoney(value.text())) continue;
            var match=countLabel.matcher(label.text().trim());
            if(!match.matches()) continue;
            int n; try { n=Integer.parseInt(match.group(1)); } catch(NumberFormatException e) { continue; }
            BigDecimal amount=parseMoney(value.text()); if(amount==null) continue;
            if(match.group(2).matches("(?i)deposits?|credits?")) { credits=n; creditTotal=amount.abs(); }
            else { debits=n; debitTotal=amount.abs(); }
        }
        for(Element line:source.collectionElements()) {
            if(line==null || line.id()==null || !line.id().startsWith("#/local_ocr/") || line.confidence()==null
                || line.confidence()<85 || line.text()==null) continue;
            var match=countLabel.matcher(line.text().trim()); if(!match.matches()) continue;
            var amounts=TEXT_TX_MONEY.matcher(line.text()); var readings=new ArrayList<BigDecimal>();
            while(amounts.find()) { BigDecimal n=parseMoney(amounts.group()); if(n!=null) readings.add(n.abs()); }
            if(readings.size()!=1) continue;
            int n; try { n=Integer.parseInt(match.group(1)); } catch(NumberFormatException e) { continue; }
            BigDecimal amount=readings.get(0); boolean credit=match.group(2).matches("(?i)deposits?|credits?");
            if(credit) {
                if(credits!=null && (credits!=n || creditTotal.compareTo(amount)!=0)) return Map.of("status","UNKNOWN","reason","CONFLICTING_SUMMARY");
                credits=n; creditTotal=amount;
            } else {
                if(debits!=null && (debits!=n || debitTotal.compareTo(amount)!=0)) return Map.of("status","UNKNOWN","reason","CONFLICTING_SUMMARY");
                debits=n; debitTotal=amount;
            }
        }
        for(Element label:source.collectionElements()) {
            if(label==null || label.text()==null) continue;
            var match=countLabel.matcher(label.text().trim());
            if(!match.matches()) continue;
            int n; try { n=Integer.parseInt(match.group(1)); } catch(NumberFormatException e) { continue; }
            var readings=new ArrayList<BigDecimal>();
            var inLabel=TEXT_TX_MONEY.matcher(label.text());
            while(inLabel.find()) { BigDecimal value=parseMoney(inLabel.group()); if(value!=null) readings.add(value.abs()); }
            if(readings.isEmpty() && label.box()!=null) {
                double labelY=(label.box().top()+label.box().bottom())/2.0;
                for(Element amount:source.collectionElements()) {
                    if(amount==null || amount==label || amount.page()!=label.page() || amount.text()==null
                        || amount.box()==null || amount.box().left()<label.box().right()
                        || Math.abs((amount.box().top()+amount.box().bottom())/2.0-labelY)>3.0 || !isMoney(amount.text())) continue;
                    BigDecimal value=parseMoney(amount.text()); if(value!=null) readings.add(value.abs());
                }
            }
            if(readings.size()!=1) continue;
            BigDecimal amount=readings.get(0);
            boolean credit=match.group(2).matches("(?i)deposits?|credits?");
            if(credit) {
                if(credits!=null && (credits!=n || creditTotal.compareTo(amount)!=0)) return Map.of("status","UNKNOWN","reason","CONFLICTING_SUMMARY");
                credits=n; creditTotal=amount;
            } else {
                if(debits!=null && (debits!=n || debitTotal.compareTo(amount)!=0)) return Map.of("status","UNKNOWN","reason","CONFLICTING_SUMMARY");
                debits=n; debitTotal=amount;
            }
        }
        if(credits==null || debits==null || creditTotal==null || debitTotal==null) return details;
        int actualCredits=0,actualDebits=0,unresolved=0; BigDecimal c=BigDecimal.ZERO,d=BigDecimal.ZERO;
        for(Transaction row:transactions) {
            if(row.transactionDate().value()==null || row.amount().value()==null || row.direction().value()==null
                || row.description().value()==null) { unresolved++; continue; }
            if(row.direction().value().equals("CREDIT")) { actualCredits++; c=c.add(row.amount().value().abs()); }
            else if(row.direction().value().equals("DEBIT")) { actualDebits++; d=d.add(row.amount().value().abs()); }
            else unresolved++;
        }
        boolean match=credits==actualCredits && debits==actualDebits && creditTotal.compareTo(c)==0 && debitTotal.compareTo(d)==0 && unresolved==0;
        details.put("expectedCredits",credits); details.put("expectedDebits",debits);
        details.put("observedCredits",actualCredits); details.put("observedDebits",actualDebits);
        details.put("expectedCreditAmount",creditTotal); details.put("expectedDebitAmount",debitTotal);
        details.put("observedCreditAmount",c); details.put("observedDebitAmount",d);
        details.put("status",match?"COMPLETE":"INCOMPLETE");
        return details;
    }
    // Enrich only a unique, same-page row with an exact normalized description.
    // Existing amounts are never replaced, even when OCR disagrees.
    static void enrichDeduction(List<Map<String,Field<?>>> rows,String description,BigDecimal current,
            BigDecimal ytd,Element ocr,List<Map<String,Object>> evidence) {
        String key=headerKey(description);
        var matches=rows.stream().filter(row->{
            Field<?> label=row.get("description");
            return label!=null && label.value() instanceof String text && headerKey(text).equals(key)
                && label.evidence()!=null && label.evidence().page()==ocr.page();
        }).toList();
        if(matches.size()!=1) return;
        var row=matches.get(0);
        Field<?> amount=row.get("amount"), year=row.get("yearToDateAmount");
        boolean currentConflict=amount!=null && amount.value() instanceof BigDecimal n && current!=null && n.compareTo(current)!=0;
        boolean ytdConflict=year!=null && year.value() instanceof BigDecimal n && ytd!=null && n.compareTo(ytd)!=0;
        if(currentConflict || ytdConflict) {
            evidence.add(Map.of("kind","PAYROLL_OCR_CONFLICT","ocrSourceId",ocr.id(),"description",description));
            // Conflicting OCR readings cannot establish a value. Keep a table
            // value intact, but withdraw an earlier OCR-only enrichment.
            if(currentConflict && ocrOnly(amount)) row.put("amount",uncertain(amount));
            if(ytdConflict && ocrOnly(year)) row.put("yearToDateAmount",uncertain(year));
            return;
        }
        if((amount==null || (amount.value()==null && amount.status()==Status.MISSING)) && current!=null) {
            row.put("amount",field(current,Status.EXTRACTED,ocr,"OCR_CURRENT_AMOUNT"));
            evidence.add(Map.of("kind","PAYROLL_CURRENT_OCR","ocrSourceId",ocr.id(),"description",description));
        }
        if((year==null || (year.value()==null && year.status()==Status.MISSING)) && ytd!=null) {
            row.put("yearToDateAmount",field(ytd,Status.EXTRACTED,ocr,"OCR_YTD_AMOUNT"));
            evidence.add(Map.of("kind","PAYROLL_YTD_OCR","ocrSourceId",ocr.id(),"description",description));
        }
    }
    // Vision may return each table cell as a separate OCR element. Fill only a
    // missing YTD value when the table's label and current amount agree with a
    // unique OCR row under explicit Current and YTD headers.
    static void enrichSeparatedPayrollColumns(Source source,List<Map<String,Field<?>>> rows,
            List<Map<String,Object>> evidence) {
        var cells=source.collectionElements().stream().filter(Objects::nonNull)
            .filter(e->e.id()!=null && e.id().startsWith("#/local_ocr/") && e.box()!=null
                && e.text()!=null && e.confidence()!=null && e.confidence()>=90).toList();
        for(var row:rows) {
            Field<?> label=row.get("description"), current=row.get("amount"), year=row.get("yearToDateAmount");
            if(label==null || !(label.value() instanceof String name) || label.evidence()==null
                || current==null || !(current.value() instanceof BigDecimal amount)
                || year==null || year.status()!=Status.MISSING || year.value()!=null) continue;
            int page=label.evidence().page();
            var labels=cells.stream().filter(e->e.page()==page && headerKey(e.text()).equals(headerKey(name))).toList();
            if(labels.size()!=1) continue;
            Element anchor=labels.get(0);
            var headers=cells.stream().filter(e->e.page()==page && e.box().bottom()<anchor.box().top()
                && anchor.box().top()-e.box().bottom()<=100
                && headerKey(e.text()).matches("current|this period|ytd|year to date")).toList();
            var pairs=new ArrayList<List<Element>>();
            for(Element c:headers) if(headerKey(c.text()).matches("current|this period"))
                for(Element y:headers) if(headerKey(y.text()).matches("ytd|year to date")
                    && sameOcrRow(c,y) && centerX(y)>centerX(c)) pairs.add(List.of(c,y));
            if(pairs.isEmpty()) continue;
            double nearest=pairs.stream().mapToDouble(p->anchor.box().top()-p.get(0).box().bottom()).min().orElseThrow();
            var nearestPairs=pairs.stream().filter(p->Math.abs(anchor.box().top()-p.get(0).box().bottom()-nearest)<2).toList();
            if(nearestPairs.size()!=1) continue;
            var pair=nearestPairs.get(0);
            var currentCells=cells.stream().filter(e->e.page()==page && sameOcrRow(anchor,e)
                && Math.abs(centerX(e)-centerX(pair.get(0)))<=22 && isMoney(e.text())).toList();
            var yearCells=cells.stream().filter(e->e.page()==page && sameOcrRow(anchor,e)
                && Math.abs(centerX(e)-centerX(pair.get(1)))<=22 && isMoney(e.text())).toList();
            if(currentCells.size()!=1 || yearCells.size()!=1
                || parseMoney(currentCells.get(0).text()).compareTo(amount)!=0) continue;
            Element y=yearCells.get(0);
            row.put("yearToDateAmount",field(parseMoney(y.text()),Status.EXTRACTED,y,"OCR_ALIGNED_YTD_AMOUNT"));
            evidence.add(Map.of("kind","PAYROLL_ALIGNED_YTD_OCR","description",name,
                "labelSourceId",anchor.id(),"currentSourceId",currentCells.get(0).id(),
                "headerSourceId",pair.get(1).id(),"ocrSourceId",y.id()));
        }
    }
    private static double centerX(Element e) { return (e.box().left()+e.box().right())/2; }
    private static boolean sameOcrRow(Element a,Element b) {
        return a.box()!=null && b.box()!=null && a.page()==b.page()
            && Math.abs((a.box().top()+a.box().bottom())/2-(b.box().top()+b.box().bottom())/2)<=3;
    }
    private static boolean ocrOnly(Field<?> field) {
        return field!=null && field.evidence()!=null && field.evidence().sourceId()!=null
            && field.evidence().sourceId().startsWith("#/local_ocr/");
    }
    private static Field<?> uncertain(Field<?> field) {
        return new Field<>(null,Status.UNSUPPORTED,null,field.evidence(),0.0,0);
    }
    private static int extractOcrPayroll(Source source,List<Map<String,Field<?>>> earnings,
            List<Map<String,Field<?>>> deductions,List<Map<String,Field<?>>> contributions,Set<String> seen,
            List<Map<String,Object>> evidence) {
        String section=""; boolean earningsHeader=false, rateHours=false; int added=0;
        boolean needEarnings=earnings.isEmpty(), needDeductions=deductions.isEmpty(), needContributions=contributions.isEmpty();
        Pattern number=Pattern.compile("(?<![\\p{Alnum}])-?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2,4}-?(?!\\d)");
        var ocrLines=source.collectionElements().stream().filter(Objects::nonNull)
            .filter(e->e.id()!=null && e.id().startsWith("#/local_ocr/") && e.text()!=null)
            .sorted(Comparator.comparingInt(Element::page).thenComparingDouble(e->e.box()==null?0:e.box().top())
                .thenComparingDouble(e->e.box()==null?0:e.box().left())).toList();
        boolean grossSeen=false;
        for(int lineIndex=0;lineIndex<ocrLines.size();lineIndex++) {
            Element e=ocrLines.get(lineIndex);
            if(e==null || e.id()==null || !e.id().startsWith("#/local_ocr/") || e.text()==null) continue;
            String raw=e.text().trim(), key=headerKey(raw);
            if(key.startsWith("gross pay")) grossSeen=true;
            if(key.matches(".*(earnings.*rate.*hours.*this period|description current ytd|description amount ytd amount).*")) {
                rateHours=key.contains("rate") && key.contains("hours");
                boolean deductionSummaryAhead=grossSeen && ocrLines.subList(lineIndex+1,ocrLines.size()).stream()
                    .anyMatch(x->headerKey(x.text()).startsWith("total deductions"));
                if(deductionSummaryAhead) section="DEDUCTIONS";
                else if(section.equals("EARNINGS") && earningsHeader) section="";
                else if(key.contains("earnings")) section="EARNINGS";
                else if(section.isBlank()) section="EARNINGS";
                else section="DEDUCTIONS";
                earningsHeader=true; continue;
            }
            if(key.matches(".*(deductions|statutory|taxes withheld|before tax deduction|after tax deduction).*")) {
                section="DEDUCTIONS"; continue;
            }
            if(key.matches(".*(employer paid benefits|employer contributions).*")) {
                section="CONTRIBUTIONS"; continue;
            }
            if(key.matches(".*other benefits and information.*")) { section=""; continue; }
            if(section.isBlank() || key.matches(".*(gross pay|net pay|total deductions|total earnings|total taxes|paycheck summary|ytd:|current:).*")) continue;
            if(section.equals("EARNINGS")&&!needEarnings
                || section.equals("CONTRIBUTIONS")&&!needContributions) continue;
            var matches=new ArrayList<MatchResult>(); var matcher=number.matcher(raw);
            while(matcher.find()) matches.add(matcher.toMatchResult());
            if(matches.isEmpty()) continue;
            String description=raw.substring(0,matches.get(0).start()).replaceAll("[|:]+$","").trim();
            if(description.isBlank() || isSectionLabel(description) || isSummaryRow(description) || isNonFinancialLineItem(description)) continue;
            if(e.confidence()==null || e.confidence()<85) continue;
            BigDecimal current=null,ytd=null;
            if(matches.size()>=2) {
                MatchResult last=matches.get(matches.size()-1), prior=matches.get(matches.size()-2);
                if(section.equals("EARNINGS") && rateHours) {
                    current=parseMoney(last.group());
                    boolean hasRate=matches.stream().anyMatch(x->x.group().matches(".*\\.\\d{3,4}.*"));
                    if(hasRate && matches.size()>=4 || !hasRate && matches.size()>=3) ytd=parseMoney(prior.group());
                } else { current=parseMoney(prior.group()); ytd=parseMoney(last.group()); }
            } else current=parseMoney(matches.get(0).group());
            if(current==null && ytd==null) continue;
            if(section.equals("DEDUCTIONS") && !needDeductions) {
                enrichDeduction(deductions,description,current,ytd,e,evidence);
                continue;
            }
            String signature=section+"|"+description+"|"+Objects.toString(current,"")+"|"+Objects.toString(ytd,"");
            if(!seen.add(signature)) continue;
            Map<String,Field<?>> item=new LinkedHashMap<>();
            item.put("description",field(description,Status.EXTRACTED,e,"OCR_ROW_LABEL"));
            item.put("amount",current==null?missingMoney():field(current,Status.EXTRACTED,e,"OCR_CURRENT_AMOUNT"));
            item.put("yearToDateAmount",ytd==null?missingMoney():field(ytd,Status.EXTRACTED,e,"OCR_YTD_AMOUNT"));
            switch(section) {
                case "EARNINGS" -> earnings.add(item);
                case "DEDUCTIONS" -> deductions.add(item);
                case "CONTRIBUTIONS" -> contributions.add(item);
                default -> { continue; }
            }
            added++;
        }
        return added;
    }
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
            Map<Integer,Element> cells=byColumn(entry.getValue()); int date=-1,desc=-1,debit=-1,credit=-1,amount=-1,balance=-1; String kind="";
            for(var cell:cells.entrySet()) { String h=headerKey(cell.getValue().text()); int c=cell.getKey();
                if(h.matches("date|transaction date")) date=c;
                if(h.matches("description|transaction|details")) desc=c;
                if(h.matches("debits?|withdrawals?")) debit=c;
                if(h.matches("credits?|deposits?")) credit=c;
                if(h.matches("amount|transaction amount")) { amount=c; kind="AMOUNT"; }
                if(h.matches("running balance|balance|available balance")) balance=c;
            }
            if(date>=0 && desc>=0 && (debit>=0 || credit>=0 || amount>=0)) {
                out.add(new TxHeader(entry.getKey(),date,desc,debit,credit,amount,kind,balance));
                for(var cell:cells.entrySet()) {String h=headerKey(cell.getValue().text());
                    if(h.matches("debits?|withdrawals?")) kind="DEBIT";
                    if(h.matches("credits?|deposits?")) kind="CREDIT";}
                out.set(out.size()-1,new TxHeader(entry.getKey(),date,desc,debit,credit,amount,kind,balance));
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
            var descHeaders=new ArrayList<Map.Entry<Integer,Element>>();
            var currentHeaders=new ArrayList<Integer>(); var ytdHeaders=new ArrayList<Integer>();
            for(var cell:cells.entrySet()) {
                String h=headerKey(cell.getValue().text()); int c=cell.getKey();
                if(h.matches("description|earnings|deductions|item|tax|.*description.*|other benefits and information|employer paid benefits|employer contributions"))
                    descHeaders.add(cell);
                if(h.matches("current|this period|current amount|amount") || h.matches("description amount")) currentHeaders.add(c);
                if(h.matches("ytd|year to date|total to date|ytd amount|year to date amount")) ytdHeaders.add(c);
            }
            if(currentHeaders.isEmpty() && isSectionLabel(entry.getValue().get(0).text())) {
                String kind=sectionKind(entry.getValue().get(0).text());
                if(kind.equals("DEDUCTIONS")) {
                    for(var candidate:rows(table,entry.getKey()+1)) {
                        if(candidate.stream().anyMatch(e->isSectionLabel(e.text()))) break;
                        var candidateCells=byColumn(candidate);
                        var moneyCols=candidateCells.entrySet().stream().filter(e->isMoney(e.getValue().text()))
                            .map(Map.Entry::getKey).sorted().toList();
                        if(moneyCols.size()<2) continue;
                        int firstMoney=moneyCols.get(0), secondMoney=moneyCols.get(1);
                        int description=candidateCells.keySet().stream().filter(c->c<firstMoney)
                            .min(Integer::compareTo).orElse(-1);
                        if(description>=0) out.add(new PayHeader(entry.getKey(),Integer.MAX_VALUE,description,
                            firstMoney,secondMoney,"DEDUCTIONS",false));
                        break;
                    }
                }
            }
            for(int current:currentHeaders) {
                Map.Entry<Integer,Element> desc=descHeaders.stream().filter(x->x.getKey()<=current)
                    .max(Comparator.comparingInt(Map.Entry::getKey)).orElse(null);
                if(desc==null) continue;
                int ytd=ytdHeaders.stream().filter(c->c>current).min(Integer::compareTo).orElse(-1);
                if(current==desc.getKey() && !headerKey(desc.getValue().text()).contains("amount")) continue;
                String descText=headerKey(desc.getValue().text());
                String kind=descText.matches("description|description amount|item|tax")
                    ?(section.isBlank()?"EARNINGS":section):sectionKind(desc.getValue().text());
                out.add(new PayHeader(entry.getKey(),Integer.MAX_VALUE,desc.getKey(),current,ytd,kind,
                    current==desc.getKey()));
            }
        }
        for(int i=0;i<out.size();i++) {
            PayHeader h=out.get(i); int end=out.stream().mapToInt(PayHeader::headerRow)
                .filter(row->row>h.headerRow()).min().orElse(Integer.MAX_VALUE);
            out.set(i,new PayHeader(h.headerRow(),end,h.descriptionCol(),h.currentCol(),h.ytdCol(),h.kind(),h.combinedAmount()));
        }
        return out;
    }
    private static Element mergedYtdCell(Map<Integer,Element> cells,PayHeader header) {
        if(header.kind().equals("EARNINGS") && header.ytdCol()>=0) {
            for(var e:cells.entrySet()) if(e.getKey()==header.ytdCol()+1 && parseLeadingMoney(e.getValue().text())!=null
                && !trailingDescription(e.getValue().text()).isBlank())
                return e.getValue();
        }
        return null;
    }
    private static BigDecimal parseTrailingMoney(String text) {
        if(text==null) return null;
        var m=Pattern.compile("(?i)(\\$?\\s*-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}-?)\\s*$").matcher(text.trim());
        return m.find()?parseMoney(m.group(1)):null;
    }
    private static BigDecimal parseLeadingMoney(String text) {
        if(text==null) return null;
        var m=Pattern.compile("(?i)^\\s*(\\$?\\s*-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}-?)\\b").matcher(text);
        return m.find()?parseMoney(m.group(1)):null;
    }
    private static String trailingDescription(String text) {
        if(text==null) return "";
        return text.replaceFirst("^\\s*\\$?\\s*-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}-?\\s*","").trim();
    }
    private static String descriptionBeforeTrailingMoney(String text) {
        if(text==null) return "";
        return text.replaceFirst("\\s+\\$?\\s*-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}-?\\s*$","").trim();
    }
    private static boolean isPaystubHeader(List<Element> row) {
        String text=row.stream().map(Element::text).map(CollectionExtractor::headerKey).reduce("",(a,b)->a+" "+b);
        return text.matches(".*\\b(description|earnings|deductions)\\b.*") && text.matches(".*\\b(amount|current|ytd|year to date|this period)\\b.*");
    }
    private static boolean isSectionLabel(String text) { return headerKey(text).matches(
        "earnings|deductions|pre tax deductions|pre tax deduction|before tax deduction|after tax deduction|before tax deductions|after tax deductions|statutory|other|taxes|taxes withheld|contributions|benefits|employer paid benefits|other benefits and information"); }
    private static boolean isNonFinancialLineItem(String text) {
        return headerKey(text).matches(".*(loan amt paid|vac hrs|sick hrs|title|representative|important notes|gross pay|net pay|total deductions|total earnings|total taxes).*" );
    }
    private static boolean isSummaryRow(String text) {
        String h=headerKey(text);
        return h.matches("gross pay|net pay|total( .*)?|paycheck summary|gross earnings|year to date totals");
    }
    private static String sectionKind(String text) { String h=headerKey(text);
        if(h.equals("other benefits and information")) return "BENEFIT_INFORMATION";
        if(h.contains("employer paid benefits")||h.contains("employer contribution")) return "CONTRIBUTIONS";
        if(h.contains("deduction")||h.contains("tax")||h.equals("statutory")) return "DEDUCTIONS";
        return "EARNINGS";
    }
    private static boolean isMoney(String text) { return text!=null && AMOUNT.matcher(text.trim()).matches(); }
    private static Element firstMoney(Element e) { return e!=null && isMoney(e.text())?e:null; }
    private static BigDecimal parseMoney(String raw) { if(raw==null) return null; try {
        String s=raw.replace("$","").replace(",","").trim(); boolean trailing=s.endsWith("-");
        if(trailing) s="-"+s.substring(0,s.length()-1).trim(); return new BigDecimal(s);
    } catch(NumberFormatException ex) { return null; } }
    private static LocalDate parseDate(String raw,LocalDate periodStart,LocalDate periodEnd) {
        if(raw==null) return null; String s=raw.trim();
        for(DateTimeFormatter f:List.of(DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("M/d/uuuu"),DateTimeFormatter.ofPattern("M/d/uu"),
            DateTimeFormatter.ofPattern("M/d/uuuu"),DateTimeFormatter.ofPattern("M/d/uu"),
            DateTimeFormatter.ofPattern("MMM d, uuuu",Locale.US),DateTimeFormatter.ofPattern("MMM d uuuu",Locale.US),
            DateTimeFormatter.ofPattern("MMMM d, uuuu",Locale.US),DateTimeFormatter.ofPattern("MMMM d uuuu",Locale.US),
            DateTimeFormatter.ofPattern("MMM d, uuuu",Locale.US),DateTimeFormatter.ofPattern("MMMM d, uuuu",Locale.US)))
            try { return LocalDate.parse(s,f); } catch(DateTimeParseException ignored) { }
        if(periodStart!=null && periodEnd!=null) {
            var md=Pattern.compile("^(\\d{1,2})/(\\d{1,2})$").matcher(s);
            var named=Pattern.compile("(?i)^([a-z]{3,9})\\s+(\\d{1,2})$").matcher(s);
            var dayFirst=Pattern.compile("(?i)^(\\d{1,2})\\s+([a-z]{3,9})$").matcher(s);
            if(md.matches()) try {
                var monthDay=java.time.MonthDay.of(Integer.parseInt(md.group(1)),Integer.parseInt(md.group(2)));
                LocalDate candidate=monthDay.atYear(periodStart.getYear());
                if(candidate.isBefore(periodStart) && periodEnd.getYear()>periodStart.getYear())
                    candidate=monthDay.atYear(periodEnd.getYear());
                if(!candidate.isBefore(periodStart) && !candidate.isAfter(periodEnd)) return candidate;
            } catch(DateTimeException ignored) { }
            if(named.matches()) try {
                int month=java.time.Month.from(DateTimeFormatter.ofPattern("MMM",Locale.US)
                    .parse(named.group(1).substring(0,3))).getValue();
                var monthDay=java.time.MonthDay.of(month,Integer.parseInt(named.group(2)));
                for(int year=periodStart.getYear();year<=periodEnd.getYear();year++) {
                    LocalDate candidate=monthDay.atYear(year);
                    if(!candidate.isBefore(periodStart) && !candidate.isAfter(periodEnd)) return candidate;
                }
            } catch(DateTimeException|NumberFormatException ignored) { }
            if(dayFirst.matches()) try {
                int month=java.time.Month.from(DateTimeFormatter.ofPattern("MMM",Locale.US)
                    .parse(dayFirst.group(2).substring(0,3))).getValue();
                var monthDay=java.time.MonthDay.of(month,Integer.parseInt(dayFirst.group(1)));
                for(int year=periodStart.getYear();year<=periodEnd.getYear();year++) {
                    LocalDate candidate=monthDay.atYear(year);
                    if(!candidate.isBefore(periodStart) && !candidate.isAfter(periodEnd)) return candidate;
                }
            } catch(DateTimeException|NumberFormatException ignored) { }
        }
        return null;
    }
    private static LocalDate[] statementPeriod(Source source) {
        var elements=source.elements();
        Pattern dateToken=Pattern.compile("(?i)(\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}/\\d{1,2}/\\d{2,4}|(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:tember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\\s+\\d{1,2}(?:,\\s*|\\s+)\\d{4})");
        var labeled=new ArrayList<String>();
        String all=elements.stream().filter(Objects::nonNull).map(Element::text).filter(Objects::nonNull)
            .filter(t->headerKey(t).matches(".*(statement period|statement dates|last statement|this statement|previous statement|current statement).*"))
            .reduce("",(a,b)->a+" "+b);
        var m=dateToken.matcher(all); while(m.find()) labeled.add(m.group());
        if(labeled.size()<2) {
            for(int i=0;i<elements.size();i++) {
                Element e=elements.get(i); if(e==null || e.text()==null) continue;
                String key=headerKey(e.text());
                if(!key.matches(".*(previous statement balance as of|last statement|current statement balance as of|this statement).*")) continue;
                var nearby=new StringBuilder(e.text());
                for(int j=i+1;j<Math.min(elements.size(),i+3);j++) if(elements.get(j)!=null) nearby.append(' ').append(elements.get(j).text());
                var dates=dateToken.matcher(nearby); while(dates.find()) labeled.add(dates.group());
            }
        }
        var parsed=new ArrayList<LocalDate>();
        for(String raw:labeled) { LocalDate date=parseExplicitDate(raw); if(date!=null && !parsed.contains(date)) parsed.add(date); }
        if(parsed.size()>=2) {
            parsed.sort(Comparator.naturalOrder());
            return new LocalDate[]{parsed.get(0),parsed.get(parsed.size()-1)};
        }
        // Existing field candidates are accepted only when unique and explicitly grounded.
        var starts=EvidenceSupport.recoverAll("startDate",source); var ends=EvidenceSupport.recoverAll("endDate",source);
        if(starts.size()==1 && ends.size()==1) try {
            return new LocalDate[]{LocalDate.parse(starts.get(0).value()),LocalDate.parse(ends.get(0).value())};
        } catch(DateTimeParseException ignored) { }
        return new LocalDate[]{null,null};
    }
    private static LocalDate parseExplicitDate(String raw) {
        String s=raw.trim().replaceAll("\\s+"," ").replaceAll(",\\s*",", ");
        for(DateTimeFormatter f:List.of(DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("M/d/uuuu"),DateTimeFormatter.ofPattern("M/d/uu"),
            DateTimeFormatter.ofPattern("MMM d, uuuu",Locale.US),DateTimeFormatter.ofPattern("MMM d uuuu",Locale.US),
            DateTimeFormatter.ofPattern("MMMM d, uuuu",Locale.US),DateTimeFormatter.ofPattern("MMMM d uuuu",Locale.US)))
            try { return LocalDate.parse(s,f); } catch(DateTimeParseException ignored) { }
        return null;
    }
    private static Field<BigDecimal> missingMoney() { return new Field<>(null,Status.MISSING,null,null,null,0); }
    private static <T> Field<T> field(T value,Status status,Element source,String association) {
        return new Field<>(value,status,value==null?null:Origin.EXPLICIT,
            source==null?null:new Evidence(source.id(),source.page(),source.text()),null,value==null?0:100,null);
    }
}
