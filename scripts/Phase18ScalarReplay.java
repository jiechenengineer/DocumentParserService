package service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import java.nio.file.*;
import java.util.*;
import static service.Domain.*;

/** Recheck saved proposals with saved OCR assessments. No model calls are made. */
public class Phase18ScalarReplay {
    public static void main(String[] args) throws Exception {
        var json=new ObjectMapper().findAndRegisterModules();
        var results=new LinkedHashMap<String,Object>();
        for(Path file:Files.list(Path.of(args[0])).filter(p->p.toString().endsWith(".json")).sorted().toList()) {
            var snapshot=json.readTree(file.toFile());
            var elements=json.convertValue(snapshot.get("sourceElements"),new TypeReference<List<Element>>() {});
            if(elements==null) { results.put(file.getFileName().toString().replace(".json",""),Map.of()); continue; }
            var rawProposals=snapshot.path("modelReply").path("proposals");
            List<Proposal> proposals=rawProposals.isArray()?
                json.convertValue(rawProposals,new TypeReference<List<Proposal>>() {}):List.of();
            NumericVerifier.Check check=(path,raw,normalized,element)-> {
                for(JsonNode candidate:snapshot.path("fields").path(path).path("candidates")) {
                    if(element.id().equals(candidate.path("sourceId").asText()) && raw.equals(candidate.path("rawValue").asText())
                        && candidate.hasNonNull("ocr"))
                        return json.convertValue(candidate.get("ocr"),OcrAssessment.class);
                }
                return NumericVerifier.unavailable().verify(path,raw,normalized,element);
            };
            var source=new Source(1,elements); var grounding=new Grounding(check);
            var completed=grounding.complete(Type.PAYSTUB,proposals,source);
            var fields=new LinkedHashMap<String,Object>();
            for(String field:List.of("grossEarnings","grossEarningsYtd","netPay","netPayYtd")) {
                var value=grounding.money(field,completed,source);
                var record=new LinkedHashMap<String,Object>(); record.put("status",value.status()); record.put("value",value.value());
                fields.put(field,record);
            }
            results.put(file.getFileName().toString().replace(".json",""),fields);
        }
        json.writeValue(Path.of(args[1]).toFile(),results);
    }
}
