/*
 * Copyright 2026 The Tamra Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.tamra.store.postgres;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.store.ChainHead;
import dev.tamra.store.LedgerException;
import dev.tamra.store.LedgerStore;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;

/**
 * PostgreSQL-backed {@link LedgerStore} using plain JDBC (no Spring, no connection pool of
 * its own — bring your own {@link DataSource}).
 *
 * <p><b>Sequence safety.</b> Every append opens a transaction and takes a {@code SELECT …
 * FOR UPDATE} lock on the single {@code chain_heads} row before computing the next sequence
 * number and linkage. Concurrent writers therefore serialize on that row, so the chain can
 * never fork or gap; the {@code sequence_number} primary key is a second line of defence.
 */
public final class PostgresLedgerStore implements LedgerStore {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, String>> STRING_MAP = new TypeReference<>() {};

    private static final String LOCK_HEAD =
            "SELECT head_sequence, head_hash FROM chain_heads WHERE id = 1 FOR UPDATE";
    private static final String UPDATE_HEAD =
            "UPDATE chain_heads SET head_sequence = ?, head_hash = ?, updated_at = now() WHERE id = 1";
    private static final String INSERT_EVENT =
            "INSERT INTO evidence_events (sequence_number, schema_version, previous_hash, content_hash, "
                    + "event_type, event_timestamp, actor, session_id, trace_id, payload_hash, attributes) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)";
    private static final String READ_RANGE =
            "SELECT sequence_number, schema_version, previous_hash, content_hash, event_type, "
                    + "event_timestamp, actor, session_id, trace_id, payload_hash, attributes "
                    + "FROM evidence_events WHERE sequence_number BETWEEN ? AND ? ORDER BY sequence_number";
    private static final String READ_TIME_RANGE =
            "SELECT sequence_number, schema_version, previous_hash, content_hash, event_type, "
                    + "event_timestamp, actor, session_id, trace_id, payload_hash, attributes "
                    + "FROM evidence_events "
                    // Compare as real timestamps, not lexicographically: ISO-8601 strings of mixed
                    // fractional-second precision do NOT sort chronologically as text.
                    + "WHERE event_timestamp::timestamptz BETWEEN ?::timestamptz AND ?::timestamptz "
                    + "ORDER BY sequence_number";
    private static final String READ_HEAD =
            "SELECT head_sequence, head_hash FROM chain_heads WHERE id = 1";

    private final DataSource dataSource;

    public PostgresLedgerStore(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public SealedEvent append(EvidenceEvent event) {
        return appendBatch(List.of(event)).get(0);
    }

    @Override
    public List<SealedEvent> appendBatch(List<EvidenceEvent> events) {
        if (events.isEmpty()) {
            return List.of();
        }
        try (Connection connection = dataSource.getConnection()) {
            int previousIsolation = connection.getTransactionIsolation();
            connection.setAutoCommit(false);
            // The no-fork guarantee relies on READ COMMITTED semantics (a blocked FOR UPDATE
            // re-reads the latest committed head). Pin it so a pool defaulting to a stricter
            // level can't turn concurrent appends into serialization failures.
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            try {
                ChainHead head = lockHead(connection);
                long sequence = head.sequence();
                String previousHash = head.hash();

                List<SealedEvent> sealedEvents = new ArrayList<>(events.size());
                try (PreparedStatement insert = connection.prepareStatement(INSERT_EVENT)) {
                    for (EvidenceEvent draft : events) {
                        sequence += 1;
                        SealedEvent sealed = HashChain.seal(draft, sequence, previousHash);
                        bindInsert(insert, sealed);
                        insert.addBatch();
                        previousHash = sealed.contentHash();
                        sealedEvents.add(sealed);
                    }
                    insert.executeBatch();
                }
                updateHead(connection, sequence, previousHash);

                connection.commit();
                return sealedEvents;
            } catch (SQLException | RuntimeException e) {
                quietlyRollback(connection);
                throw e;
            } finally {
                // Reset quietly so a failure here can never abandon an already-committed result.
                quietlyReset(connection, previousIsolation);
            }
        } catch (SQLException e) {
            throw new LedgerException("failed to append " + events.size() + " event(s)", e);
        }
    }

    @Override
    public List<SealedEvent> readRange(long fromInclusive, long toInclusive) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(READ_RANGE)) {
            statement.setLong(1, fromInclusive);
            statement.setLong(2, toInclusive);
            try (ResultSet rs = statement.executeQuery()) {
                List<SealedEvent> events = new ArrayList<>();
                while (rs.next()) {
                    events.add(readSealed(rs));
                }
                return events;
            }
        } catch (SQLException e) {
            throw new LedgerException("failed to read range [" + fromInclusive + ", " + toInclusive + "]", e);
        }
    }

    @Override
    public List<SealedEvent> readByTimeRange(String fromInclusive, String toInclusive) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(READ_TIME_RANGE)) {
            statement.setString(1, fromInclusive);
            statement.setString(2, toInclusive);
            try (ResultSet rs = statement.executeQuery()) {
                List<SealedEvent> events = new ArrayList<>();
                while (rs.next()) {
                    events.add(readSealed(rs));
                }
                return events;
            }
        } catch (SQLException e) {
            throw new LedgerException("failed to read time range [" + fromInclusive + ", " + toInclusive + "]", e);
        }
    }

    @Override
    public ChainHead head() {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(READ_HEAD);
             ResultSet rs = statement.executeQuery()) {
            if (!rs.next()) {
                throw new LedgerException("chain_heads row is missing; run migrations", null);
            }
            return new ChainHead(rs.getLong(1), rs.getString(2).trim());
        } catch (SQLException e) {
            throw new LedgerException("failed to read chain head", e);
        }
    }

    private static ChainHead lockHead(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(LOCK_HEAD);
             ResultSet rs = statement.executeQuery()) {
            if (!rs.next()) {
                throw new LedgerException("chain_heads row is missing; run migrations", null);
            }
            return new ChainHead(rs.getLong(1), rs.getString(2).trim());
        }
    }

    private static void bindInsert(PreparedStatement statement, SealedEvent sealed) throws SQLException {
        EvidenceEvent e = sealed.event();
        statement.setLong(1, e.sequenceNumber());
        statement.setString(2, e.schemaVersion());
        statement.setString(3, e.previousHash());
        statement.setString(4, sealed.contentHash());
        statement.setString(5, e.eventType().name());
        statement.setString(6, e.timestamp());
        statement.setString(7, e.actor());
        statement.setString(8, e.sessionId());
        statement.setString(9, e.traceId());
        statement.setString(10, e.payloadHash());
        statement.setString(11, toJson(e.attributes()));
    }

    private static void updateHead(Connection connection, long sequence, String hash) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(UPDATE_HEAD)) {
            statement.setLong(1, sequence);
            statement.setString(2, hash);
            statement.executeUpdate();
        }
    }

    private static void quietlyRollback(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // preserve the original failure; a failed rollback must not mask it
        }
    }

    private static void quietlyReset(Connection connection, int previousIsolation) {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignored) {
            // connection is being returned/closed anyway
        }
        try {
            connection.setTransactionIsolation(previousIsolation);
        } catch (SQLException ignored) {
            // best effort for pooled connections
        }
    }

    private static SealedEvent readSealed(ResultSet rs) throws SQLException {
        EvidenceEvent event = new EvidenceEvent(
                rs.getString("schema_version"),
                rs.getLong("sequence_number"),
                rs.getString("previous_hash").trim(),
                EventType.valueOf(rs.getString("event_type")),
                rs.getString("event_timestamp"),
                rs.getString("actor"),
                rs.getString("session_id"),
                rs.getString("trace_id"),
                rs.getString("payload_hash"),
                fromJson(rs.getString("attributes")));
        return new SealedEvent(event, rs.getString("content_hash").trim());
    }

    private static String toJson(Map<String, String> attributes) {
        try {
            return MAPPER.writeValueAsString(attributes);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new LedgerException("failed to serialize attributes", e);
        }
    }

    private static Map<String, String> fromJson(String json) {
        try {
            return MAPPER.readValue(json, STRING_MAP);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new LedgerException("failed to parse stored attributes", e);
        }
    }
}
