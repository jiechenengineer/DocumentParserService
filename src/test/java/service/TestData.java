package service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.springframework.mock.web.MockMultipartFile;
import static service.Domain.*;

final class TestData {
    static Settings settings(int pages, int concurrency, int waiting) {
        return new Settings("http://docling","http://ollama","qwen2.5:1.5b",
            pages,concurrency,waiting,5,5,1,90,70,90,80,new BigDecimal("0.01"),
            List.of(10,25,10,10,15,30));
    }
    static MockMultipartFile pdf(int pages) throws Exception {
        try (var doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
            for (int i=0;i<pages;i++) doc.addPage(new PDPage());
            doc.save(out);
            return new MockMultipartFile("file","sample.pdf","application/pdf",out.toByteArray());
        }
    }
    static Grounding grounding() {
        return new Grounding((path,raw,value,e)->new OcrAssessment(raw,value,"VERIFIED",
            List.of("TEST_REFERENCE"),raw,e.page(),e.id()));
    }
    static Source source() {
        return new Source(1,List.of(new Element("a",1,"Beginning balance 100.00"),
            new Element("b",1,"Ending balance 140.00"),new Element("c",1,"Total credits 50.00"),
            new Element("d",1,"Total debits 10.00"),new Element("title",1,"Bank statement")));
    }
    private TestData() {}
}
