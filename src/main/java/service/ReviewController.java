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
    /** Manual reviewer outcomes for a scalar field or collection. */
    enum Decision { ACCEPT, CORRECT, MISSING, UNSUPPORTED, UNREADABLE, RESOLVE_CONFLICT, CONFIRM_COLLECTION_COMPLETE }
    /** One append-only field/collection decision request. */
    record Request(Decision decision,String path,JsonNode value,Integer candidateIndex,String reason,String reviewer) {}
    /** Review workflow state transition requested by a reviewer. */
    enum Lifecycle { START, APPROVE, CORRECT, REJECT, REOPEN }
    /** Lifecycle transition details; terminal transitions require a reason. */
    record Transition(Lifecycle action,String reason,String reviewer) {}
    /** Local extraction snapshot store used to show source and machine output. */
    private final DiagnosticStore store;
    /** Serializes review event payloads for durable persistence. */
    private final ObjectMapper json;
    /** Transactional repository that protects per-document revision ordering. */
    private final ReviewRepository repository;
    ReviewController(DiagnosticStore store,ObjectMapper json,ReviewRepository repository) {
        this.store=store; this.json=json; this.repository=repository;
    }

    private JsonNode snapshot(UUID id) {
        try {
            JsonNode n=store.read(id);
            if(n.path("httpStatus").asInt()!=200) throw new ResponseStatusException(HttpStatus.CONFLICT,"No completed extraction");
            return n;
        } catch(NoSuchFileException e) { throw new ResponseStatusException(HttpStatus.NOT_FOUND); }
        catch(IOException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Snapshot unavailable",e); }
    }
    /** Returns the immutable machine result, source evidence, and append-only review history. */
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
        var history=repository.transaction(id,ReviewRepository.Session::history);
        result.put("reviewDecisions",history.stream().filter(e->!e.path("kind").asText().equals("LIFECYCLE")).toList());
        result.put("reviewHistory",history);
        result.put("reviewRevision",history.size());
        result.put("reviewState",state(history));
        return result;
    }
    private String state(List<JsonNode> history) {
        return history.isEmpty()?"PENDING":history.get(history.size()-1).path("reviewState").asText("IN_PROGRESS");
    }
    private ResponseEntity<?> replay(List<JsonNode> history,UUID submission,String kind,Object request) {
        for(JsonNode entry:history) if(submission.toString().equals(entry.path("submissionId").asText())) {
            if(!kind.equals(entry.path("kind").asText()) || !json.valueToTree(request).equals(entry.path("request")))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Submission ID already used");
            return ResponseEntity.ok(entry);
        }
        return null;
    }
    private void checkRevision(List<JsonNode> history,int revision) {
        if(history.size()!=revision) throw new ResponseStatusException(HttpStatus.CONFLICT,"Review revision changed");
    }
    private int revision(String value) {
        try { return Integer.parseInt(value.replace(String.valueOf((char)34),"")); }
        catch(RuntimeException e) { throw bad("If-Match must contain the review revision"); }
    }
    /** HTTP entry point for a revision-checked, idempotent review decision. */
    @PostMapping
    ResponseEntity<?> decideRequest(@PathVariable UUID id,@RequestBody Request request,
            @RequestHeader("Idempotency-Key") UUID submission,@RequestHeader("If-Match") String revision) {
        return submitDecision(id,request,submission,revision(revision));
    }
    // Convenience entry point for in-process callers and existing tests.
    ResponseEntity<?> decide(UUID id,Request request) {
        return submitDecision(id,request,UUID.randomUUID(),repository.transaction(id,ReviewRepository.Session::history).size());
    }
    ResponseEntity<?> submitDecision(UUID id,Request request,UUID submission,int revision) {
        return repository.transaction(id,tx -> submitDecisionLocked(id,request,submission,revision,tx));
    }
    private ResponseEntity<?> submitDecisionLocked(UUID id,Request request,UUID submission,int revision,
                                                   ReviewRepository.Session tx) {
        var history=tx.history();
        var replay=replay(history,submission,"DECISION",request);
        if(replay!=null) return replay;
        checkRevision(history,revision);
        if(Set.of("APPROVED","CORRECTED","REJECTED").contains(state(history)))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Reopen the review first");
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
        record.put("machineTarget",field);
        record.put("machineVerified",false);
        return append(tx,id,submission,revision,"DECISION","IN_PROGRESS",request,record);
    }
    /** HTTP entry point for a revision-checked lifecycle transition. */
    @PostMapping("/lifecycle")
    ResponseEntity<?> transitionRequest(@PathVariable UUID id,@RequestBody Transition request,
            @RequestHeader("Idempotency-Key") UUID submission,@RequestHeader("If-Match") String revision) {
        return transition(id,request,submission,revision(revision));
    }
    ResponseEntity<?> transition(UUID id,Transition request,UUID submission,int revision) {
        return repository.transaction(id,tx -> transitionLocked(id,request,submission,revision,tx));
    }
    private ResponseEntity<?> transitionLocked(UUID id,Transition request,UUID submission,int revision,
                                               ReviewRepository.Session tx) {
        snapshot(id);
        if(request==null || request.action()==null) throw bad("A lifecycle action is required");
        var history=tx.history();
        var replay=replay(history,submission,"LIFECYCLE",request);
        if(replay!=null) return replay;
        checkRevision(history,revision);
        String current=state(history);
        String next=switch(request.action()) {
            case START -> Set.of("PENDING","REOPENED").contains(current)?"IN_PROGRESS":null;
            case APPROVE -> current.equals("IN_PROGRESS")?"APPROVED":null;
            case CORRECT -> current.equals("IN_PROGRESS")?"CORRECTED":null;
            case REJECT -> current.equals("IN_PROGRESS")?"REJECTED":null;
            case REOPEN -> Set.of("APPROVED","CORRECTED","REJECTED").contains(current)?"REOPENED":null;
        };
        if(next==null) throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid review transition");
        if(request.action()!=Lifecycle.START && (request.reason()==null || request.reason().isBlank()))
            throw bad("A lifecycle reason is required");
        if(request.action()==Lifecycle.CORRECT && history.stream().noneMatch(e->
            Set.of("CORRECT","RESOLVE_CONFLICT").contains(e.path("request").path("decision").asText())))
            throw bad("Record a correction before closing the review as corrected");
        return append(tx,id,submission,revision,"LIFECYCLE",next,request,new LinkedHashMap<>());
    }
    private ResponseEntity<?> append(ReviewRepository.Session tx,UUID id,UUID submission,int revision,String kind,String state,
                                      Object request,Map<String,Object> record) {
        UUID decisionId=UUID.randomUUID();
        record.put("decisionId",decisionId); record.put("documentId",id);
        record.put("submissionId",submission); record.put("revision",revision+1);
        record.put("kind",kind); record.put("reviewState",state);
        record.put("timestamp",Instant.now()); record.put("request",request);
        tx.append(json.valueToTree(record));
        return ResponseEntity.status(HttpStatus.CREATED).body(record);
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
