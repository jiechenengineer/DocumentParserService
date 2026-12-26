package service;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import static service.Domain.*;

/** Lazy local OCR, retaining the original TSV and page-space coordinates. */
final class PageOcr {
    /** OCR token text, confidence, and original page-space geometry. */
    record Word(String text,double confidence,Box box) {}
    /** One cached page OCR result, retaining raw TSV and coordinate transformation details. */
    record Page(int page,double width,double height,String rawTsv,List<Element> elements,String outcome,
                int clockwiseRotation,Map<String,Box> originalPageBoxes,List<Word> words) {
        Page(int page,double width,double height,String rawTsv,List<Element> elements,String outcome) {
            this(page,width,height,rawTsv,elements,outcome,0,Map.of(),List.of());
        }
        String text() { return String.join("\n",elements.stream().map(Element::text).toList()); }
    }
    private final byte[] pdf;
    private final Map<Integer,Page> cache=new TreeMap<>();
    PageOcr(byte[] pdf) { this.pdf=pdf; }
    boolean hasPage(int number) { return cache.containsKey(number); }
    /** Returns a cached OCR result or performs OCR once for the one-based page number. */
    Page page(int number) { return cache.computeIfAbsent(number,this::read); }
    /** Retries a previously unavailable page; successful and definitive results remain cached. */
    Page retryPage(int number) {
        Page previous=cache.get(number);
        if(previous!=null && previous.outcome().equals("UNAVAILABLE")) cache.remove(number);
        return page(number);
    }
    List<Page> snapshots() { return List.copyOf(cache.values()); }
    private Page read(int number) {
        Path dir=null;
        try(var doc=Loader.loadPDF(pdf)) {
            if(number<1 || number>doc.getNumberOfPages()) return new Page(number,0,0,"",List.of(),"INVALID_PAGE");
            var page=doc.getPage(number-1);
            double width=page.getCropBox().getWidth(), height=page.getCropBox().getHeight();
            dir=Files.createTempDirectory("parser-page-ocr-");
            Path image=dir.resolve("page.png"), output=dir.resolve("output.tsv");
            var bitmap=new PDFRenderer(doc).renderImageWithDPI(number-1,200);
            String tsv=runOcr(bitmap,image,output);
            if(tsv==null) return new Page(number,width,height,"",List.of(),"OCR_FAILED");
            List<Element> elements=parse(number,width,height,bitmap.getWidth(),bitmap.getHeight(),tsv);
            long vertical=elements.stream().filter(e->e.text().length()>=3 && e.box()!=null
                && e.box().bottom()-e.box().top()>1.5*(e.box().right()-e.box().left())).count();
            long horizontal=elements.stream().filter(e->e.text().length()>=3 && e.box()!=null
                && e.box().right()-e.box().left()>1.5*(e.box().bottom()-e.box().top())).count();
            int rotation=0;
            if(vertical>=3 && vertical>horizontal) {
                // Some PDFs embed sideways scans even with a zero page rotation.
                var rotated=rotate(bitmap);
                String alternate=runOcr(rotated,image,output);
                if(alternate!=null) {
                    rotation=90; tsv=alternate;
                    elements=parse(number,height,width,rotated.getWidth(),rotated.getHeight(),tsv);
                }
            }
            Map<String,Box> original=new LinkedHashMap<>();
            List<Word> words=parseWords(rotation==90?height:width,rotation==90?width:height,
                bitmap.getWidth(),bitmap.getHeight(),tsv);
            if(rotation==90) for(Element e:elements) {
                Box b=e.box();
                original.put(e.id(),rotatedBoxToOriginal(b,height));
            }
            return new Page(number,rotation==90?height:width,rotation==90?width:height,tsv,elements,
                elements.isEmpty()?"NO_TEXT":"READ",rotation,Map.copyOf(original),
                rotation==90?words.stream().map(w -> new Word(w.text(),w.confidence(),
                    rotatedBoxToOriginal(w.box(),height))).toList():words);
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt(); return new Page(number,0,0,"",List.of(),"INTERRUPTED");
        } catch(Exception e) {
            FailureLog.warn("LOCAL_PAGE_OCR_UNAVAILABLE",e);
            return new Page(number,0,0,"",List.of(),"UNAVAILABLE");
        } finally {
            if(dir!=null) try(var files=Files.list(dir)) {
                for(Path p:files.toList()) Files.deleteIfExists(p);
                Files.deleteIfExists(dir);
            } catch(IOException e) { FailureLog.warn("OCR_TEMP_CLEANUP_FAILED",e); }
        }
    }
    private static java.awt.image.BufferedImage rotate(java.awt.image.BufferedImage image) {
        var rotated=new java.awt.image.BufferedImage(image.getHeight(),image.getWidth(),java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g=rotated.createGraphics();
        try {
            g.translate(image.getHeight(),0);
            g.rotate(Math.PI/2);
            g.drawImage(image,0,0,null);
        } finally { g.dispose(); }
        return rotated;
    }
    private static String runOcr(java.awt.image.BufferedImage bitmap,Path image,Path output) throws IOException,InterruptedException {
        javax.imageio.ImageIO.write(bitmap,"png",image.toFile());
        String executable=System.getenv().getOrDefault("PARSER_OCR_EXECUTABLE","tesseract");
        Process process=new ProcessBuilder(executable,image.toString(),"stdout","--psm","3","tsv")
            .redirectOutput(output.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        if(!process.waitFor(45,TimeUnit.SECONDS)) { process.destroyForcibly(); return null; }
        return process.exitValue()==0 ? Files.readString(output) : null;
    }
    static List<Element> parse(int page,double width,double height,int pixelWidth,int pixelHeight,String tsv) {
        record Word(String text,double left,double top,double right,double bottom,double confidence) {}
        Map<String,List<Word>> lines=new LinkedHashMap<>();
        for(String line:tsv.split("\\R")) {
            String[] c=line.split("\t",12);
            if(c.length<12 || !c[0].equals("5") || c[11].isBlank()) continue;
            try {
                double x=Double.parseDouble(c[6]), y=Double.parseDouble(c[7]);
                double w=Double.parseDouble(c[8]), h=Double.parseDouble(c[9]);
                double confidence=Double.parseDouble(c[10]);
                String key=c[1]+"/"+c[2]+"/"+c[3]+"/"+c[4];
                lines.computeIfAbsent(key,k->new ArrayList<>()).add(new Word(c[11].trim(),
                    x*width/pixelWidth,y*height/pixelHeight,(x+w)*width/pixelWidth,(y+h)*height/pixelHeight,confidence));
            } catch(NumberFormatException ignored) { }
        }
        List<Element> result=new ArrayList<>();
        for(var words:lines.values()) {
            words.sort(Comparator.comparingDouble(Word::left));
            String text=String.join(" ",words.stream().map(Word::text).toList());
            double l=words.stream().mapToDouble(Word::left).min().orElse(0);
            double t=words.stream().mapToDouble(Word::top).min().orElse(0);
            double r=words.stream().mapToDouble(Word::right).max().orElse(0);
            double b=words.stream().mapToDouble(Word::bottom).max().orElse(0);
            List<Word> numericWords=words.stream().filter(w -> w.text().matches(".*\\d+\\.\\d{2}-?.*")).toList();
            double confidence=(numericWords.isEmpty()?words:numericWords).stream()
                .mapToDouble(Word::confidence).min().orElse(-1);
            result.add(new Element("#/local_ocr/"+page+"/"+result.size(),page,text,null,null,new Box(l,t,r,b),confidence));
        }
        return List.copyOf(result);
    }
    static List<Word> parseWords(double width,double height,int pixelWidth,int pixelHeight,String tsv) {
        List<Word> result=new ArrayList<>();
        for(String line:tsv.split("\\R")) {
            String[] c=line.split("\\t",12);
            if(c.length<12 || !c[0].equals("5") || c[11].isBlank()) continue;
            try {
                double x=Double.parseDouble(c[6]), y=Double.parseDouble(c[7]);
                double w=Double.parseDouble(c[8]), h=Double.parseDouble(c[9]);
                double confidence=Double.parseDouble(c[10]);
                result.add(new Word(c[11].trim(),confidence,new Box(x*width/pixelWidth,y*height/pixelHeight,
                    (x+w)*width/pixelWidth,(y+h)*height/pixelHeight)));
            } catch(NumberFormatException ignored) { }
        }
        return List.copyOf(result);
    }
    static Box rotatedBoxToOriginal(Box rotated,double originalHeight) {
        return new Box(rotated.top(),originalHeight-rotated.right(),rotated.bottom(),originalHeight-rotated.left());
    }
    /** Indicates a page whose Docling text is too sparse for reliable field discovery. */
    static boolean degraded(List<Element> elements,int page) {
        String text=String.join(" ",elements.stream().filter(e->e.page()==page).map(Element::text).toList());
        long letters=text.chars().filter(Character::isLetter).count();
        long alnum=text.chars().filter(Character::isLetterOrDigit).count();
        return letters<40 || (alnum>0 && (double)letters/alnum<0.30);
    }
}
