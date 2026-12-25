package service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in tests against a running local API, Docling and Ollama. */
class LocalStackIT {
    private final String base=System.getenv().getOrDefault("PARSER_BASE_URL","http://127.0.0.1:8080");
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json=new ObjectMapper();

    private byte[] pdf(List<String> lines) throws Exception {
        try (var doc=new PDDocument(); var out=new ByteArrayOutputStream()) {
            var page=new PDPage();
            doc.addPage(page);
            try (var content=new PDPageContentStream(doc,page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),12);
                content.newLineAtOffset(50,740);
                for (String line:lines) {
                    content.showText(line);
                    content.newLineAtOffset(0,-18);
                }
                content.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
    private void parse(String type,List<String> lines) throws Exception {
        String boundary="test-document-boundary";
        var body=new ByteArrayOutputStream();
        body.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fictional.pdf\"\r\nContent-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(pdf(lines));
        body.write(("\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"documentType\"\r\n\r\n"+type+"\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        var request=HttpRequest.newBuilder(URI.create(base+"/api/v1/documents/parse"))
            .timeout(Duration.ofMinutes(12)).header("Content-Type","multipart/form-data; boundary="+boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
        var response=http.send(request,HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode(),response.body());
        var result=json.readTree(response.body());
        assertEquals("COMPLETED",result.path("processingStatus").asText());
        assertEquals(type,result.path("documentType").asText());
        assertEquals("HUMAN_REVIEW",result.path("decision").path("action").asText());
        assertEquals("Ollama",result.path("processingMetadata").path("provider").asText());
        assertFalse(result.path("trustAssessment").path("acceptanceEligible").asBoolean(true));
    }
    @Test void bankStatement() throws Exception {
        parse("BANK_STATEMENT",List.of("Bank Statement","Institution: Example Bank",
            "Account Holder: Sample Person","Currency: USD","Start Date: 2026-01-01",
            "End Date: 2026-01-31","Beginning Balance: 100.00","Total Credits: 50.00",
            "Total Debits: 10.00","Ending Balance: 140.00"));
    }
    @Test void paystub() throws Exception {
        parse("PAYSTUB",List.of("Pay Stub","Employer: Example Company","Employee: Sample Person",
            "Currency: USD","Period Start: 2026-01-01","Period End: 2026-01-15",
            "Pay Date: 2026-01-20","Gross Earnings: 2000.00","Net Pay: 1600.00"));
    }
    @Test void health() throws Exception {
        var response=http.send(HttpRequest.newBuilder(URI.create(base+"/actuator/health"))
            .timeout(Duration.ofSeconds(20)).GET().build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode());
        assertEquals("UP",json.readTree(response.body()).path("status").asText());
    }
}
