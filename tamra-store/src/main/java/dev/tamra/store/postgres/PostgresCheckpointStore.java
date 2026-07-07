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

import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.model.Checkpoint;
import dev.tamra.store.CheckpointStore;
import dev.tamra.store.LedgerException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import javax.sql.DataSource;

/** PostgreSQL-backed {@link CheckpointStore} (plain JDBC, no Spring). */
public final class PostgresCheckpointStore implements CheckpointStore {

    private static final String INSERT =
            "INSERT INTO checkpoints (schema_version, chain_head_sequence, chain_head_hash, "
                    + "checkpoint_timestamp, signature_algorithm, signature_base64, public_key_pem) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String LATEST =
            "SELECT schema_version, chain_head_sequence, chain_head_hash, checkpoint_timestamp, "
                    + "signature_algorithm, signature_base64, public_key_pem "
                    + "FROM checkpoints ORDER BY chain_head_sequence DESC, id DESC LIMIT 1";
    private static final String COUNT = "SELECT count(*) FROM checkpoints";

    private final DataSource dataSource;

    public PostgresCheckpointStore(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void save(SignedCheckpoint checkpoint) {
        Checkpoint c = checkpoint.checkpoint();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, c.schemaVersion());
            statement.setLong(2, c.chainHeadSequence());
            statement.setString(3, c.chainHeadHash());
            statement.setString(4, c.timestamp());
            statement.setString(5, checkpoint.signatureAlgorithm());
            statement.setString(6, checkpoint.signatureBase64());
            statement.setString(7, checkpoint.publicKeyPem());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LedgerException("failed to save checkpoint", e);
        }
    }

    @Override
    public Optional<SignedCheckpoint> latest() {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(LATEST);
             ResultSet rs = statement.executeQuery()) {
            if (!rs.next()) {
                return Optional.empty();
            }
            Checkpoint checkpoint = new Checkpoint(
                    rs.getString("schema_version"),
                    rs.getLong("chain_head_sequence"),
                    rs.getString("chain_head_hash").trim(),
                    rs.getString("checkpoint_timestamp"));
            return Optional.of(new SignedCheckpoint(
                    checkpoint,
                    rs.getString("signature_algorithm"),
                    rs.getString("signature_base64"),
                    rs.getString("public_key_pem")));
        } catch (SQLException e) {
            throw new LedgerException("failed to read latest checkpoint", e);
        }
    }

    @Override
    public long count() {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(COUNT);
             ResultSet rs = statement.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new LedgerException("failed to count checkpoints", e);
        }
    }
}
