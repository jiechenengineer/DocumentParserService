package service;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Single-instance job coordination. Each attempt has its own persisted execution record. */
final class JobStore {
    /** One persisted execution attempt for a client idempotency key. */
    record Attempt(UUID key,UUID executionId,String fingerprint,String state,Instant updatedAt,Integer httpStatus) {}
    /** Result of checking whether a key starts, replays, or conflicts with an attempt. */
    record Start(Attempt attempt,JsonNode replay,String conflict) {}
    /** Diagnostic persistence shared with processing snapshots. */
    private final DiagnosticStore store;
    /** Process-local in-flight key set; durable attempt metadata remains under diagnostics. */
    private final Set<UUID> active=new HashSet<>();
    JobStore(DiagnosticStore store) { this.store=store; }
    private Path dir(UUID key) { return store.directory().resolve("jobs").resolve(key.toString()); }
    private void write(Attempt a) throws IOException {
        Path dir=dir(a.key()); Files.createDirectories(dir);
        Path temp=Files.createTempFile(dir,".pending-",".tmp");
        try {
            store.mapper().writeValue(temp.toFile(),a);
            Files.move(temp,dir.resolve(a.executionId()+".json"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }
    synchronized List<Attempt> history(UUID key) throws IOException {
        if(!Files.exists(dir(key))) return List.of();
        var result=new ArrayList<Attempt>();
        try(var files=Files.list(dir(key))) {
            for(Path p:files.filter(x->x.toString().endsWith(".json")).toList())
                result.add(store.mapper().readValue(p.toFile(),Attempt.class));
        }
        result.sort(Comparator.comparing(Attempt::updatedAt));
        return result;
    }
    synchronized List<Attempt> status(UUID key) throws IOException {
        var history=history(key);
        if(history.isEmpty() || active.contains(key)) return history;
        Attempt last=history.get(history.size()-1);
        if(last.state().equals("PROCESSING")) {
            JsonNode saved=null;
            try { saved=store.read(last.executionId()); } catch(NoSuchFileException ignored) { }
            boolean completed=saved!=null && saved.path("httpStatus").asInt()==200;
            write(new Attempt(key,last.executionId(),last.fingerprint(),completed?"COMPLETED":"INTERRUPTED",
                Instant.now(),completed?200:null));
            return history(key);
        }
        return history;
    }
    /** Begins a new attempt, returns an idempotent replay, or reports an in-flight/conflict result. */
    synchronized Start begin(UUID key,String fingerprint) throws IOException {
        var history=status(key);
        if(!history.isEmpty()) {
            Attempt last=history.get(history.size()-1);
            if(!last.fingerprint().equals(fingerprint)) return new Start(last,null,"IDEMPOTENCY_KEY_REUSED");
            if(active.contains(key)) return new Start(last,null,"JOB_IN_PROGRESS");
            if(last.state().equals("COMPLETED")) return new Start(last,store.read(last.executionId()).path("response"),null);
        }
        Attempt attempt=new Attempt(key,UUID.randomUUID(),fingerprint,"PROCESSING",Instant.now(),null);
        write(attempt); active.add(key);
        return new Start(attempt,null,null);
    }
    /** Persists the final HTTP outcome and releases the process-local in-flight marker. */
    synchronized void finish(Attempt a,int status) throws IOException {
        try { write(new Attempt(a.key(),a.executionId(),a.fingerprint(),status==200?"COMPLETED":"FAILED",Instant.now(),status)); }
        finally { active.remove(a.key()); }
    }
}
