package service;
import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
/** Reads and orders legacy file-based review events during repository migration. */
final class ReviewHistory {
    /** Loads legacy events and rejects histories with conflicting revision numbers. */
    static List<JsonNode> readLegacy(Path directory,UUID id,ObjectMapper json) {
        Path dir=directory.resolve(id+".review");
        if(!Files.exists(dir)) return List.of();
        try(var files=Files.list(dir)) {
            var entries=new ArrayList<JsonNode>();
            for(Path p:files.filter(f->f.toString().endsWith(".json")).toList())
                entries.add(json.readTree(p.toFile()));
            // Legacy records precede revisioned records. Within the legacy prefix
            // use actual instants, with the ID providing a stable fallback for ties.
            entries.sort(Comparator.comparingInt((JsonNode n)->n.path("revision").canConvertToInt()?1:0)
                .thenComparingInt(n->n.path("revision").asInt(0))
                .thenComparing(n->legacyTimestamp(n))
                .thenComparing(n->n.path("decisionId").asText()));
            int expected=1;
            for(JsonNode entry:entries) {
                if(entry.path("revision").canConvertToInt() && entry.path("revision").asInt()!=expected)
                    throw new ResponseStatusException(HttpStatus.CONFLICT,"Review history revision conflict");
                expected++;
            }
            return entries;
        } catch(IOException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Review history unavailable",e); }
    }
    private static Instant legacyTimestamp(JsonNode event) {
        try { return Instant.parse(event.path("timestamp").asText()); }
        catch(java.time.format.DateTimeParseException e) { return Instant.MIN; }
    }
}
