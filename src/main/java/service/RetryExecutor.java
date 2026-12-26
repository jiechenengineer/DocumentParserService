package service;

import java.net.SocketTimeoutException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;

/** Bounded retries for transient processing dependencies. */
@Component
class RetryExecutor {
    /** Injectable delay abstraction so retry timing can be tested without sleeping. */
    interface Sleeper { void sleep(long millis) throws InterruptedException; }
    /** Maximum dependency attempts, including the first call. */
    private final int attempts;
    /** Initial and maximum exponential backoff delay in milliseconds. */
    private final long initial,cap;
    /** Sleeper used between retryable failures. */
    private final Sleeper sleeper;
    @org.springframework.beans.factory.annotation.Autowired
    RetryExecutor(@Value("${parser.retry-attempts:3}") int attempts,
                  @Value("${parser.retry-initial-ms:150}") long initial,
                  @Value("${parser.retry-cap-ms:1500}") long cap) {
        this(attempts,initial,cap,Thread::sleep);
    }
    RetryExecutor(int attempts,long initial,long cap,Sleeper sleeper) {
        if(attempts<1 || initial<0 || cap<initial) throw new IllegalArgumentException("Invalid retry settings");
        this.attempts=attempts; this.initial=initial; this.cap=cap; this.sleeper=sleeper;
    }
    /** Returns whether the failure code or cause indicates a transient dependency issue. */
    static boolean retryable(ProcessingFailure e) {
        String code=e.code();
        if(Set.of("OLLAMA_TIMEOUT","OLLAMA_UNAVAILABLE","OCR_UNAVAILABLE").contains(code)) return true;
        if(code.matches("(?:OLLAMA|DOCLING)_HTTP_(?:408|429|500|502|503|504)")) return true;
        for(Throwable cause=e.getCause();cause!=null && cause!=cause.getCause();cause=cause.getCause())
            if(cause instanceof ResourceAccessException || cause instanceof SocketTimeoutException) return true;
        return false;
    }
    /** Runs an operation with bounded jittered backoff and appends each attempt to diagnostic history. */
    <T> T run(String stage,Supplier<T> operation,List<Map<String,Object>> history) throws InterruptedException {
        long delay=initial;
        for(int n=1;n<=attempts;n++) {
            long started=System.nanoTime();
            try {
                T result=operation.get();
                history.add(Map.of("stage",stage,"attempt",n,"outcome","SUCCESS",
                    "elapsedMs",(System.nanoTime()-started)/1_000_000));
                return result;
            } catch(ProcessingFailure e) {
                boolean retry=retryable(e) && n<attempts;
                long wait=retry && delay>0?ThreadLocalRandom.current().nextLong(delay/2,delay+1):0;
                history.add(Map.of("stage",stage,"attempt",n,"outcome",retry?"RETRY":"FAILED",
                    "code",e.code(),"delayMs",wait,"elapsedMs",(System.nanoTime()-started)/1_000_000));
                if(!retry) throw e;
                sleeper.sleep(wait);
                delay=delay>=cap/2?cap:Math.min(cap,delay*2);
            }
        }
        throw new IllegalStateException("Retry loop exhausted");
    }
}
