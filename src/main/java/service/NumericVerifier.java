package service;

import java.io.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import static service.Domain.*;

/** Independent local corroboration of Docling monetary readings. */
final class NumericVerifier {
    @FunctionalInterface interface Check {
        OcrAssessment verify(String path,String raw,Object normalized,Element element);
    }
    private record Page(String text,String method,List<Element> elements) {
        Page(String text,String method) { this(text,method,List.of()); }
    }
    static Check unavailable() { return (p,r,n,e)->new OcrAssessment(r,n,"UNAVAILABLE",
        List.of("INDEPENDENT_OCR_UNAVAILABLE"),null,e.page(),e.id()); }
    static Check fromPages(Map<Integer,String> pages) {
        return (p,r,n,e)->compare(p,r,n,e,new Page(pages.get(e.page()),"LOCAL_IMAGE_OCR"));
    }
    static Check forPdf(byte[] bytes) { return forPdf(bytes,new PageOcr(bytes)); }
    static Check forPdf(byte[] bytes,PageOcr ocr) {
        Map<Integer,Page> cache=new HashMap<>();
        Map<Integer,Page> images=new HashMap<>();
        return (path,raw,normalized,e)-> {
            Page page=cache.computeIfAbsent(e.page(),number -> readPage(bytes,number,ocr));
            OcrAssessment check=compare(path,raw,normalized,e,page);
            // A text layer without a usable label can still be checked against the rendered page.
            if(!check.verification().equals("VERIFIED") && page.method().equals("PDF_TEXT_LAYER")) {
                Page image=images.computeIfAbsent(e.page(),number -> imagePage(ocr,number));
                if(image.text()!=null) {
                    OcrAssessment imageCheck=compare(path,raw,normalized,e,image);
                    // A disagreement with a labeled PDF text layer remains uncertain.
                    if(check.indicators().contains("OCR_NUMERIC_MISMATCH") && imageCheck.verification().equals("VERIFIED"))
                        return check;
                    return imageCheck;
                }
            }
            return check;
        };
    }
    private static Page imagePage(PageOcr ocr,int page) {
        var reading=ocr.page(page);
        return new Page(reading.outcome().equals("READ")?reading.text():null,"LOCAL_IMAGE_OCR",reading.elements());
    }
    private static Page readPage(byte[] bytes,int page,PageOcr ocr) {
        try(var doc=Loader.loadPDF(bytes)) {
            if(page<1 || page>doc.getNumberOfPages()) return new Page(null,"UNAVAILABLE");
            var stripper=new PDFTextStripper();
            stripper.setSortByPosition(true); stripper.setStartPage(page); stripper.setEndPage(page);
            String text=stripper.getText(doc);
            if(text!=null && !text.isBlank()) return new Page(text,"PDF_TEXT_LAYER");
        } catch(Exception e) { FailureLog.warn("PDF_TEXT_REFERENCE_FAILED",e); }
        return imagePage(ocr,page);
    }
    private static BigDecimal number(String s) {
        return new BigDecimal(s.replace("$","").replace(",","").trim());
    }
    private static String digits(String s) { return s.replaceAll("[^0-9]",""); }
    private static OcrAssessment compare(String path,String raw,Object normalized,Element e,Page page) {
        var flags=new ArrayList<String>();
        if(page.text()==null) flags.add("INDEPENDENT_OCR_UNAVAILABLE");
        List<String> readings=page.elements().isEmpty() ? EvidenceSupport.numericReadings(path,page.text())
            : EvidenceSupport.recoverAll(path,new Source(e.page(),page.elements())).stream()
                .map(Proposal::value).distinct().toList();
        if(page.text()!=null && readings.isEmpty()) flags.add("NO_LABELED_REFERENCE");
        Set<BigDecimal> values=new HashSet<>();
        for(String reading:readings) try { values.add(number(reading).stripTrailingZeros()); }
            catch(NumberFormatException ignored) { flags.add("INVALID_REFERENCE_NUMBER"); }
        if(values.size()>1) flags.add("CONFLICTING_REFERENCE_VALUES");
        String reference=readings.isEmpty() ? null : String.join(" | ",readings);
        if(values.size()==1 && flags.isEmpty()) {
            try {
                BigDecimal expected=values.iterator().next(), actual=number(raw);
                if(expected.compareTo(actual)==0)
                    return new OcrAssessment(raw,normalized,"VERIFIED",List.of(page.method()),reference,e.page(),e.id());
                flags.add("OCR_NUMERIC_MISMATCH");
                String a=digits(raw), b=digits(readings.get(0));
                if(a.length()>b.length()) flags.add("POSSIBLE_DIGIT_ADDITION");
                else if(a.length()<b.length()) flags.add("POSSIBLE_DIGIT_OMISSION");
                else if(!a.equals(b)) flags.add("POSSIBLE_DIGIT_SUBSTITUTION");
                else flags.add("POSSIBLE_DECIMAL_POINT_ERROR");
            } catch(NumberFormatException ex) { flags.add("INVALID_NUMBER"); }
        }
        if(values.size()>1) {
            try {
                BigDecimal actual=number(raw);
                if(values.stream().noneMatch(v->v.compareTo(actual)==0)) flags.add("OCR_NUMERIC_MISMATCH");
            } catch(NumberFormatException ignored) { flags.add("INVALID_NUMBER"); }
        }
        flags.add(page.method());
        return new OcrAssessment(raw,normalized,page.text()==null?"UNAVAILABLE":"UNCERTAIN",
            List.copyOf(flags),reference,e.page(),e.id());
    }
    private NumericVerifier() {}
}
