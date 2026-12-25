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
