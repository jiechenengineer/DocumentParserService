package service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Reviewer decisions are separate records. The machine snapshot is never rewritten. */
@RestController
@RequestMapping("/api/v1/documents/{id}/review")
class ReviewController {
    enum Decision { ACCEPT, CORRECT, MISSING, UNSUPPORTED, UNREADABLE, RESOLVE_CONFLICT, CONFIRM_COLLECTION_COMPLETE }
    record Request(Decision decision,String path,JsonNode value,Integer candidateIndex,String reason,String reviewer) {}
    private final DiagnosticStore store;
    private final ObjectMapper json;
    ReviewController(DiagnosticStore store,ObjectMapper json) { this.store=store; this.json=json; }

    private JsonNode snapshot(UUID id) {
        try {
            JsonNode n=store.read(id);
            if(n.path("httpStatus").asInt()!=200) throw new ResponseStatusException(HttpStatus.CONFLICT,"No completed extraction");
            return n;
        } catch(NoSuchFileException e) { throw new ResponseStatusException(HttpStatus.NOT_FOUND); }
        catch(IOException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Snapshot unavailable",e); }
    }
    private Path decisions(UUID id) { return store.directory().resolve(id+".review"); }
    @GetMapping
    Object review(@PathVariable UUID id) {
        JsonNode n=snapshot(id);
        var sources=new ArrayList<JsonNode>();
        n.path("sourceElements").forEach(sources::add);
        n.path("collectionSourceElements").forEach(sources::add);
        var result=new LinkedHashMap<String,Object>();
        result.put("documentId",id);
        result.put("originalPageUrlTemplate","/api/v1/documents/"+id+"/review/pages/{page}");
        result.put("machineResponse",n.path("response"));
        result.put("fieldDiagnostics",n.path("fields"));
        result.put("sourceElements",sources);
        result.put("collectionAssessment",n.path("collectionAssessment"));
        result.put("reviewDecisions",readDecisions(id));
        result.put("reviewState","SEPARATE_FROM_MACHINE_ASSESSMENT");
        return result;
    }
    private List<JsonNode> readDecisions(UUID id) {
        Path dir=decisions(id);
        if(!Files.exists(dir)) return List.of();
        try(var files=Files.list(dir)) {
            var entries=new ArrayList<JsonNode>();
            for(Path p:files.filter(f->f.toString().endsWith(".json")).toList())
                entries.add(json.readTree(p.toFile()));
            entries.sort(Comparator.comparing((JsonNode n)->n.path("timestamp").asText())
                .thenComparing(n->n.path("decisionId").asText()));
            return entries;
        } catch(IOException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Review history unavailable",e); }
    }
    @PostMapping
    ResponseEntity<?> decide(@PathVariable UUID id,@RequestBody Request request) {
        JsonNode snapshot=snapshot(id);
        if(request==null || request.decision()==null || request.path()==null ||
           !request.path().matches("[a-zA-Z][a-zA-Z0-9]*(/[a-zA-Z0-9]+)*"))
            throw bad("A decision and a valid field or collection path are required");
        String path=request.path();
        JsonNode field=snapshot.path("response").path("extractedDocument").at("/"+path);
        if(field.isMissingNode()) throw bad("Unknown extraction path");
        boolean collection=request.decision()==Decision.CONFIRM_COLLECTION_COMPLETE;
        if(collection != field.isArray()) throw bad("Decision does not match target kind");
        if(!collection && (!field.isObject() || !field.has("status"))) throw bad("Target is not a field");
        if(request.decision()==Decision.ACCEPT && field.path("value").isNull()) throw bad("No extracted value to accept");
        if(request.decision()==Decision.CORRECT &&
            (request.value()==null || request.value().isNull() || request.value().isContainerNode()))
            throw bad("A scalar correction is required");
        if(request.decision()==Decision.RESOLVE_CONFLICT) {
            String scalarPath=path.replace('/','.');
            JsonNode candidates=snapshot.path("fields").path(scalarPath).path("candidates");
            Integer index=request.candidateIndex();
            if(index==null || index<0 || index>=candidates.size()) throw bad("Unknown candidate index");
        }
        if((request.decision()==Decision.CORRECT || request.decision()==Decision.RESOLVE_CONFLICT)
            && (request.reason()==null || request.reason().isBlank())) throw bad("A reason is required");
        var record=new LinkedHashMap<String,Object>();
        UUID decisionId=UUID.randomUUID();
        record.put("decisionId",decisionId); record.put("documentId",id);
        record.put("timestamp",Instant.now()); record.put("request",request);
        record.put("machineTarget",field); record.put("machineVerified",false);
        Path dir=decisions(id),temp=null;
        try {
            Files.createDirectories(dir);
            temp=Files.createTempFile(dir,".pending-",".tmp");
            json.writeValue(temp.toFile(),record);
            Files.move(temp,dir.resolve(decisionId+".json"),StandardCopyOption.ATOMIC_MOVE);
            return ResponseEntity.status(HttpStatus.CREATED).body(record);
        } catch(IOException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Review persistence failed",e); }
        finally { if(temp!=null) try { Files.deleteIfExists(temp); } catch(IOException ignored) { } }
    }
    @GetMapping(value="/pages/{page}",produces=MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> page(@PathVariable UUID id,@PathVariable int page) {
        snapshot(id);
        try(var pdf=Loader.loadPDF(store.original(id))) {
            if(page<1 || page>pdf.getNumberOfPages()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            var out=new ByteArrayOutputStream();
            ImageIO.write(new PDFRenderer(pdf).renderImageWithDPI(page-1,120),"png",out);
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(out.toByteArray());
        } catch(IOException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Original unavailable",e); }
    }
    @GetMapping(value="/original",produces=MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> original(@PathVariable UUID id) {
        snapshot(id);
        try { return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).body(store.original(id)); }
        catch(IOException e) { throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Original unavailable",e); }
    }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
}
