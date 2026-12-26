package service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class PhaseOnePointSixTest {
    @TempDir Path dir;
    final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    DiagnosticStore store() { return new DiagnosticStore(json,dir); }
    UUID snapshot() throws Exception {
        UUID id=UUID.randomUUID();
        store().save(id,Map.of("httpStatus",200,"response",Map.of("extractedDocument",
            Map.of("employeeName",Map.of("value","Alex Reed","status","EXTRACTED"),
                "deductions",List.of())),
            "fields",Map.of("employeeName",Map.of("candidates",List.of(Map.of("rawValue","Alex Reed"))))));
        return id;
    }
    @Test void reviewPreservesMachineAndRequiresCorrectionReason() throws Exception {
        UUID id=snapshot();
        var review=TestReviewRepository.controller(store(),json);
        var before=store().read(id);
        var value=json.readTree("\"Avery Reed\"");
        assertThrows(ResponseStatusException.class,()->review.decide(id,
            new ReviewController.Request(ReviewController.Decision.CORRECT,"employeeName",value,null,"","reviewer")));
        assertEquals(201,review.decide(id,new ReviewController.Request(ReviewController.Decision.CORRECT,
            "employeeName",value,null,"Read the original page","reviewer")).getStatusCode().value());
        assertEquals(before,store().read(id));
        assertTrue(review.review(id).toString().contains("Avery Reed"));
    }
    @Test void reviewValidatesTargetsAndCandidateIndices() throws Exception {
        UUID id=snapshot(); var review=TestReviewRepository.controller(store(),json);
        assertThrows(ResponseStatusException.class,()->review.decide(id,new ReviewController.Request(
            ReviewController.Decision.ACCEPT,"unknown",null,null,null,null)));
        assertThrows(ResponseStatusException.class,()->review.decide(id,new ReviewController.Request(
            ReviewController.Decision.RESOLVE_CONFLICT,"employeeName",null,4,"reason",null)));
        assertEquals(201,review.decide(id,new ReviewController.Request(
            ReviewController.Decision.CONFIRM_COLLECTION_COMPLETE,"deductions",null,null,"Checked page",null))
            .getStatusCode().value());
        assertThrows(ResponseStatusException.class,()->review.decide(id,new ReviewController.Request(
            ReviewController.Decision.ACCEPT,"deductions",null,null,null,null)));
    }
    @Test void concurrentSubmissionHasOneOwnerAndRetryIsTraceable() throws Exception {
        var jobs=new JobStore(store()); UUID key=UUID.randomUUID();
        try(var pool=Executors.newFixedThreadPool(8)) {
            var calls=new ArrayList<Callable<JobStore.Start>>();
            for(int i=0;i<8;i++) calls.add(()->jobs.begin(key,"same"));
            var starts=new ArrayList<JobStore.Start>();
            for(var f:pool.invokeAll(calls)) starts.add(f.get());
            assertEquals(1,starts.stream().filter(s->s.conflict()==null).count());
            var first=starts.stream().filter(s->s.conflict()==null).findFirst().orElseThrow().attempt();
            jobs.finish(first,503);
            var retry=jobs.begin(key,"same").attempt();
            assertNotEquals(first.executionId(),retry.executionId());
            assertEquals("IDEMPOTENCY_KEY_REUSED",jobs.begin(key,"different").conflict());
            assertEquals(2,jobs.history(key).size());
        }
    }
    @Test void restartRecoversPersistedResultOrRecordsInterruption() throws Exception {
        UUID key=UUID.randomUUID();
        var first=new JobStore(store()).begin(key,"a").attempt();
        store().save(first.executionId(),Map.of("httpStatus",200,"response",Map.of("documentId",first.executionId())));
        var restarted=new JobStore(store());
        assertNotNull(restarted.begin(key,"a").replay());
        assertEquals("COMPLETED",restarted.history(key).get(0).state());
        UUID other=UUID.randomUUID();
        new JobStore(store()).begin(other,"b");
        var recovered=new JobStore(store());
        assertEquals("INTERRUPTED",recovered.status(other).get(0).state());
        assertNull(recovered.begin(other,"b").conflict());
        assertTrue(recovered.history(other).stream().anyMatch(a->a.state().equals("INTERRUPTED")));
    }
    @Test void retainedOriginalCanBeViewedAndAllReviewDecisionsRemainSeparate() throws Exception {
        UUID id=snapshot();
        store().saveOriginal(id,TestData.pdf(1).getBytes());
        var review=TestReviewRepository.controller(store(),json);
        assertTrue(review.page(id,1).getBody().length>0);
        assertTrue(review.original(id).getBody().length>0);
        for(var decision:List.of(ReviewController.Decision.ACCEPT,ReviewController.Decision.MISSING,
                ReviewController.Decision.UNSUPPORTED,ReviewController.Decision.UNREADABLE,
                ReviewController.Decision.RESOLVE_CONFLICT)) {
            assertEquals(201,review.decide(id,new ReviewController.Request(decision,"employeeName",
                null,0,"Reviewed source","reviewer")).getStatusCode().value());
        }
        assertTrue(review.review(id).toString().contains("Alex Reed"));
        assertThrows(ResponseStatusException.class,()->review.page(id,2));
    }
    @Test void collectionSignalDistinguishesMeasuredIncompleteFromUnknown() {
        for(String status:List.of("COMPLETE","INCOMPLETE","UNKNOWN")) {
            var extractor=new CollectionExtractor() {
                @Override Result extract(Domain.Type type,Domain.Source source) {
                    return new Result(List.of(),List.of(),List.of(),List.of(),Map.of("status",status));
                }
            };
            var assessment=new Assessment(TestData.settings(2,1,0),TestData.grounding(),extractor);
            var result=assessment.assess(Domain.Type.BANK_STATEMENT,
                new ModelClient.Reply("BANK_STATEMENT",List.of()),TestData.source());
            var signals=(Map<?,?>)result.trustAssessment().get("signals");
            var signal=(Map<?,?>)signals.get("collectionCompleteness");
            assertEquals(status.equals("UNKNOWN")?"UNKNOWN":"ASSESSED",signal.get("status"));
            assertEquals(status.equals("COMPLETE")?100:0,signal.get("score"));
            assertEquals(false,result.trustAssessment().get("acceptanceEligible"));
        }
    }
    @Test void persistenceFailureDoesNotStartJob() throws Exception {
        Path file=dir.resolve("not-directory"); Files.writeString(file,"x");
        var jobs=new JobStore(new DiagnosticStore(json,file));
        assertThrows(java.io.IOException.class,()->jobs.begin(UUID.randomUUID(),"x"));
    }
}
