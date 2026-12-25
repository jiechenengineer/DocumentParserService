package service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketTimeoutException;
import java.util.Map;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class ModelClientTest {
    private final ObjectMapper json=new ObjectMapper();
    private final RestClient.Builder builder=RestClient.builder().baseUrl("http://ollama");
    private final MockRestServiceServer server=MockRestServiceServer.bindTo(builder).build();
    private final ModelClient client=new ModelClient(TestData.settings(100,2,2),json,builder.build());

    @Test void parsesOllamaChatContent() throws Exception {
        String content=json.writeValueAsString(Map.of("documentType","BANK_STATEMENT",
            "proposals",List.of(Map.of("path","beginningBalance","value","100.00","sourceId","a"))));
        String body=json.writeValueAsString(Map.of("message",Map.of("content",content),"done_reason","stop"));
        server.expect(requestTo("http://ollama/api/chat"))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("\"stream\":false")))
            .andRespond(withSuccess(body,MediaType.APPLICATION_JSON));
        var reply=client.extract(TestData.source(),null);
        assertEquals("BANK_STATEMENT",reply.documentType());
        assertEquals("a",reply.proposals().get(0).sourceId());
        server.verify();
    }
    @Test void httpErrorPreservesStatus() {
        server.expect(requestTo("http://ollama/api/chat")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertEquals("OLLAMA_HTTP_404",assertThrows(ProcessingFailure.class,()->client.extract(TestData.source(),null)).code());
        server.verify();
    }
    @Test void timeoutIsDistinguishedFromConnectionFailure() {
        server.expect(requestTo("http://ollama/api/chat"))
            .andRespond(withException(new SocketTimeoutException("timeout")));
        assertEquals("OLLAMA_TIMEOUT",assertThrows(ProcessingFailure.class,()->client.extract(TestData.source(),null)).code());
        server.verify();
    }
    @Test void invalidOrTruncatedResponseFails() {
        server.expect(requestTo("http://ollama/api/chat")).andRespond(withSuccess(
            "{\"message\":{\"content\":\"{}\"},\"done_reason\":\"length\"}",MediaType.APPLICATION_JSON));
        assertEquals("OLLAMA_EXTRACTION_FAILED",assertThrows(ProcessingFailure.class,()->client.extract(TestData.source(),null)).code());
        server.verify();
    }
    @Test void missingMessageFails() {
        server.expect(requestTo("http://ollama/api/chat")).andRespond(withSuccess("{}",MediaType.APPLICATION_JSON));
        assertEquals("OLLAMA_EXTRACTION_FAILED",assertThrows(ProcessingFailure.class,()->client.extract(TestData.source(),null)).code());
        server.verify();
    }
}
