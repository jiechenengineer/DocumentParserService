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

/** Compares proposed numeric text with PDF text and page-image OCR without silently repairing it. */
final class NumericVerifier {
    @FunctionalInterface interface Check {
        OcrAssessment verify(String path,String raw,Object normalized,Element element);
    }
    private record Page(String text,String method,List<Element> elements,List<PageOcr.Word> words,int rotation) {
        Page(String text,String method) { this(text,method,List.of(),List.of(),0); }
    }
    static Check unavailable() { return (p,r,n,e)->new OcrAssessment(r,n,"UNAVAILABLE",
        List.of("INDEPENDENT_OCR_UNAVAILABLE"),null,e.page(),e.id()); }
    static Check fromPages(Map<Integer,String> pages) {
        return (p,r,n,e)->compare(p,r,n,e,new Page(pages.get(e.page()),"LOCAL_IMAGE_OCR"));
    }
    static Check forPdf(byte[] bytes) { return forPdf(bytes,new PageOcr(bytes)); }
    /** Builds a numeric verifier backed by PDF text and cached local OCR for the supplied PDF. */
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
        return new Page(reading.outcome().equals("READ")?reading.text():null,"LOCAL_IMAGE_OCR",
            reading.elements(),reading.words(),reading.clockwiseRotation());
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
        List<PageOcr.Word> cellWords=List.of();
        if(page.method().equals("LOCAL_IMAGE_OCR") && e.box()!=null && e.row()!=null && e.column()!=null) {
            // A table cell is more specific than a distant row label in a
            // multi-column page. Vision sometimes merges a numeric cell and
            // the following column's label into one observation.
            cellWords=spatialCellWords(page.words(),e.box());
            if(!cellWords.isEmpty()) readings=cellWords.stream().map(PageOcr.Word::text).distinct().toList();
        }
        if(readings.isEmpty() && page.method().equals("LOCAL_IMAGE_OCR") && e.box()!=null) {
            cellWords=spatialNumericWords(page.words(),e.box());
            if(!cellWords.isEmpty()) readings=cellWords.stream().map(PageOcr.Word::text).distinct().toList();
        }
        if(page.text()!=null && readings.isEmpty()) flags.add("NO_LABELED_REFERENCE");
        if(!cellWords.isEmpty() && cellWords.stream().anyMatch(w -> w.confidence()<85)) flags.add("LOW_SPATIAL_OCR_CONFIDENCE");
        if(!cellWords.isEmpty()) flags.add("SPATIAL_CELL_CORROBORATION");
        Set<BigDecimal> values=new HashSet<>();
        for(String reading:readings) try { values.add(number(reading).stripTrailingZeros()); }
            catch(NumberFormatException ignored) { flags.add("INVALID_REFERENCE_NUMBER"); }
        if(values.size()>1) flags.add("CONFLICTING_REFERENCE_VALUES");
        String reference=readings.isEmpty() ? null : String.join(" | ",readings);
        if(values.size()==1 && flags.stream().noneMatch(f -> f.equals("LOW_SPATIAL_OCR_CONFIDENCE"))) {
            try {
                BigDecimal expected=values.iterator().next(), actual=number(raw);
                if(expected.compareTo(actual)==0) {
                    var verified=new ArrayList<String>(); verified.add(page.method());
                    if(!cellWords.isEmpty()) {
                        verified.add("SPATIAL_CELL_CORROBORATION");
                        verified.add("OCR_CONFIDENCE_"+(int)Math.round(cellWords.stream().mapToDouble(PageOcr.Word::confidence).min().orElse(0)));
                        if(page.rotation()!=0) verified.add("PAGE_ROTATION_"+page.rotation());
                    }
                    return new OcrAssessment(raw,normalized,"VERIFIED",List.copyOf(verified),reference,e.page(),e.id());
                }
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
    private static boolean overlaps(Box a,Box b) {
        double w=Math.max(0,Math.min(a.right(),b.right())-Math.max(a.left(),b.left()));
        double h=Math.max(0,Math.min(a.bottom(),b.bottom())-Math.max(a.top(),b.top()));
        double area=Math.max(0,b.right()-b.left())*Math.max(0,b.bottom()-b.top());
        return area>0 && w*h/area>=0.5;
    }
    static List<PageOcr.Word> spatialNumericWords(List<PageOcr.Word> words,Box cell) {
        if(cell==null) return List.of();
        return words.stream().filter(w -> overlaps(cell,w.box())).filter(w -> numberToken(w.text())).toList();
    }
    private static final java.util.regex.Pattern LEADING_CELL_NUMBER=java.util.regex.Pattern.compile(
        "^\\s*(\\$?\\s*-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}-?)(?=\\s+[\\p{L}])");
    static List<PageOcr.Word> spatialCellWords(List<PageOcr.Word> words,Box cell) {
        if(cell==null) return List.of();
        List<PageOcr.Word> out=new ArrayList<>();
        for(var w:words) {
            Box b=w.box();
            if(b==null || Math.abs(b.left()-cell.left())>3
                || Math.abs((b.top()+b.bottom()-cell.top()-cell.bottom())/2)>3) continue;
            if(numberToken(w.text()) && overlaps(cell,b)) { out.add(w); continue; }
            var m=LEADING_CELL_NUMBER.matcher(w.text());
            if(!m.find()) continue;
            String prefix=m.group(1).trim();
            double estimatedWidth=(b.right()-b.left())*m.end(1)/Math.max(1,w.text().length());
            double cellWidth=cell.right()-cell.left();
            if(cellWidth<=0 || estimatedWidth<cellWidth*0.55 || estimatedWidth>cellWidth*1.4) continue;
            out.add(new PageOcr.Word(prefix,w.confidence(),
                new Box(b.left(),b.top(),b.left()+estimatedWidth,b.bottom())));
        }
        return List.copyOf(out);
    }
    private static boolean numberToken(String text) {
        if(text==null) return false;
        try { number(text); return true; } catch(NumberFormatException e) { return false; }
    }
    private NumericVerifier() {}
}
