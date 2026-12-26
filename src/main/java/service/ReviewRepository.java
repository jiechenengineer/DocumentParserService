package service;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** A transaction owns the revision check and its associated event append. */
interface ReviewRepository {
    interface Session {
        /** Returns the ordered event history locked for this transaction. */
        List<JsonNode> history();
        /** Appends an event and advances the owning document revision atomically. */
        void append(JsonNode event);
    }
    /** Runs the callback under one document-scoped transaction and returns only after commit. */
    <T> T transaction(UUID document, Function<Session,T> operation);
}
