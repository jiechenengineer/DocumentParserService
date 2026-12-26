package service;

import org.springframework.stereotype.Component;
import java.util.*;
import java.util.function.Function;
import java.math.BigDecimal;
import java.time.LocalDate;
import static service.Domain.*;

/** Rejects unsupported model proposals and builds scalar fields backed by source evidence. */
@Component
class Grounding {
    record Candidate(String rawValue,Object normalizedValue,String sourceId,Integer page,String sourceText,
                     String labelSourceId,String labelSourceText,String association,String semanticResult,String rejectionReason,
                     OcrAssessment ocr) {}
    record Diagnostic(String field,List<Candidate> candidates,String status,Object mappedValue,String reason) {}
    /** Numeric/image corroborator used to identify OCR substitutions or conflicts. */
    private final NumericVerifier.Check numeric;
    /** Per-field decision detail retained for the diagnostic snapshot. */
    private final Map<String,Diagnostic> diagnostics=new LinkedHashMap<>();
    Grounding() { this(NumericVerifier.unavailable()); }
    Grounding(NumericVerifier.Check numeric) { this.numeric=numeric; }
    Grounding session(NumericVerifier.Check check) { return new Grounding(check); }
    Map<String,Diagnostic> diagnostics() { return Map.copyOf(diagnostics); }

    /** Validates proposals, discovers additional source candidates, and preserves unresolved ambiguity. */
    List<Proposal> complete(Type type,List<Proposal> proposals,Source source) {
        var result=new ArrayList<Proposal>(proposals==null ? List.of() : proposals);
        for(String path:DocumentClassifier.fields(type)) {
            var proposed=result.stream().filter(p -> p!=null && path.equals(p.path())).toList();
            // Inspect explicit alternatives when a proposal has support. Never replace an
            // entirely invalid model proposal with a recovered value.
            boolean supported=proposed.stream().anyMatch(p -> {
                var matches=source.elements().stream().filter(e -> e!=null && p.sourceId()!=null
                    && p.sourceId().equals(e.id())).toList();
                return matches.size()==1 && EvidenceSupport.supports(path,p.value(),matches.get(0),source);
            });
            boolean validReferences=proposed.stream().allMatch(p -> p.sourceId()!=null
                && source.elements().stream().filter(e->e!=null && p.sourceId().equals(e.id())).count()==1);
            if(proposed.isEmpty() || supported || validReferences)
                for(Proposal recovered:EvidenceSupport.recoverAll(path,source))
                    if(!(EvidenceSupport.MONEY.contains(path) && recovered.sourceId().startsWith("#/local_ocr/"))
                        && !result.contains(recovered)) result.add(recovered);
        }
        return result;
    }
    <T> Field<T> field(String path,List<Proposal> proposals,Source source,Function<String,T> parse) {
        var candidates=proposals.stream().filter(Objects::nonNull).filter(p -> path.equals(p.path())).toList();
        List<Candidate> details=new ArrayList<>();
        List<Integer> valid=new ArrayList<>();
        List<T> values=new ArrayList<>();
        List<Element> elements=new ArrayList<>();
        for(Proposal p:candidates) {
            var matches=source.elements().stream().filter(e -> e!=null && p.sourceId()!=null && p.sourceId().equals(e.id())).toList();
            Element e=matches.size()==1 ? matches.get(0) : null;
            var association=EvidenceSupport.associate(path,p.value(),e,source);
            String reason=e==null ? "INVALID_SOURCE_ID" : association.supported() ? null : association.reason();
            if(reason==null && EvidenceSupport.MONEY.contains(path) && e.id().startsWith("#/local_ocr/"))
                reason="LOCAL_OCR_NOT_INDEPENDENT";
            T value=null;
            try { if(p.value()!=null) value=parse.apply(p.value()); }
            catch(RuntimeException ex) {
                if(reason==null) { reason="NORMALIZATION_FAILED"; FailureLog.warn("FIELD_NORMALIZATION_FAILED field="+path,ex); }
            }
            OcrAssessment ocr=null;
            if(EvidenceSupport.MONEY.contains(path)) {
                if(reason==null) ocr=numeric.verify(path,p.value(),value,e);
                else ocr=new OcrAssessment(p.value(),value,"NOT_CHECKED",List.of("SEMANTIC_VALIDATION_FAILED"),
                    null,e==null?null:e.page(),p.sourceId());
            }
            String labelText=source.elements().stream().filter(x -> x!=null && association.labelSourceId()!=null
                && association.labelSourceId().equals(x.id())).map(Element::text).findFirst().orElse(null);
            details.add(new Candidate(p.value(),value,p.sourceId(),e==null?null:e.page(),e==null?null:e.text(),
                association.labelSourceId(),labelText,association.reason(),association.supported()?"SUPPORTED":"REJECTED",reason,ocr));
            if(reason==null) { valid.add(details.size()-1); values.add(value); elements.add(e); }
        }
        if(candidates.isEmpty()) return finish(path,details,new Field<>(null,Status.MISSING,null,null,null,0),"NO_CANDIDATE");
        if(valid.isEmpty()) return finish(path,details,new Field<>(null,Status.UNSUPPORTED,null,null,0.0,0),"NO_SUPPORTED_CANDIDATE");
        if(values.stream().map(v -> v instanceof String s ? s.toLowerCase(Locale.ROOT) : v).distinct().count()!=1)
            return finish(path,details,new Field<>(null,Status.UNSUPPORTED,null,null,0.0,0),"CONFLICTING_SUPPORTED_CANDIDATES");
        int selected=valid.stream().filter(i -> details.get(i).ocr()!=null
                && "VERIFIED".equals(details.get(i).ocr().verification()))
            .findFirst().orElse(valid.get(0));
        Candidate c=details.get(selected);
        int selectedValueIndex=valid.indexOf(selected);
        Element e=elements.get(selectedValueIndex);
        T value=values.get(selectedValueIndex);
        OcrAssessment ocr=c.ocr();
        if(ocr!=null && !ocr.verification().equals("VERIFIED")) {
            details.set(selected,new Candidate(c.rawValue(),value,c.sourceId(),c.page(),c.sourceText(),
                c.labelSourceId(),c.labelSourceText(),c.association(),c.semanticResult(),"OCR_UNCERTAIN",ocr));
            return finish(path,details,new Field<>(null,Status.UNREADABLE,null,
                new Evidence(e.id(),e.page(),e.text()),0.0,0,ocr),"OCR_UNCERTAIN");
        }
        return finish(path,details,new Field<>(value,Status.EXTRACTED,value instanceof String && value.equals(c.rawValue())?Origin.EXPLICIT:Origin.NORMALIZED,
            new Evidence(e.id(),e.page(),e.text()),null,100,ocr),null);
    }
    private <T> Field<T> finish(String path,List<Candidate> candidates,Field<T> field,String reason) {
        diagnostics.put(path,new Diagnostic(path,List.copyOf(candidates),field.status().name(),field.value(),reason));
        return field;
    }
    Field<String> string(String p,List<Proposal> a,Source s) {
        return field(p,a,s,v -> switch(p) {
            case "accountType","payFrequency" -> v.trim().toLowerCase(Locale.ROOT);
            case "currencyCode" -> v.trim().toUpperCase(Locale.ROOT);
            default -> v;
        });
    }
    Field<BigDecimal> money(String p,List<Proposal> a,Source s) {
        return field(p,a,s,v -> new BigDecimal(v.replace(",","").replace("$","").trim()));
    }
    Field<LocalDate> date(String p,List<Proposal> a,Source s) { return field(p,a,s,v -> {
        String text=v.trim();
        // A numeric date with two different components at or below 12 has
        // two valid interpretations. Do not silently choose a locale.
        var slash=java.util.regex.Pattern.compile("^(\\d{1,2})/(\\d{1,2})/(?:\\d{2}|\\d{4})$").matcher(text);
        if(slash.matches()) {
            int first=Integer.parseInt(slash.group(1)), second=Integer.parseInt(slash.group(2));
            if(first>=1 && first<=12 && second>=1 && second<=12 && first!=second) {
                String order=EvidenceSupport.dateOrder(p,text,s)
                    .orElseThrow(()->new IllegalArgumentException("Ambiguous numeric date order"));
                return LocalDate.parse(text,java.time.format.DateTimeFormatter.ofPattern(
                    order.equals("DMY")?"d/M/uuuu":"M/d/uuuu")
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT));
            }
        }
        for(var format:List.of(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE,
            new java.time.format.DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d-MMM-uuuu")
                .toFormatter(Locale.ENGLISH).withResolverStyle(java.time.format.ResolverStyle.STRICT),
            new java.time.format.DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d MMM uuuu")
                .toFormatter(Locale.ENGLISH).withResolverStyle(java.time.format.ResolverStyle.STRICT),
            java.time.format.DateTimeFormatter.ofPattern("M/d/uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT),
            java.time.format.DateTimeFormatter.ofPattern("M/d/uu").withResolverStyle(java.time.format.ResolverStyle.STRICT),
            java.time.format.DateTimeFormatter.ofPattern("MMMM d, uuuu",Locale.US).withResolverStyle(java.time.format.ResolverStyle.STRICT),
            java.time.format.DateTimeFormatter.ofPattern("MMM d, uuuu",Locale.US).withResolverStyle(java.time.format.ResolverStyle.STRICT))) {
            try { return LocalDate.parse(text,format); }
            catch(java.time.format.DateTimeParseException ignored) { }
        }
        // Day-first slash dates are unambiguous only when the first part exceeds 12.
        if(text.matches("(?:1[3-9]|2[0-9]|3[01])/\\d{1,2}/\\d{4}"))
            return LocalDate.parse(text,java.time.format.DateTimeFormatter.ofPattern("d/M/uuuu")
                .withResolverStyle(java.time.format.ResolverStyle.STRICT));
        return LocalDate.parse(text);
    }); }
}
