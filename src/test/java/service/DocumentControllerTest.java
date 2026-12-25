package service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static service.Domain.*;

class DocumentControllerTest {
    private DoclingClient docling;
    private ModelClient model;
    private DocumentController controller;
    private MockMvc mvc;

    @BeforeEach void setup() {
        docling=mock(DoclingClient.class);
        model=mock(ModelClient.class);
        when(model.configured()).thenReturn(true);
        var settings=TestData.settings(2,1,0);
        controller=new DocumentController(docling,model,new Assessment(settings,TestData.grounding()),settings,
            new DiagnosticStore(new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules(),
                java.nio.file.Path.of(System.getProperty("java.io.tmpdir"),"parser-test-diagnostics")));
        mvc=MockMvcBuilders.standaloneSetup(controller).build();
    }
    @Test void rejectsNonPdfAndDoesNotCallDependencies() throws Exception {
        var file=new MockMultipartFile("file","a.txt","text/plain","hello".getBytes());
        mvc.perform(multipart("/api/v1/documents/parse").file(file))
            .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.error").value("PDF_REQUIRED"));
        verifyNoInteractions(docling,model);
    }
    @Test void rejectsMalformedPdf() throws Exception {
        var file=new MockMultipartFile("file","bad.pdf","application/pdf","%PDF-broken".getBytes());
        mvc.perform(multipart("/api/v1/documents/parse").file(file))
            .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error").value("INVALID_PDF"));
        verifyNoInteractions(docling,model);
    }
    @Test void rejectsPageLimit() throws Exception {
        mvc.perform(multipart("/api/v1/documents/parse").file(TestData.pdf(3)))
            .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.error").value("PAGE_LIMIT_EXCEEDED"));
        verifyNoInteractions(docling,model);
    }
    @Test void missingFileAndInvalidTypeAreBadRequests() throws Exception {
        mvc.perform(multipart("/api/v1/documents/parse")).andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/v1/documents/parse").file(TestData.pdf(1))
            .param("documentType","INVALID")).andExpect(status().isBadRequest());
    }
    @Test void missingModelConfigurationReturns503() throws Exception {
        when(model.configured()).thenReturn(false);
        mvc.perform(multipart("/api/v1/documents/parse").file(TestData.pdf(1)))
            .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error").value("OLLAMA_NOT_CONFIGURED"));
        verifyNoInteractions(docling);
    }
    @Test void bothSupportedTypesReturnReview() throws Exception {
        when(docling.convert(any())).thenReturn(TestData.source());
        when(model.extract(any(),any())).thenAnswer(call -> new ModelClient.Reply(
            call.getArgument(1,Type.class).name(),List.of()));
        for (Type type : Type.values()) {
            when(docling.convert(any())).thenReturn(type==Type.BANK_STATEMENT ? TestData.source()
                : new Source(1,List.of(new Element("p",1,"Earnings statement"))));
            mvc.perform(multipart("/api/v1/documents/parse").file(TestData.pdf(1)).param("documentType",type.name()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.documentType").value(type.name()))
                .andExpect(jsonPath("$.decision.action").value("HUMAN_REVIEW"))
                .andExpect(jsonPath("$.processingMetadata.provider").value("Ollama"))
                .andExpect(jsonPath("$.processingMetadata.executionId").value(org.hamcrest.Matchers.notNullValue()))
                .andExpect(jsonPath("$.processingMetadata.executionStartedAt").value(org.hamcrest.Matchers.notNullValue()))
                .andExpect(jsonPath("$.processingMetadata.buildVersion").value("1.0.0"))
                .andExpect(jsonPath("$.processingMetadata.gitCommit").value("unknown"));
        }
    }
    @Test void typeMismatchRequiresReview() throws Exception {
        when(docling.convert(any())).thenReturn(TestData.source());
        when(model.extract(any(),any())).thenReturn(new ModelClient.Reply("BANK_STATEMENT",List.of()));
        mvc.perform(multipart("/api/v1/documents/parse").file(TestData.pdf(1)).param("documentType","PAYSTUB"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.decision.reasonCodes[0]").value("DOCUMENT_TYPE_MISMATCH"));
    }
    @Test void dependencyFailureReturnsCodeWithoutDecisionAndReleasesSlot() throws Exception {
        when(docling.convert(any())).thenThrow(new ProcessingFailure("DOCLING_HTTP_502"));
        var response=controller.parse(TestData.pdf(1),null);
        assertEquals(503,response.getStatusCode().value());
        assertEquals("DOCLING_HTTP_502",((Map<?,?>)response.getBody()).get("error"));
        doReturn(TestData.source()).when(docling).convert(any());
        when(model.extract(any(),isNull())).thenReturn(new ModelClient.Reply("OTHER",List.of()));
        assertEquals(422,controller.parse(TestData.pdf(1),null).getStatusCode().value());
    }
    @Test void emptyDoclingResultIsControlledRejection() throws Exception {
        when(docling.convert(any())).thenReturn(new Source(1,List.of()));
        mvc.perform(multipart("/api/v1/documents/parse").file(TestData.pdf(1)))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error").value("NO_USABLE_SOURCE_ELEMENTS"))
            .andExpect(jsonPath("$.documentId").exists());
        verify(model,never()).extract(any(),any());
    }
    @Test void completedResponseHasFreshRuntimeIdentityAndPersistedSnapshot() throws Exception {
        when(docling.convert(any())).thenReturn(TestData.source());
        when(model.extract(any(),any())).thenReturn(new ModelClient.Reply("BANK_STATEMENT",List.of()));
        var response=mvc.perform(multipart("/api/v1/documents/parse").file(TestData.pdf(1))
                .param("documentType","BANK_STATEMENT"))
            .andExpect(status().isOk()).andReturn();
        var json=new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getResponse().getContentAsString());
        String id=json.path("documentId").asText();
        assertEquals(id,json.path("processingMetadata").path("executionId").asText());
        assertTrue(java.nio.file.Files.isRegularFile(java.nio.file.Path.of(System.getProperty("java.io.tmpdir"),
            "parser-test-diagnostics",id+".json")));
    }
    @Test void concurrentRequestIsBounded() throws Exception {
        var entered=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        when(docling.convert(any())).thenAnswer(call -> {
            entered.countDown();
            if (!release.await(5,TimeUnit.SECONDS)) throw new IllegalStateException("test timeout");
            return TestData.source();
        });
        when(model.extract(any(),eq(Type.BANK_STATEMENT))).thenReturn(new ModelClient.Reply("BANK_STATEMENT",List.of()));
        try (var executor=Executors.newSingleThreadExecutor()) {
            var first=executor.submit(()->controller.parse(TestData.pdf(1),null));
            try {
                assertTrue(entered.await(5,TimeUnit.SECONDS));
                var second=controller.parse(TestData.pdf(1),null);
                assertEquals(503,second.getStatusCode().value());
                assertEquals("CAPACITY_EXCEEDED",((Map<?,?>)second.getBody()).get("error"));
            } finally { release.countDown(); }
            assertEquals(200,first.get(5,TimeUnit.SECONDS).getStatusCode().value());
        }
    }
}
