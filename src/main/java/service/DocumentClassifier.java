package service;

import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import static service.Domain.*;

/** Classifies source text and OCR evidence without allowing a caller hint to override contradictions. */
@Component
class DocumentClassifier {
    enum Outcome { SUPPORTED, AMBIGUOUS, OTHER }
    record Classification(Outcome outcome, Type type, List<String> indicators) {}

    private static boolean matches(String text, String regex) {
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(text).find();
    }

    /** Classifies Docling text using explicit statement and payroll indicators. */
    Classification classify(Source source) {
        String text=source.elements().stream().map(Element::text)
            .filter(Objects::nonNull).reduce("",(a,b)->a+"\n"+b);
        boolean bankTitle=matches(text,"\\b(?:bank|account|checking|savings) +statement\\b");
        boolean payTitle=matches(text,"\\b(?:pay\\s*stub|pay\\s*slip|paycheck|earnings statement|payroll statement|statement of earnings|statement of compensation|statement earnings)\\b");
        boolean bankDetail=matches(text,"\\b(?:beginning|opening|previous|ending|closing|current)\\s+(?:statement\\s+)?balance\\b")
            && matches(text,"\\b(?:deposits|withdrawals|credits|debits|account number|transactions)\\b");
        boolean payDetail=matches(text,"\\b(?:gross (?:pay|earnings)|net pay|pay period|pay frequency|pay date)\\b")
            && matches(text,"\\b(?:employee|employer|earnings|deductions|taxes withheld|pay period)\\b");
        List<String> evidence=new ArrayList<>();
        if(bankTitle) evidence.add("BANK_TITLE");
        if(bankDetail) evidence.add("BANK_DETAILS");
        if(payTitle) evidence.add("PAY_TITLE");
        if(payDetail) evidence.add("PAY_DETAILS");
        boolean bank=bankTitle || bankDetail, pay=payTitle || payDetail;
        if(bank && pay) return new Classification(Outcome.AMBIGUOUS,null,List.copyOf(evidence));
        if(bank || pay) return new Classification(Outcome.SUPPORTED,
            bank ? Type.BANK_STATEMENT : Type.PAYSTUB,List.copyOf(evidence));
        boolean other=matches(text,"\\b(?:invoice|insurance policy|medical bill|cover letter)\\b");
        return new Classification(other?Outcome.OTHER:Outcome.AMBIGUOUS,null,List.copyOf(evidence));
    }

    /** Image fallback requires a header title and independent structural indicators on that page. */
    /** Classifies a page-level OCR reading and preserves ambiguous/other outcomes. */
    Classification classifyImage(PageOcr.Page page) {
        if(!page.outcome().equals("READ") || page.height()<=0)
            return new Classification(Outcome.AMBIGUOUS,null,List.of("IMAGE_OCR_UNAVAILABLE"));
        boolean bankTitle=false, payTitle=false;
        for(Element e:page.elements()) {
            if(e.box()==null || e.box().top()>page.height()*0.40) continue;
            bankTitle |= matches(e.text(),"\\b(?:bank|checking account|savings account|account) statement\\b");
            payTitle |= matches(e.text(),"\\b(?:earnings statement|payroll statement|pay ?stub|pay ?slip|paycheck)\\b");
        }
        String text=page.text();
        boolean bankAccount=matches(text,"\\baccount (?:number|activity|type)\\b");
        boolean bankActivity=matches(text,"\\b(?:opening balance|closing balance|withdrawals|deposits|statement balance)\\b");
        boolean payPeriod=matches(text,"\\b(?:pay date|pay period|period beginning|period ending|pay frequency)\\b");
        boolean payAmounts=matches(text,"\\b(?:gross pay|gross earnings|net pay|taxes withheld|deductions)\\b");
        boolean bank=bankTitle && bankAccount && bankActivity;
        boolean pay=payTitle && payPeriod && payAmounts;
        List<String> indicators=new ArrayList<>();
        if(bankTitle) indicators.add("IMAGE_BANK_TITLE");
        if(bankAccount) indicators.add("IMAGE_ACCOUNT_STRUCTURE");
        if(bankActivity) indicators.add("IMAGE_BALANCE_STRUCTURE");
        if(payTitle) indicators.add("IMAGE_PAY_TITLE");
        if(payPeriod) indicators.add("IMAGE_PAY_PERIOD_STRUCTURE");
        if(payAmounts) indicators.add("IMAGE_EARNINGS_STRUCTURE");
        if(bank==pay) return new Classification(Outcome.AMBIGUOUS,null,List.copyOf(indicators));
        return new Classification(Outcome.SUPPORTED,bank?Type.BANK_STATEMENT:Type.PAYSTUB,List.copyOf(indicators));
    }

    static final Set<String> BANK=Set.of("accountHolderName","institutionName","accountType","currencyCode",
        "startDate","endDate","beginningBalance","endingBalance","totalCredits","totalDebits");
    static final Set<String> PAY=Set.of("employerName","employerAddress","employeeName","currencyCode",
        "startDate","endDate","payDate","payFrequency","grossEarnings","grossEarningsYtd","netPay","netPayYtd");
    static Set<String> fields(Type type) { return type==Type.BANK_STATEMENT ? BANK : PAY; }

    boolean compatible(Type type, ModelClient.Reply reply) {
        if(reply==null || !type.name().equals(reply.documentType()) || reply.proposals()==null) return false;
        return reply.proposals().stream().allMatch(p -> p!=null && p.path()!=null && fields(type).contains(p.path()));
    }
}
