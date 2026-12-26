package service;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;

import java.util.*;
import java.util.concurrent.*;
import org.apache.pdfbox.Loader;
import static service.Domain.*;

/** Coordinates bounded PDF ingestion, conversion, classification, extraction, assessment, and diagnostics. */
@RestController
class DocumentController {
    /** Converts request PDFs into source elements while preserving Docling IDs. */
    private final DoclingClient docling;
    /** Produces candidate scalar values; grounding remains a separate deterministic stage. */
    private final ModelClient model;
    /** Maps grounded fields and collection results into response and decision objects. */
    private final Assessment assessment;
    /** Runtime limits and dependency endpoints. */
    private final Settings settings;
    /** Persists restricted local snapshots and originals for review. */
    private final DiagnosticStore diagnostics;
    /** Tracks request idempotency and execution attempts. */
    private final JobStore jobs;
    /** Retries only coded transient dependency failures. */
    private final RetryExecutor retries;
    /** Counts aggregate request outcomes without document identifiers or contents. */
    private final OperationalTelemetry telemetry=new OperationalTelemetry();
    /** Applies deterministic text and image-based type classification. */
    private final DocumentClassifier classifier=new DocumentClassifier();
    /** Limits active processing work and the number of requests allowed to wait for a slot. */
    private final Semaphore slots, admission;
    DocumentController(DoclingClient docling,ModelClient model,Assessment assessment,Settings settings,DiagnosticStore diagnostics) {
        this(docling,model,assessment,settings,diagnostics,new RetryExecutor(3,150,1500));
    }
    @org.springframework.beans.factory.annotation.Autowired
    DocumentController(DoclingClient docling,ModelClient model,Assessment assessment,Settings settings,
                       DiagnosticStore diagnostics,RetryExecutor retries) {
        this.retries=retries;
        this.docling=docling; this.model=model; this.assessment=assessment; this.settings=settings;
        this.diagnostics=diagnostics; this.jobs=new JobStore(diagnostics);
        slots=new Semaphore(settings.concurrency(),true);
        admission=new Semaphore(settings.concurrency()+settings.waiting(),true);
    }
    /**
     * HTTP entry point for parsing; optionally applies request-level idempotency.
     * @param file uploaded PDF
     * @param requested optional caller schema hint, checked against source classification
     * @param key optional idempotency key for safe request retries
     */
    @PostMapping(value="/api/v1/documents/parse", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<?> parseRequest(@RequestParam("file") MultipartFile file,
            @RequestParam(value="documentType",required=false) Type requested,
            @RequestHeader(value="Idempotency-Key",required=false) UUID key) {
        if(key==null) return parse(file,requested);
        try {
            var digest=java.security.MessageDigest.getInstance("SHA-256");
            digest.update(file.getBytes());
            digest.update(Objects.toString(requested,"AUTO").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String fingerprint=java.util.HexFormat.of().formatHex(digest.digest());
            var start=jobs.begin(key,fingerprint);
            if(start.conflict()!=null) return error(409,start.conflict());
            if(start.replay()!=null) return ResponseEntity.ok(start.replay());
            ResponseEntity<?> response=execute(file,requested,start.attempt().executionId());
            jobs.finish(start.attempt(),response.getStatusCode().value());
            return response;
        } catch(java.io.IOException | java.security.NoSuchAlgorithmException e) {
            FailureLog.error("JOB_PERSISTENCE_FAILED",e);
            return error(503,"JOB_PERSISTENCE_FAILED");
        }
    }
    /** Returns persisted processing attempts for an idempotency key. */
    @GetMapping("/api/v1/jobs/{key}")
    ResponseEntity<?> job(@PathVariable UUID key) {
        try {
            var history=jobs.status(key);
            return history.isEmpty()?error(404,"JOB_NOT_FOUND"):ResponseEntity.ok(history);
        } catch(java.io.IOException e) { return error(503,"JOB_READ_FAILED"); }
    }
    ResponseEntity<?> parse(MultipartFile file,Type requested) {
        return execute(file,requested,UUID.randomUUID());
    }
    private ResponseEntity<?> execute(MultipartFile file,Type requested,UUID id) {
        var audit=new LinkedHashMap<String,Object>();
        audit.put("documentId",id.toString());
        audit.put("schemaVersion","phase-1.3");
        audit.put("executionStartedAt",java.time.Instant.now().toString());
        audit.put("model",settings.model());
        audit.put("requestedType",requested);
        var pending=new TreeMap<String,Object>();
        var paths=new HashSet<String>();
        if(requested==null) { paths.addAll(DocumentClassifier.BANK); paths.addAll(DocumentClassifier.PAY); }
        else paths.addAll(DocumentClassifier.fields(requested));
        for(String path:paths) pending.put(path,Map.of("field",path,"status","NOT_EVALUATED","reason","PROCESSING_INCOMPLETE","candidates",List.of()));
        audit.put("fields",pending);
        long started=System.nanoTime();
        ResponseEntity<?> response=process(file,requested,id,audit);
        audit.put("processingMetrics",Map.of("elapsedMs",(System.nanoTime()-started)/1_000_000,
            "httpStatus",response.getStatusCode().value()));
        audit.put("httpStatus",response.getStatusCode().value());
        audit.put("response",response.getBody());
        try {
            if(response.getStatusCode().is2xxSuccessful()) diagnostics.saveOriginal(id,file.getBytes());
            diagnostics.save(id,audit);
        }
        catch(java.io.IOException | RuntimeException e) {
            FailureLog.error("DIAGNOSTIC_PERSISTENCE_FAILED",e);
            telemetry.record(503,(System.nanoTime()-started)/1_000_000);
            return error(503,"DIAGNOSTIC_PERSISTENCE_FAILED");
        }
        telemetry.record(response.getStatusCode().value(),(System.nanoTime()-started)/1_000_000);
        if(response.getBody() instanceof Map<?,?> body && !body.containsKey("documentId")) {
            var enriched=new LinkedHashMap<Object,Object>(body);
            enriched.put("documentId",id.toString());
            return ResponseEntity.status(response.getStatusCode()).body(enriched);
        }
        return response;
    }
    /** Runs one admitted parse attempt and records stage-level outcomes for diagnostics. */
    private ResponseEntity<?> process(MultipartFile file,Type requested,UUID id,Map<String,Object> audit) {
        if(!admission.tryAcquire()) { FailureLog.warn("CAPACITY_EXCEEDED"); return error(503,"CAPACITY_EXCEEDED"); }
        boolean acquired=false;
        var attempts=new ArrayList<Map<String,Object>>();
        audit.put("stageAttempts",attempts);
        String stage="ADMISSION";
        try {
            acquired=slots.tryAcquire(settings.deadline(),TimeUnit.SECONDS);
            if(!acquired) { FailureLog.warn("CAPACITY_EXCEEDED"); return error(503,"CAPACITY_EXCEEDED"); }
            stage="PDF_READ";
            byte[] bytes=file.getBytes();
            if(bytes.length<5 || !new String(bytes,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-"))
                return error(415,"PDF_REQUIRED");
            int pageCount;
            try(var pdf=Loader.loadPDF(bytes)) {
                pageCount=pdf.getNumberOfPages();
                if(pdf.isEncrypted()) return error(422,"ENCRYPTED_PDF");
                if(pdf.getNumberOfPages()>settings.maxPages()) return error(413,"PAGE_LIMIT_EXCEEDED");
            } catch(java.io.IOException e) { FailureLog.error("INVALID_PDF",e); return error(422,"INVALID_PDF"); }
            if (!model.configured()) throw new ProcessingFailure("OLLAMA_NOT_CONFIGURED");
            stage="DOCLING";
            Source original=retries.run("DOCLING",()->docling.convert(file),attempts);
            PageOcr ocr=new PageOcr(bytes);
            List<Element> augmented=new ArrayList<>(original.elements());
            List<DocumentClassifier.Classification> imageClassifications=new ArrayList<>();
            for(int page=1;page<=pageCount;page++) {
                if(!PageOcr.degraded(original.elements(),page)) continue;
                PageOcr.Page reading=readOcr(ocr,page,attempts);
                var imageType=classifier.classifyImage(reading);
                imageClassifications.add(imageType);
                if(imageType.outcome()==DocumentClassifier.Outcome.SUPPORTED)
                    augmented.addAll(reading.elements());
            }
            Source source=new Source(pageCount,List.copyOf(augmented));
            audit.put("doclingSourceElements",original.elements());
            audit.put("sourceElements",source.elements());
            audit.put("imageClassifications",imageClassifications);
            audit.put("ocrPages",ocr.snapshots());
            if(source.elements().isEmpty()) return error(422,"NO_USABLE_SOURCE_ELEMENTS");
            stage="CLASSIFICATION";
            var classification=classifier.classify(original);
            var supportedImages=imageClassifications.stream()
                .filter(c -> c.outcome()==DocumentClassifier.Outcome.SUPPORTED).map(DocumentClassifier.Classification::type)
                .distinct().toList();
            Type originalType=classification.type();
            boolean conflictingOriginal=classification.indicators().stream().anyMatch(x -> x.startsWith("BANK_"))
                && classification.indicators().stream().anyMatch(x -> x.startsWith("PAY_"));
            if(supportedImages.size()>1 || conflictingOriginal || (originalType!=null &&
                supportedImages.stream().anyMatch(t -> t!=originalType))) {
                classification=new DocumentClassifier.Classification(DocumentClassifier.Outcome.AMBIGUOUS,null,
                    List.of("CONFLICTING_TEXT_AND_IMAGE_TYPES"));
            } else if(classification.outcome()==DocumentClassifier.Outcome.AMBIGUOUS && supportedImages.size()==1) {
                classification=imageClassifications.stream().filter(c -> c.type()==supportedImages.get(0)).findFirst().orElseThrow();
            }
            audit.put("classification",classification);
            if(classification.outcome()!=DocumentClassifier.Outcome.SUPPORTED)
                return error(422,classification.outcome()==DocumentClassifier.Outcome.OTHER
                    ? "DOCUMENT_TYPE_UNSUPPORTED" : "DOCUMENT_TYPE_UNDETERMINED");
            Type detected=classification.type();
            stage="MODEL";
            final Source modelSource=source;
            var reply=retries.run("MODEL",()->model.extract(modelSource,detected),attempts);
            audit.put("modelReply",reply);
            if(!classifier.compatible(detected,reply))
                return error(422,"DOCUMENT_SCHEMA_MISMATCH");
            stage="ASSESSMENT";
            if(detected==Type.PAYSTUB || detected==Type.BANK_STATEMENT) {
                var collectionElements=new ArrayList<Element>(source.elements());
                var ids=new HashSet<String>(); collectionElements.forEach(e->ids.add(e.id()));
                for(int page=1;page<=pageCount;page++) for(Element e:readOcr(ocr,page,attempts).elements())
                    if(ids.add(e.id())) collectionElements.add(e);
                source=new Source(pageCount,source.elements(),List.copyOf(collectionElements));
                audit.put("collectionSourceElements",source.collectionElements());
            }
            // Page-level OCR is also useful when a readable Docling page omits a
            // particular labeled field. Keep its original IDs and page coordinates.
            // Monetary values still require independent numeric corroboration.
            if(detected==Type.PAYSTUB) {
                var scalarElements=new ArrayList<Element>(source.elements());
                var ids=new HashSet<String>(); scalarElements.forEach(e->ids.add(e.id()));
                for(int page=1;page<=pageCount;page++) {
                    for(Element e:readOcr(ocr,page,attempts).elements())
                        if(e.confidence()!=null && e.confidence()>=90 && ids.add(e.id())) scalarElements.add(e);
                }
                source=new Source(pageCount,List.copyOf(scalarElements),source.collectionElements());
                audit.put("sourceElements",source.elements());
            }
            Grounding session=new Grounding(NumericVerifier.forPdf(bytes,ocr));
            var result=assessment.assess(detected,reply,source,session);
            audit.put("fields",session.diagnostics());
            audit.put("collectionAssessment",result.collectionAssessment());
            audit.put("ocrPages",ocr.snapshots());
            var decision=new LinkedHashMap<>(result.decision());
            if(requested!=null && requested!=detected) {
                decision.put("reasonCodes",List.of("DOCUMENT_TYPE_MISMATCH"));
            }
            if(requested!=null && requested!=detected)
                decision.put("reasonCodes",List.of("DOCUMENT_TYPE_MISMATCH","ASSESSMENT_INCOMPLETE"));
            return ResponseEntity.ok(Map.of("documentId",id.toString(),
                "processingStatus","COMPLETED","documentType",detected,"schemaVersion","1.0",
                "extractedDocument",result.extractedDocument(),"trustAssessment",result.trustAssessment(),
                "decision",decision,"processingMetadata",Map.of("parser","Docling","provider","Ollama",
                "model",settings.model(),"chunkCount",1,"executionId",id.toString(),
                "executionStartedAt",audit.get("executionStartedAt"),
                "buildVersion",System.getenv().getOrDefault("APP_VERSION","1.0.0"),
                "gitCommit",System.getenv().getOrDefault("GIT_COMMIT","unknown"))));
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt(); FailureLog.warn("INTERRUPTED", e); return error(503,"INTERRUPTED");
        } catch(ProcessingFailure e) {
            return error(503,e.code());
        } catch(Exception e) {
            String code=stage + "_FAILED";
            FailureLog.error(code,e);
            return error(503,code);
        }
        finally { if(acquired) slots.release(); admission.release(); }
    }
    private PageOcr.Page readOcr(PageOcr ocr,int page,List<Map<String,Object>> attempts) throws InterruptedException {
        if(ocr.hasPage(page)) return ocr.page(page);
        try {
            return retries.run("OCR_PAGE_"+page,()->{
                var reading=ocr.retryPage(page);
                if(reading.outcome().equals("UNAVAILABLE")) throw new ProcessingFailure("OCR_UNAVAILABLE");
                return reading;
            },attempts);
        } catch(ProcessingFailure e) { return ocr.page(page); }
    }
    /** Returns the stable, minimal error body expected by API clients. */
    private ResponseEntity<?> error(int status,String code) {
        if (status >= 400 && status < 500) FailureLog.warn(code);
        return ResponseEntity.status(status).body(Map.of("error",code));
    }
}
