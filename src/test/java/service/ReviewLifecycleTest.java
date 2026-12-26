package service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.server.ResponseStatusException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class ReviewLifecycleTest {
    @TempDir Path dir;
    final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    ReviewController controller;
    UUID id;
    void setup() throws Exception {
        var store=new DiagnosticStore(json,dir);
        id=UUID.randomUUID();
        store.save(id,Map.of("httpStatus",200,"response",Map.of("extractedDocument",
            Map.of("employeeName",Map.of("value","Alex Reed","status","EXTRACTED")))));
        controller=TestReviewRepository.controller(store,json);
    }
    ReviewController.Transition transition(ReviewController.Lifecycle action) {
        return new ReviewController.Transition(action,"Reviewed source","reviewer");
    }
    @Test void lifecycleReplayAndReopenSurviveReconstruction() throws Exception {
        setup();
        UUID start=UUID.randomUUID();
        assertEquals(201,controller.transition(id,transition(ReviewController.Lifecycle.START),start,0).getStatusCode().value());
        assertEquals(200,controller.transition(id,transition(ReviewController.Lifecycle.START),start,0).getStatusCode().value());
        var correction=new ReviewController.Request(ReviewController.Decision.CORRECT,"employeeName",
            json.readTree("\"Alex R Reed\""),null,"Read source","reviewer");
        controller.submitDecision(id,correction,UUID.randomUUID(),1);
        controller.transition(id,transition(ReviewController.Lifecycle.CORRECT),UUID.randomUUID(),2);
        controller=TestReviewRepository.controller(new DiagnosticStore(json,dir),json);
        assertEquals("CORRECTED",((Map<?,?>)controller.review(id)).get("reviewState"));
        assertThrows(ResponseStatusException.class,()->controller.submitDecision(id,correction,UUID.randomUUID(),3));
        controller.transition(id,transition(ReviewController.Lifecycle.REOPEN),UUID.randomUUID(),3);
        assertEquals("REOPENED",((Map<?,?>)controller.review(id)).get("reviewState"));
    }
    @Test void concurrentReviewersCannotWriteTheSameRevision() throws Exception {
        setup();
        try(var pool=Executors.newFixedThreadPool(2)) {
            var tasks=new ArrayList<Callable<Integer>>();
            for(int i=0;i<2;i++) tasks.add(()->{
                try { return controller.transition(id,transition(ReviewController.Lifecycle.START),
                    UUID.randomUUID(),0).getStatusCode().value(); }
                catch(ResponseStatusException e) { return e.getStatusCode().value(); }
            });
            var codes=new HashSet<Integer>();
            for(var future:pool.invokeAll(tasks)) codes.add(future.get());
            assertEquals(Set.of(201,409),codes);
        }
    }
    @Test void approvalAndRejectionCanBeReopenedWithoutChangingMachineResult() throws Exception {
        setup();
        controller.transition(id,transition(ReviewController.Lifecycle.START),UUID.randomUUID(),0);
        UUID approval=UUID.randomUUID();
        controller.transition(id,transition(ReviewController.Lifecycle.APPROVE),approval,1);
        assertEquals("APPROVED",((Map<?,?>)controller.review(id)).get("reviewState"));
        assertThrows(ResponseStatusException.class,()->controller.transition(id,
            transition(ReviewController.Lifecycle.REJECT),approval,1));
        controller.transition(id,transition(ReviewController.Lifecycle.REOPEN),UUID.randomUUID(),2);
        controller.transition(id,transition(ReviewController.Lifecycle.START),UUID.randomUUID(),3);
        controller.transition(id,transition(ReviewController.Lifecycle.REJECT),UUID.randomUUID(),4);
        var result=(Map<?,?>)controller.review(id);
        assertEquals("REJECTED",result.get("reviewState"));
        var machine=(com.fasterxml.jackson.databind.JsonNode)result.get("machineResponse");
        assertEquals("Alex Reed",machine.path("extractedDocument").path("employeeName").path("value").asText());
    }
}
