package service;

import com.fasterxml.jackson.databind.*;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Local development evaluation. Writes counts only, without field values. */
class StarterPackEvaluationIT {
    private final ObjectMapper json=new ObjectMapper();
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String base=System.getenv().getOrDefault("PARSER_BASE_URL","http://127.0.0.1:8080");
    private final Path pack=Path.of("starter-pack");
    // Phase 1.20 omissions, compared with the unchanged source-checked labels.
    private static final Map<String,Set<String>> PAYSTUB_REGRESSIONS=Map.of(
        "paystub_03",Set.of("employer.name","employer.address","pay_period.pay_date","pay_period.pay_frequency","pay_period.net_pay"),
        "paystub_04",Set.of("employer.name","employer.address","pay_period.start_date","pay_period.end_date",
            "pay_period.pay_date","pay_period.pay_frequency","pay_period.net_pay"),
        "paystub_05",Set.of("employer.name","employer.address","pay_period.gross_earnings_ytd","pay_period.net_pay"),
        "paystub_06",Set.of("employer.name","employer.address","pay_period.start_date","pay_period.end_date"));

    private final Map<String,String> paths=Map.ofEntries(
        Map.entry("account.account_holder_name","accountHolderName"),
        Map.entry("account.institution_name","institutionName"), Map.entry("account.account_type","accountType"),
        Map.entry("account.currency_code","currencyCode"),
        Map.entry("statement_period.start_date","startDate"), Map.entry("statement_period.end_date","endDate"),
        Map.entry("beginning_balance","beginningBalance"), Map.entry("ending_balance","endingBalance"),
        Map.entry("employer.name","employerName"), Map.entry("employer.address","employerAddress"),
        Map.entry("employee_name","employeeName"), Map.entry("pay_period.start_date","startDate"),
        Map.entry("pay_period.end_date","endDate"), Map.entry("pay_period.pay_date","payDate"),
        Map.entry("pay_period.pay_frequency","payFrequency"), Map.entry("pay_period.gross_earnings","grossEarnings"),
        Map.entry("pay_period.gross_earnings_ytd","grossEarningsYtd"), Map.entry("pay_period.net_pay","netPay"));

    private byte[] merge(List<Path> files) throws Exception {
        if (files.size()==1) return Files.readAllBytes(files.get(0));
        var merger=new PDFMergerUtility();
        try (var combined=new PDDocument(); var out=new ByteArrayOutputStream()) {
            for (Path file:files) {
                try (var part=Loader.loadPDF(file.toFile())) {
                    merger.appendDocument(combined,part);
                }
            }
            combined.save(out);
            return out.toByteArray();
        }
    }
    private byte[] imagePdf(Path image) throws Exception {
        try (var doc=new PDDocument(); var out=new ByteArrayOutputStream()) {
            var img=ImageIO.read(image.toFile());
            if (img==null) throw new IOException("Unreadable fixture image");
            var page=new PDPage();
            doc.addPage(page);
            var picture=LosslessFactory.createFromImage(doc,img);
            try (var content=new PDPageContentStream(doc,page)) {
                content.drawImage(picture,0,0,page.getMediaBox().getWidth(),page.getMediaBox().getHeight());
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
    private HttpResponse<String> parse(byte[] pdf) throws Exception {
        String boundary="evaluation-multipart-boundary";
        var bytes=new ByteArrayOutputStream();
        bytes.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fixture.pdf\"\r\nContent-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        bytes.write(pdf);
        bytes.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        var req=HttpRequest.newBuilder(URI.create(base+"/api/v1/documents/parse"))
            .timeout(Duration.ofMinutes(12)).header("Content-Type","multipart/form-data; boundary="+boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(bytes.toByteArray())).build();
        return http.send(req,HttpResponse.BodyHandlers.ofString());
    }
    private void leaves(JsonNode n,String prefix,Map<String,JsonNode> out) {
        if (n.isObject()) n.fields().forEachRemaining(e -> leaves(e.getValue(),
            prefix.isEmpty()?e.getKey():prefix+"."+e.getKey(),out));
        else if (!n.isArray() && !n.isNull()) out.put(prefix,n);
    }
    private boolean equal(JsonNode expected,JsonNode actual) {
        if (actual.isNull() || actual.isMissingNode()) return false;
        if (expected.isNumber() && actual.isNumber())
            return expected.decimalValue().subtract(actual.decimalValue()).abs()
                .compareTo(new java.math.BigDecimal("0.01"))<=0;
        return expected.asText().strip().replaceAll("\\s+"," ").equalsIgnoreCase(
            actual.asText().strip().replaceAll("\\s+"," "));
    }
    private boolean exact(JsonNode expected,JsonNode actual) {
        if(actual.isNull() || actual.isMissingNode()) return false;
        if(expected.isNumber() && actual.isNumber()) return expected.decimalValue().compareTo(actual.decimalValue())==0;
        return expected.equals(actual);
    }
    private void countCollectionValues(JsonNode node,int[] counts) {
        if(node==null || node.isNull()) return;
        if(node.isObject() && node.has("status") && node.has("value")) {
            if(!node.path("value").isNull()) {
                counts[0]++;
                if(!node.path("evidence").path("sourceId").asText("").isBlank()
                    && !node.path("evidence").path("quote").asText("").isBlank()) counts[1]++;
            }
            return;
        }
        if(node.isObject()) node.elements().forEachRemaining(child -> countCollectionValues(child,counts));
        else if(node.isArray()) node.elements().forEachRemaining(child -> countCollectionValues(child,counts));
    }
    private JsonNode retainDiagnostic(JsonNode result,String fixture) throws Exception {
        String id=result.path("documentId").asText("");
        if(!id.matches("[0-9a-fA-F-]{36}")) return json.missingNode();
        Path source=Path.of(System.getenv().getOrDefault("PARSER_DIAGNOSTICS_DIR","diagnostics"),id+".json");
        if(!Files.isRegularFile(source)) return json.missingNode();
        Path dest=Path.of("target","evaluation-diagnostics");
        Files.createDirectories(dest);
        Files.copy(source,dest.resolve(fixture+".json"),StandardCopyOption.REPLACE_EXISTING);
        return json.readTree(source.toFile());
    }
    @Test void evaluateDevelopmentPack() throws Exception {
        int documents=0, completed=0, labeled=0, correct=0, missing=0, unsupportedEvidence=0,
            unevaluatedCollections=0,incompleteCollections=0,collectionValues=0,collectionEvidence=0;
        int badCases=0, badAccepted=0, badErrors=0, exactCorrect=0, incorrectExtracted=0;
        int classificationFailures=0, ocrFailures=0, semanticFailures=0, rejectedCandidateFields=0,
            retained=0, exactFalsePositives=0;
        List<Map<String,Object>> shouldFailResults=new ArrayList<>();
        List<String> regressionFailures=new ArrayList<>();
        Map<String,Integer> statuses=new TreeMap<>();
        Map<String,Integer> errors=new TreeMap<>(), fieldStatuses=new TreeMap<>(), actions=new TreeMap<>();
        Map<String,Integer> collectionStatuses=new TreeMap<>(), collectionRows=new TreeMap<>();
        List<Map<String,Object>> documentResults=new ArrayList<>();
        List<Path> labels;
        try (var files=Files.list(pack.resolve("labels"))) {
            labels=files.filter(p->p.toString().endsWith(".json")).sorted().toList();
        }
        assertFalse(labels.isEmpty(),"Development labels are required");
        for (Path label:labels) {
            JsonNode data=json.readTree(label.toFile());
            List<Path> pages=new ArrayList<>();
            for (JsonNode name:data.path("files")) {
                String stem=name.asText().replaceFirst("\\.[^.]+$","");
                Path page=pack.resolve("pdf").resolve(stem+".pdf");
                if (!Files.exists(page)) page=pack.resolve("pdf").resolve(stem+".png.pdf");
                pages.add(page);
            }
            var response=parse(merge(pages));
            documents++;
            statuses.merge(Integer.toString(response.statusCode()),1,Integer::sum);
            JsonNode result=json.readTree(response.body());
            if (response.statusCode()==200 && "COMPLETED".equals(result.path("processingStatus").asText())) {
                completed++;
                actions.merge(result.path("decision").path("action").asText("UNKNOWN"),1,Integer::sum);
            } else errors.merge(result.path("error").asText("HTTP_"+response.statusCode()),1,Integer::sum);
            JsonNode diagnostic=retainDiagnostic(result,data.path("id").asText());
            if(!diagnostic.isMissingNode()) retained++;
            var documentResult=new LinkedHashMap<String,Object>();
            String expectedType=data.path("doc_type").asText().toUpperCase(Locale.ROOT);
            String detectedType=result.path("documentType").asText("UNDETERMINED");
            documentResult.put("id",data.path("id").asText());
            documentResult.put("httpStatus",response.statusCode());
            documentResult.put("outcome",response.statusCode()==200 ?
                result.path("decision").path("action").asText("UNKNOWN") : result.path("error").asText("HTTP_ERROR"));
            documentResult.put("expectedType",expectedType);
            documentResult.put("detectedType",detectedType);
            documentResult.put("classificationCorrect",expectedType.equals(detectedType));
            if(!expectedType.equals(detectedType)) classificationFailures++;
            documentResult.put("diagnosticRetained",!diagnostic.isMissingNode());
            JsonNode collectionAssessment=diagnostic.path("collectionAssessment");
            String collectionStatus=collectionAssessment.path("status").asText("NOT_EVALUATED");
            collectionStatuses.merge(collectionStatus,1,Integer::sum);
            if(collectionStatus.equals("UNKNOWN") || collectionStatus.equals("NOT_EVALUATED")) unevaluatedCollections++;
            if(collectionStatus.equals("INCOMPLETE")) incompleteCollections++;
            JsonNode extracted=result.path("extractedDocument");
            var collectionCounts=new LinkedHashMap<String,Integer>();
            int[] evidenceCounts={0,0};
            for(String collection:List.of("transactions","otherEarnings","deductions","employerContributions")) {
                JsonNode entries=extracted.path(collection);
                int count=entries.isArray()?entries.size():0;
                collectionCounts.put(collection,count); collectionRows.merge(collection,count,Integer::sum);
                if(entries.isArray()) entries.forEach(entry -> countCollectionValues(entry,evidenceCounts));
            }
            collectionValues+=evidenceCounts[0]; collectionEvidence+=evidenceCounts[1];
            documentResult.put("collectionStatus",collectionStatus);
            documentResult.put("collectionCompletenessVerified",collectionAssessment.path("completenessVerified").asBoolean(false));
            documentResult.put("collectionCounts",collectionCounts);
            documentResult.put("collectionValuesWithEvidence",evidenceCounts[1]);
            documentResult.put("collectionNonNullValues",evidenceCounts[0]);
            var fieldResults=new LinkedHashMap<String,Object>();
            documentResult.put("fields",fieldResults);
            documentResults.add(documentResult);
            if(data.path("id").asText().equals("paystub_04")) {
                var expectedTax=new ArrayList<JsonNode>();
                var actualTax=new ArrayList<JsonNode>();
                for(JsonNode row:data.path("fields").path("deductions"))
                    if(row.path("type").asText().equals("state_tax")) expectedTax.add(row);
                for(JsonNode row:extracted.path("deductions"))
                    if(row.path("description").path("value").asText().equalsIgnoreCase("State Tax")) actualTax.add(row);
                if(expectedTax.size()!=1 || actualTax.size()!=1) regressionFailures.add("paystub_04 State Tax row count");
                else {
                    if(!exact(expectedTax.get(0).path("current_amount"),actualTax.get(0).path("amount").path("value")))
                        regressionFailures.add("paystub_04 State Tax current amount");
                    if(!exact(expectedTax.get(0).path("ytd_amount"),actualTax.get(0).path("yearToDateAmount").path("value")))
                        regressionFailures.add("paystub_04 State Tax YTD amount");
                }
            }
            Map<String,JsonNode> expected=new LinkedHashMap<>();
            leaves(data.path("fields"),"",expected);
            for (var entry:expected.entrySet()) {
                String field=paths.get(entry.getKey());
                if (field==null) continue;
                labeled++;
                JsonNode actual=result.path("extractedDocument").path(field);
                fieldStatuses.merge(actual.path("status").asText("NO_RESPONSE_FIELD"),1,Integer::sum);
                boolean isExact=exact(entry.getValue(),actual.path("value"));
                String fixture=data.path("id").asText();
                if(PAYSTUB_REGRESSIONS.getOrDefault(fixture,Set.of()).contains(entry.getKey())) {
                    if(!isExact) regressionFailures.add(fixture+" "+entry.getKey()+" differs from reference");
                    if(!"EXTRACTED".equals(actual.path("status").asText()))
                        regressionFailures.add(fixture+" "+entry.getKey()+" not extracted");
                    if(actual.path("evidence").path("sourceId").asText().isBlank())
                        regressionFailures.add(fixture+" "+entry.getKey()+" lacks source evidence");
                }

                if(isExact) exactCorrect++;
                if("EXTRACTED".equals(actual.path("status").asText()) && !isExact) exactFalsePositives++;
                if("EXTRACTED".equals(actual.path("status").asText()) && !equal(entry.getValue(),actual.path("value"))) incorrectExtracted++;
                JsonNode fieldDiagnostic=diagnostic.path("fields").path(field);
                if("OCR_UNCERTAIN".equals(fieldDiagnostic.path("reason").asText())) ocrFailures++;
                boolean semanticRejected=false;
                for(JsonNode candidate:fieldDiagnostic.path("candidates")) {
                    String reason=candidate.path("rejectionReason").asText("");
                    if(List.of("INVALID_FIELD_VALUE_FORMAT","NO_EXPLICIT_LABEL","NO_LAYOUT_LABEL",
                        "AMBIGUOUS_LAYOUT_LABEL","CONFLICTING_SUPPORTED_CANDIDATES").contains(reason)) semanticRejected=true;
                }
                boolean anySemanticReject=semanticRejected ||
                    "CONFLICTING_SUPPORTED_CANDIDATES".equals(fieldDiagnostic.path("reason").asText());
                if(anySemanticReject) rejectedCandidateFields++;
                // Count only fields that remain incorrect after all supported candidates are mapped.
                if(anySemanticReject && !isExact) semanticFailures++;
                fieldResults.put(field,Map.of("status",actual.path("status").asText("NO_RESPONSE_FIELD"),
                    "correct",equal(entry.getValue(),actual.path("value")),"exactMatch",isExact));
                if (!actual.path("value").isValueNode() || actual.path("value").isNull()) { missing++; continue; }
                if (actual.path("evidence").path("sourceId").asText().isBlank()
                    || actual.path("evidence").path("quote").asText().isBlank()) unsupportedEvidence++;
                if (equal(entry.getValue(),actual.path("value"))) correct++;
            }
        }
        for (String name:List.of("blank_page.png","not_financial_letter.png","blurred_paystub.png")) {
            var response=parse(imagePdf(pack.resolve("should_fail").resolve(name)));
            badCases++;
            JsonNode badResult=json.readTree(response.body());
            retainDiagnostic(badResult,name.replace(".png",""));
            shouldFailResults.add(Map.of("id",name,"httpStatus",response.statusCode(),
                "outcome",badResult.path("error").asText(badResult.path("decision").path("action").asText("UNKNOWN"))));
            if (response.statusCode()!=200) { badErrors++; continue; }
            JsonNode result=json.readTree(response.body());
            if ("ACCEPT".equals(result.path("decision").path("action").asText())) badAccepted++;
        }
        var report=new LinkedHashMap<String,Object>();
        report.put("scope","DEVELOPMENT_SCALAR_FIELDS_AND_COLLECTION_DIAGNOSTICS");
        report.put("documents",documents); report.put("completed",completed); report.put("httpStatuses",statuses);
        report.put("processingErrors",errors); report.put("fieldStatuses",fieldStatuses);
        report.put("decisions",actions); report.put("documentResults",documentResults);
        report.put("correctClassifications",documentResults.stream()
            .filter(d -> Boolean.TRUE.equals(d.get("classificationCorrect"))).count());
        report.put("labeledMappedFields",labeled); report.put("correctFields",correct);
        report.put("fieldAccuracy",labeled==0?null:(double)correct/labeled);
        report.put("exactFalsePositiveFields",exactFalsePositives);
        report.put("exactFalseNegativeFields",labeled-exactCorrect);
        report.put("exactMatchFields",exactCorrect);
        report.put("exactMatchAccuracy",labeled==0?null:(double)exactCorrect/labeled);
        report.put("incorrectExtractedValues",incorrectExtracted);
        report.put("classificationFailures",classificationFailures);
        report.put("ocrRelatedFieldFailures",retained==documents?ocrFailures:"PARTIAL_DIAGNOSTICS");
        report.put("semanticAssociationFieldFailures",retained==documents?semanticFailures:"PARTIAL_DIAGNOSTICS");
        report.put("fieldsWithRejectedSemanticCandidates",retained==documents?rejectedCandidateFields:"PARTIAL_DIAGNOSTICS");
        report.put("semanticFailureDefinition","Label or value association was rejected and no exact ground-truth value was mapped");
        report.put("semanticCandidateDefinition","At least one candidate was rejected for semantic association, regardless of final field outcome");
        report.put("developmentDiagnosticsRetained",retained);
        report.put("shouldFailResults",shouldFailResults);
        report.put("regressionFailures",regressionFailures);
        report.put("missingFields",missing); report.put("valuesWithoutEvidenceReferences",unsupportedEvidence);
        report.put("collectionStatuses",collectionStatuses);
        report.put("collectionRecordCounts",collectionRows);
        report.put("collectionNonNullValues",collectionValues);
        report.put("collectionNonNullValuesWithSourceEvidence",collectionEvidence);
        report.put("documentsWithUnevaluatedCollections",unevaluatedCollections);
        report.put("documentsWithIncompleteCollections",incompleteCollections);
        report.put("shouldFailDocuments",badCases); report.put("shouldFailAccepted",badAccepted);
        report.put("shouldFailHttpErrors",badErrors); report.put("heldOut","PENDING");
        report.put("evidenceVerification","Service checks explicit labels and local numeric references; evaluation compares labels independently");
        report.put("exactMatchPolicy","Exact strings and numeric equality without tolerance; original fieldAccuracy policy retained");
        Files.createDirectories(Path.of("target"));
        json.writerWithDefaultPrettyPrinter().writeValue(Path.of("target","evaluation-report.json").toFile(),report);
        assertEquals(documents,completed,"Some development documents did not complete; inspect the report and API logs");
        assertEquals(0,badAccepted,"A should-fail document was accepted");
        assertTrue(regressionFailures.isEmpty(),regressionFailures.toString());
    }
    @Test void preservedAmbiguityAndHistoricalDateProbes() throws Exception {
        Path evidence=Path.of("docs/evaluations/phase-1.22/evidence");
        var ambiguous=parse(Files.readAllBytes(evidence.resolve("ambiguous_employer.pdf")));
        assertEquals(200,ambiguous.statusCode());
        JsonNode employer=json.readTree(ambiguous.body()).path("extractedDocument").path("employerName");
        assertTrue(employer.path("value").isNull() || employer.path("value").isMissingNode(),
            "Unlabeled competing organization blocks must be withheld");
        var historical=parse(Files.readAllBytes(evidence.resolve("historical_date.pdf")));
        assertEquals(200,historical.statusCode());
        JsonNode date=json.readTree(historical.body()).path("extractedDocument").path("payDate");
        assertEquals("2026-04-06",date.path("value").asText());
        assertEquals("EXTRACTED",date.path("status").asText());
    }
}
