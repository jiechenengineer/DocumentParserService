package service;

import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Aggregate operational events contain no document content or identifiers. */
final class OperationalTelemetry {
    /** Emits aggregate counts only; no per-document identifier or source content is retained. */
    private static final Logger LOG=LoggerFactory.getLogger(OperationalTelemetry.class);
    private final LongAdder completed=new LongAdder(), rejected=new LongAdder(),
        unavailable=new LongAdder(), elapsed=new LongAdder();

    record Snapshot(long completed,long rejected,long unavailable,long elapsedMs) {}
    /** Returns the current process-local aggregate counters. */
    Snapshot snapshot() {
        return new Snapshot(completed.sum(),rejected.sum(),unavailable.sum(),elapsed.sum());
    }
    /** Adds one request status and elapsed time to the aggregate counters. */
    void record(int status,long elapsedMs) {
        if(status>=500) unavailable.increment();
        else if(status>=400) rejected.increment();
        else completed.increment();
        elapsed.add(Math.max(0,elapsedMs));
        Snapshot s=snapshot();
        LOG.info("document_processing status={} elapsedMs={} completed={} rejected={} unavailable={} totalElapsedMs={}",
            status,elapsedMs,s.completed(),s.rejected(),s.unavailable(),s.elapsedMs());
    }
}
