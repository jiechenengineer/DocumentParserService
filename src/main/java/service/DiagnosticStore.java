package service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.stereotype.Component;

/** Local per-request diagnostic snapshots. These contain sensitive document text. */
@Component
class DiagnosticStore {
    private final ObjectMapper json;
    private final Path directory;
    @Autowired DiagnosticStore(ObjectMapper json,@Value("${parser.diagnostics-directory}") String directory) {
        this(json,Path.of(directory));
    }
    DiagnosticStore(ObjectMapper json,Path directory) { this.json=json; this.directory=directory; }
    Path directory() { return directory; }
    ObjectMapper mapper() { return json; }
    com.fasterxml.jackson.databind.JsonNode read(UUID id) throws IOException {
        try(var in=Files.newInputStream(directory.resolve(id+".json"))) { return json.readTree(in); }
    }
    void saveOriginal(UUID id,byte[] bytes) throws IOException {
        Files.createDirectories(directory);
        Path temp=Files.createTempFile(directory,".original-",".tmp");
        try {
            Files.write(temp,bytes);
            Files.move(temp,directory.resolve(id+".pdf"),StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temp); }
    }
    byte[] original(UUID id) throws IOException { return Files.readAllBytes(directory.resolve(id+".pdf")); }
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
