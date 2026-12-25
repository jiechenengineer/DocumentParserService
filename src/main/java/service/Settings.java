package service;
import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.List;
@ConfigurationProperties("parser")
public record Settings(String doclingUrl, String modelUrl, String model,
                       int maxPages, int concurrency, int waiting, int doclingTimeout,
                       int modelTimeout, int deadline, double minScore, double minCoverage,
                       double criticalScore, double groundingMin, java.math.BigDecimal tolerance,
                       List<Integer> weights) {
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
