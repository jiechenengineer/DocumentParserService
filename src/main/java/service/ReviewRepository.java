package service;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** A transaction owns the revision check and its associated event append. */
interface ReviewRepository {
    interface Session {
        List<JsonNode> history();
        void append(JsonNode event);
    }
    <T> T transaction(UUID document, Function<Session,T> operation);
}
