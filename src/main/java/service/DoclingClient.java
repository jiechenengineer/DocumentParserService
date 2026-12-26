package service;

import com.fasterxml.jackson.databind.*;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;
import org.springframework.util.*;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import java.util.*;
import static service.Domain.*;

/** Calls Docling and maps its JSON text/table elements into the canonical source model. */
@Component
class DoclingClient {
    /** Structured logger for dependency response details and conversion failures. */
    private static final Logger LOG = LogManager.getLogger(DoclingClient.class);
    /** HTTP client configured with the Docling base URL and timeout. */
    private final RestClient client;
    @Autowired
    DoclingClient(Settings s) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(s.doclingTimeout()*1000);
        factory.setReadTimeout(s.doclingTimeout()*1000);
        client = RestClient.builder().baseUrl(s.doclingUrl()).requestFactory(factory).build();
    }
    DoclingClient(RestClient client) { this.client = client; }
    /** Converts an uploaded PDF; dependency and response failures become coded processing failures. */
    Source convert(MultipartFile file) {
        long started = System.nanoTime();
        LOG.info("Docling conversion started sizeBytes={}", file.getSize());
        try {
            Source source = convertDocument(file);
            LOG.info("Docling conversion completed pages={} elements={} elapsedMs={}",
                source.pages(), source.elements().size(), (System.nanoTime()-started)/1_000_000);
            return source;
        }
        catch (org.springframework.web.client.RestClientResponseException e) {
            LOG.error("Docling API request failed. status={}, responseBody={}",
                e.getStatusCode().value(), e.getResponseBodyAsString(), e);
            throw new ProcessingFailure("DOCLING_HTTP_" + e.getStatusCode().value(), e);
        } catch (ProcessingFailure e) {
            LOG.error("Docling conversion failed. code={}", e.code(), e);
            throw e;
        } catch (Exception e) {
            LOG.error("Docling conversion failed unexpectedly", e);
            throw new ProcessingFailure("DOCLING_CONVERSION_FAILED", e);
        }
    }
    private static Box box(JsonNode n) {
        if(!n.isObject() || !n.has("l") || !n.has("t") || !n.has("r") || !n.has("b")) return null;
        return new Box(n.path("l").asDouble(),n.path("t").asDouble(),
            n.path("r").asDouble(),n.path("b").asDouble());
    }
    private static Integer integer(JsonNode n,String key) {
        return n.path(key).canConvertToInt() ? n.path(key).intValue() : null;
    }
    private Source convertDocument(MultipartFile file) {
        var parts = new LinkedMultiValueMap<String,Object>();
        parts.add("files", file.getResource());
        parts.add("to_formats", "json");
        JsonNode response = client.post().uri("/v1/convert/file")
            .contentType(MediaType.MULTIPART_FORM_DATA).body(parts).retrieve().body(JsonNode.class);
        if (response == null || !response.path("status").asText().equals("success"))
            throw new ProcessingFailure("DOCLING_CONVERSION_UNAVAILABLE");
        JsonNode doc = response.path("document").path("json_content");
        if (doc.isTextual()) {
            try { doc = new com.fasterxml.jackson.databind.ObjectMapper().readTree(doc.asText()); }
            catch (Exception e) {
                LOG.error("Could not parse Docling JSON response", e);
                throw new ProcessingFailure("DOCLING_INVALID_RESPONSE", e);
            }
        }
        List<Element> elements = new ArrayList<>();
        for (JsonNode t : doc.path("texts")) {
            String text = t.path("text").asText("");
            JsonNode prov = t.path("prov").path(0);
            int page = prov.path("page_no").asInt(0);
            if (!text.isBlank() && page > 0) elements.add(new Element(t.path("self_ref").asText(),page,text,null,null,box(prov.path("bbox"))));
        }
        for (JsonNode table : doc.path("tables")) {
            int cellIndex=0;
            for (JsonNode cell : table.path("data").path("table_cells")) {
                String text = cell.path("text").asText("");
                int page = cell.path("prov").path(0).path("page_no").asInt(
                    table.path("prov").path(0).path("page_no").asInt(0));
                if (!text.isBlank() && page > 0) {
                    String ref=table.path("self_ref").asText("");
                    String id = ref.isBlank() ? "" : ref + "/data/table_cells/" + cellIndex;
                    if(!id.isBlank()) elements.add(new Element(id,page,text,
                        integer(cell,"start_row_offset_idx"),integer(cell,"start_col_offset_idx"),box(cell.path("bbox"))));
                }
                cellIndex++;
            }
        }
        return new Source(doc.path("pages").size(),List.copyOf(elements));
    }
}
