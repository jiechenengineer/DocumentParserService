package service;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.sql.*;
import java.util.*;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

/** PostgreSQL serializes each document's review transitions on its head row. */
@Repository
final class JdbcReviewRepository implements ReviewRepository {
    /** Database connection settings injected from parser review configuration. */
    private final String url,user,password;
    /** JSON codec used to persist and restore event payloads. */
    private final ObjectMapper json;
    /** Source of legacy file-based review events during one-time migration. */
    private final DiagnosticStore store;
    /** Guards one-time creation of the review schema in this application instance. */
    private volatile boolean initialized;
    JdbcReviewRepository(ObjectMapper json,DiagnosticStore store,
            @Value("${parser.review-jdbc-url}") String url,
            @Value("${parser.review-jdbc-user}") String user,
            @Value("${parser.review-jdbc-password}") String password) {
        this.json=json; this.store=store; this.url=url; this.user=user; this.password=password;
    }
    private Connection connect() throws SQLException { return DriverManager.getConnection(url,user,password); }
    private void initialize() throws SQLException {
        if(initialized) return;
        try(Connection c=connect()) {
            c.setAutoCommit(false);
            try(Statement s=c.createStatement()) {
                // Serialize schema creation across application processes.
                s.execute("SELECT pg_advisory_xact_lock(713230123)");
                s.execute("""
                    CREATE TABLE IF NOT EXISTS review_head (
                      document_id UUID PRIMARY KEY, revision INTEGER NOT NULL CHECK (revision >= 0))
                    """);
                s.execute("""
                    CREATE TABLE IF NOT EXISTS review_event (
                      document_id UUID NOT NULL REFERENCES review_head(document_id),
                      revision INTEGER NOT NULL CHECK (revision > 0),
                      submission_id UUID, payload TEXT NOT NULL,
                      PRIMARY KEY(document_id,revision), UNIQUE(document_id,submission_id))
                    """);
                c.commit();
            } catch(SQLException e) { c.rollback(); throw e; }
        }
        initialized=true;
    }
    private static ResponseStatusException failure(Exception e) {
        return new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Review persistence failed",e);
    }
    private void insert(Connection c,UUID id,int revision,JsonNode event) throws SQLException {
        String submission=event.path("submissionId").asText("");
        try(PreparedStatement s=c.prepareStatement(
            "INSERT INTO review_event(document_id,revision,submission_id,payload) VALUES (?,?,?,?)")) {
            s.setObject(1,id); s.setInt(2,revision);
            if(submission.isEmpty()) s.setNull(3,Types.OTHER);
            else s.setObject(3,UUID.fromString(submission));
            s.setString(4,event.toString()); s.executeUpdate();
        }
    }
    private void advance(Connection c,UUID id,int previous,int next) throws SQLException {
        try(PreparedStatement s=c.prepareStatement(
            "UPDATE review_head SET revision=? WHERE document_id=? AND revision=?")) {
            s.setInt(1,next); s.setObject(2,id); s.setInt(3,previous);
            if(s.executeUpdate()!=1) throw new SQLException("Review revision changed");
        }
    }
    /** Locks one document revision, applies the operation, and commits its event append atomically. */
    @Override public <T> T transaction(UUID id,Function<Session,T> operation) {
        try {
            initialize();
            try(Connection c=connect()) {
                c.setAutoCommit(false);
                c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
                try {
                    boolean created;
                    try(PreparedStatement s=c.prepareStatement(
                        "INSERT INTO review_head(document_id,revision) VALUES (?,0) ON CONFLICT DO NOTHING")) {
                        s.setObject(1,id); created=s.executeUpdate()==1;
                    }
                    int revision;
                    try(PreparedStatement s=c.prepareStatement(
                        "SELECT revision FROM review_head WHERE document_id=? FOR UPDATE")) {
                        s.setObject(1,id);
                        try(ResultSet r=s.executeQuery()) { if(!r.next()) throw new SQLException("Missing review head"); revision=r.getInt(1); }
                    }
                    if(created) {
                        // Existing file histories are imported once under the same row lock.
                        var legacy=ReviewHistory.readLegacy(store.directory(),id,json);
                        for(JsonNode event:legacy) insert(c,id,++revision,event);
                        if(revision>0) advance(c,id,0,revision);
                    }
                    var history=new ArrayList<JsonNode>();
                    try(PreparedStatement s=c.prepareStatement(
                        "SELECT revision,payload FROM review_event WHERE document_id=? ORDER BY revision")) {
                        s.setObject(1,id);
                        try(ResultSet r=s.executeQuery()) {
                            while(r.next()) {
                                if(r.getInt(1)!=history.size()+1) throw new SQLException("Review history gap");
                                history.add(json.readTree(r.getString(2)));
                            }
                        }
                    }
                    if(history.size()!=revision) throw new SQLException("Review head and events disagree");
                    final int start=revision;
                    Session session=new Session() {
                        public List<JsonNode> history() { return List.copyOf(history); }
                        public void append(JsonNode event) {
                            try {
                                int previous=history.size();
                                if(previous!=start || event.path("revision").asInt()!=previous+1)
                                    throw new SQLException("Invalid review append");
                                insert(c,id,previous+1,event); advance(c,id,previous,previous+1); history.add(event);
                            } catch(SQLException e) { throw failure(e); }
                        }
                    };
                    T result=operation.apply(session);
                    c.commit(); // No successful acknowledgment escapes before commit.
                    return result;
                } catch(SQLException | IOException | RuntimeException e) {
                    try { c.rollback(); } catch(SQLException rollback) { e.addSuppressed(rollback); }
                    throw e;
                }
            }
        } catch(SQLException | IOException e) { throw failure(e); }
    }
}
