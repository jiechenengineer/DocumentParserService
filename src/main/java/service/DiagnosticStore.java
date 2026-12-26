package service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.stereotype.Component;

/** Stores request snapshots and source PDFs locally; stored data can contain sensitive financial information. */
@Component
class DiagnosticStore {
    /** Serializer shared with the job and review stores. */
    private final ObjectMapper json;
    /** Root directory for snapshots, original uploads, and job records. */
    private final Path directory;
    @Autowired DiagnosticStore(ObjectMapper json,@Value("${parser.diagnostics-directory}") String directory) {
        this(json,Path.of(directory));
    }
    DiagnosticStore(ObjectMapper json,Path directory) { this.json=json; this.directory=directory; }
    Path directory() { return directory; }
    ObjectMapper mapper() { return json; }
    /** Reads one processing snapshot by document identifier. */
    com.fasterxml.jackson.databind.JsonNode read(UUID id) throws IOException {
        try(var in=Files.newInputStream(directory.resolve(id+".json"))) { return json.readTree(in); }
    }
    /** Atomically stores the original PDF needed by reviewer evidence endpoints. */
    void saveOriginal(UUID id,byte[] bytes) throws IOException {
        Files.createDirectories(directory);
        Path temp=Files.createTempFile(directory,".original-",".tmp");
        try {
            Files.write(temp,bytes);
            Files.move(temp,directory.resolve(id+".pdf"),StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temp); }
    }
    byte[] original(UUID id) throws IOException { return Files.readAllBytes(directory.resolve(id+".pdf")); }
    /** Atomically writes diagnostic JSON, restricting file permissions where supported. */
    void save(UUID id,Map<String,Object> data) throws IOException {
        Files.createDirectories(directory);
        Path temp=Files.createTempFile(directory,".pending-",".json");
        try {
            try { Files.setPosixFilePermissions(temp,PosixFilePermissions.fromString("rw-------")); }
            catch(UnsupportedOperationException ignored) { }
            json.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(),data);
            Files.move(temp,directory.resolve(id+".json"),StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temp); }
    }
}
