package service;

import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class RetryExecutorTest {
    @Test void transientFailureRetriesAndPersistsAttempts() throws Exception {
        var waits=new ArrayList<Long>();
        var history=new ArrayList<Map<String,Object>>();
        var calls=new AtomicInteger();
        var retry=new RetryExecutor(3,100,400,waits::add);
        assertEquals("ok",retry.run("MODEL",()->{
            if(calls.incrementAndGet()<3) throw new ProcessingFailure("OLLAMA_TIMEOUT");
            return "ok";
        },history));
        assertEquals(3,history.size());
        assertEquals(List.of("RETRY","RETRY","SUCCESS"),history.stream().map(m->m.get("outcome")).toList());
        assertTrue(waits.get(0)>=50 && waits.get(0)<=100);
        assertTrue(waits.get(1)>=100 && waits.get(1)<=200);
    }
    @Test void permanentFailureAndExhaustionStop() {
        var retry=new RetryExecutor(2,0,0,m->{});
        var history=new ArrayList<Map<String,Object>>();
        assertThrows(ProcessingFailure.class,()->retry.run("MODEL",()->{throw new ProcessingFailure("OLLAMA_HTTP_400");},history));
        assertEquals(1,history.size());
        history.clear();
        assertThrows(ProcessingFailure.class,()->retry.run("MODEL",()->{throw new ProcessingFailure("OLLAMA_TIMEOUT");},history));
        assertEquals(2,history.size());
    }
}
