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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.store.CheckpointStore;
import dev.tamra.store.LedgerStore;
import dev.tamra.store.postgres.PostgresCheckpointStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class TamraLifecycleTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {
    }

    private SpringApplicationBuilder appWith(Path keystore, String interval) {
        return new SpringApplicationBuilder(TestApp.class)
                .web(WebApplicationType.NONE)
                .properties(
                        "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "spring.datasource.username=" + POSTGRES.getUsername(),
                        "spring.datasource.password=" + POSTGRES.getPassword(),
                        "tamra.keystore.path=" + keystore,
                        "tamra.checkpoint.interval=" + interval);
    }

    private static Path keystoreWithKey() throws IOException {
        Path dir = Files.createTempDirectory("tamra-keystore");
        Files.writeString(dir.resolve("ed25519-private.pem"), Ed25519Signer.generate().privateKeyPem());
        return dir;
    }

    @Test
    void gracefulShutdownWritesAFinalCheckpoint() throws IOException {
        // Long interval so no *scheduled* checkpoint fires — the only one is written on shutdown.
        ConfigurableApplicationContext context = appWith(keystoreWithKey(), "1h").run();
        context.getBean(HumanApprovalRecorder.class).record("sess-x", "dana@corp", "APPROVED", "release funds");
        context.getBean(AsyncLedgerWriter.class).flush();
        long headSequence = context.getBean(LedgerStore.class).head().sequence();
        assertEquals(0L, context.getBean(CheckpointStore.class).count(), "no scheduled checkpoint yet");

        context.close(); // triggers the shutdown checkpoint

        CheckpointStore fresh = new PostgresCheckpointStore(freshDataSource());
        assertEquals(1L, fresh.count(), "shutdown must write exactly one checkpoint");
        assertEquals(headSequence, fresh.latest().orElseThrow().checkpoint().chainHeadSequence());
        assertTrue(fresh.latest().orElseThrow().verify());
    }

    @Test
    void missingSigningKeyFailsFastWithKeygenHint() throws IOException {
        Path emptyKeystore = Files.createTempDirectory("tamra-empty-keystore");

        Exception failure = assertThrows(Exception.class, () -> appWith(emptyKeystore, "1h").run().close());

        assertTrue(flatten(failure).contains("tamra keygen"),
                "startup should fail fast pointing to `tamra keygen`");
    }

    private static DataSource freshDataSource() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(POSTGRES.getJdbcUrl());
        ds.setUser(POSTGRES.getUsername());
        ds.setPassword(POSTGRES.getPassword());
        return ds;
    }

    private static String flatten(Throwable t) {
        StringBuilder sb = new StringBuilder();
        for (Throwable cause = t; cause != null && cause != cause.getCause(); cause = cause.getCause()) {
            sb.append(cause.getMessage()).append('\n');
        }
        return sb.toString();
    }
}
