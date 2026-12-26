package service;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;

/** Filesystem fixture adapter for offline state-machine tests. PostgreSQL is tested separately. */
final class TestReviewRepository implements ReviewRepository {
    private final DiagnosticStore store;
    private final ObjectMapper json;
    TestReviewRepository(DiagnosticStore store,ObjectMapper json) { this.store=store; this.json=json; }
    static ReviewController controller(DiagnosticStore store,ObjectMapper json) {
        return new ReviewController(store,json,new TestReviewRepository(store,json));
    }
    public <T> T transaction(UUID id,Function<Session,T> operation) {
        synchronized(TestReviewRepository.class) {
            var history=new ArrayList<>(ReviewHistory.readLegacy(store.directory(),id,json));
            return operation.apply(new Session() {
                public List<JsonNode> history() { return List.copyOf(history); }
                public void append(JsonNode event) {
                    try {
                        Path dir=store.directory().resolve(id+".review"); Files.createDirectories(dir);
                        Path temp=Files.createTempFile(dir,".pending-",".tmp");
                        try {
                            json.writeValue(temp.toFile(),event);
                            Files.move(temp,dir.resolve(event.path("decisionId").asText()+".json"),StandardCopyOption.ATOMIC_MOVE);
                        } finally { Files.deleteIfExists(temp); }
                        history.add(event);
                    } catch(IOException e) { throw new RuntimeException(e); }
                }
            });
        }
    }
}
