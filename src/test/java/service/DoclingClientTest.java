package service;

import java.net.SocketTimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.mock.web.MockMultipartFile;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class DoclingClientTest {
    private final RestClient.Builder builder=RestClient.builder().baseUrl("http://docling");
    private final MockRestServiceServer server=MockRestServiceServer.bindTo(builder).build();
    private final DoclingClient client=new DoclingClient(builder.build());
    private final MockMultipartFile file=new MockMultipartFile("file","a.pdf","application/pdf",new byte[]{1});

    @Test void convertsTextAndTableCells() {
        server.expect(requestTo("http://docling/v1/convert/file")).andExpect(method(HttpMethod.POST))
            .andRespond(withSuccess("""
                {"status":"success","document":{"json_content":{
                  "pages":{"1":{}},"texts":[{"self_ref":"#/texts/0","text":"Bank","prov":[{"page_no":1}]}],
                  "tables":[{"self_ref":"#/tables/0","prov":[{"page_no":1}],
                    "data":{"table_cells":[{"text":"100.00"}]}}]}}}
                """,MediaType.APPLICATION_JSON));
        var s=client.convert(file);
        assertEquals(1,s.pages());
        assertEquals(2,s.elements().size());
        assertEquals("100.00",s.elements().get(1).text());
        server.verify();
    }
    @Test void acceptsJsonContentEncodedAsString() {
        server.expect(requestTo("http://docling/v1/convert/file")).andRespond(withSuccess("""
            {"status":"success","document":{"json_content":"{\\"pages\\":{\\"1\\":{}},\\"texts\\":[{\\"self_ref\\":\\"a\\",\\"text\\":\\"hello\\",\\"prov\\":[{\\"page_no\\":1}]}]}"}}
            """,MediaType.APPLICATION_JSON));
        assertEquals("hello",client.convert(file).elements().get(0).text());
        server.verify();
    }
    @Test void httpFailureRetainsStatusAndCause() {
        server.expect(requestTo("http://docling/v1/convert/file")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        var failure=assertThrows(ProcessingFailure.class,()->client.convert(file));
        assertEquals("DOCLING_HTTP_502",failure.code());
        assertNotNull(failure.getCause());
        server.verify();
    }
    @Test void transportFailureIsNotDocumentFailure() {
        server.expect(requestTo("http://docling/v1/convert/file"))
            .andRespond(withException(new SocketTimeoutException("timeout")));
        assertEquals("DOCLING_CONVERSION_FAILED",assertThrows(ProcessingFailure.class,()->client.convert(file)).code());
        server.verify();
    }
    @Test void unsuccessfulConversionAndEmptyElementsAreReported() {
        server.expect(requestTo("http://docling/v1/convert/file")).andRespond(withSuccess(
            "{\"status\":\"failure\"}",MediaType.APPLICATION_JSON));
        assertEquals("DOCLING_CONVERSION_UNAVAILABLE",assertThrows(ProcessingFailure.class,()->client.convert(file)).code());
        server.verify();
    }
    @Test void missingSourceElementsAreReported() {
        server.expect(requestTo("http://docling/v1/convert/file")).andRespond(withSuccess(
            "{\"status\":\"success\",\"document\":{\"json_content\":{\"texts\":[]}}}",MediaType.APPLICATION_JSON));
        assertTrue(client.convert(file).elements().isEmpty());
        server.verify();
    }
    @Test void invalidEncodedJsonIsReported() {
        server.expect(requestTo("http://docling/v1/convert/file")).andRespond(withSuccess(
            "{\"status\":\"success\",\"document\":{\"json_content\":\"not json\"}}",MediaType.APPLICATION_JSON));
        assertEquals("DOCLING_INVALID_RESPONSE",assertThrows(ProcessingFailure.class,()->client.convert(file)).code());
        server.verify();
    }
}
