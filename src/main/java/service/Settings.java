package service;
import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.List;
/** Typed application configuration, validated at startup before parsing begins. */
@ConfigurationProperties("parser")
public record Settings(String doclingUrl, String modelUrl, String model,
                       int maxPages, int concurrency, int waiting, int doclingTimeout,
                       int modelTimeout, int deadline, double minScore, double minCoverage,
                       double criticalScore, double groundingMin, java.math.BigDecimal tolerance,
                       List<Integer> weights) {
    /**
     * @param doclingUrl Docling HTTP base URL.
     * @param modelUrl Ollama HTTP base URL.
     * @param model Ollama model name.
     * @param maxPages maximum accepted PDF page count.
     * @param concurrency maximum active document-processing requests.
     * @param waiting maximum requests admitted while processing slots are occupied.
     * @param doclingTimeout Docling connect/read timeout in seconds.
     * @param modelTimeout Ollama connect/read timeout in seconds.
     * @param deadline maximum wait for an active processing slot, in seconds.
     * @param minScore legacy configured overall-score threshold; the current partial policy does not auto-accept.
     * @param minCoverage legacy configured coverage threshold; the current partial policy does not auto-accept.
     * @param criticalScore legacy configured critical-field threshold; not applied by the current partial policy.
     * @param groundingMin legacy configured grounding threshold; not applied as an acceptance gate currently.
     * @param tolerance monetary reconciliation tolerance.
     * @param weights six configured weights ordered as source quality, evidence grounding,
     *                extraction confidence, document validity, ambiguity resolution, and
     *                cross-field consistency; the values must total 100.
     */
    public Settings {
        if (concurrency < 1 || waiting < 0 || weights.size() != 6 ||
            weights.stream().anyMatch(w -> w < 0) || weights.stream().mapToInt(Integer::intValue).sum() != 100)
        {
            var failure = new IllegalArgumentException("Invalid parser configuration");
            FailureLog.error("INVALID_PARSER_CONFIGURATION", failure);
            throw failure;
        }
    }
}
