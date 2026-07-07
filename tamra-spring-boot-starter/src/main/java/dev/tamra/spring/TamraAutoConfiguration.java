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
package dev.tamra.spring;

import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.store.CheckpointStore;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.PostgresCheckpointStore;
import dev.tamra.store.postgres.PostgresLedgerStore;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Activates Tamra capture as soon as the starter is on the classpath and the application has a
 * {@link DataSource}. Wires the signing key, the append-only store, the async writer, the human
 * approval API, and the scheduled checkpointer — no application code changes required.
 *
 * <p>Tamra ships its schema as Flyway migrations under {@code classpath:db/migration}; in a
 * Spring app they are applied by Spring Boot's own Flyway (hence {@code after} it), so this
 * configuration does not migrate again. The Spring AI advisor is added separately.
 */
@AutoConfiguration(after = {DataSourceAutoConfiguration.class, FlywayAutoConfiguration.class})
@ConditionalOnBean(DataSource.class)
@EnableConfigurationProperties(TamraProperties.class)
public class TamraAutoConfiguration {

    private static final String PRIVATE_KEY_FILE = "ed25519-private.pem";

    /**
     * Loads the Ed25519 signing key from the keystore. Fails fast if it is missing (CLAUDE.md
     * invariant 7) — keys are never auto-generated.
     */
    @Bean
    @ConditionalOnMissingBean
    public Ed25519Signer tamraSigner(TamraProperties properties) {
        Path privateKey = Path.of(properties.getKeystore().getPath(), PRIVATE_KEY_FILE);
        if (!Files.isRegularFile(privateKey)) {
            throw new IllegalStateException(
                    "No Tamra signing key at " + privateKey + ". Generate one with: tamra keygen --keystore "
                            + properties.getKeystore().getPath());
        }
        try {
            return Ed25519Signer.fromPrivateKeyPem(Files.readString(privateKey));
        } catch (IOException e) {
            throw new UncheckedIOException("failed to read Tamra signing key at " + privateKey, e);
        }
    }

    @Bean
    @ConditionalOnMissingBean
    public LedgerStore tamraLedgerStore(DataSource dataSource) {
        // Schema is applied by Spring Boot's Flyway from classpath:db/migration.
        return new PostgresLedgerStore(dataSource);
    }

    @Bean
    @ConditionalOnMissingBean
    public CheckpointStore tamraCheckpointStore(DataSource dataSource) {
        return new PostgresCheckpointStore(dataSource);
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public AsyncLedgerWriter tamraLedgerWriter(LedgerStore ledgerStore, TamraProperties properties) {
        TamraProperties.Async async = properties.getAsync();
        return new AsyncLedgerWriter(ledgerStore, async.getQueueSize(),
                Path.of(async.getDeadLetterPath()), async.getMaxRetry().toMillis());
    }

    @Bean
    @ConditionalOnMissingBean
    public HumanApprovalRecorder humanApprovalRecorder(AsyncLedgerWriter writer, TamraProperties properties) {
        return new HumanApprovalRecorder(writer, properties);
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public LedgerCheckpointer tamraLedgerCheckpointer(LedgerStore ledgerStore, CheckpointStore checkpointStore,
            Ed25519Signer signer, AsyncLedgerWriter writer, TamraProperties properties) {
        return new LedgerCheckpointer(ledgerStore, checkpointStore, signer, writer,
                properties.getCheckpoint().getInterval());
    }
}
