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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.core.crypto.SignedCheckpoint;
import dev.tamra.core.model.EventType;
import dev.tamra.store.CheckpointStore;
import dev.tamra.store.LedgerStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class TamraCaptureIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static Path keystore;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws IOException {
        keystore = Files.createTempDirectory("tamra-keystore");
        Files.writeString(keystore.resolve("ed25519-private.pem"), Ed25519Signer.generate().privateKeyPem());

        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("tamra.keystore.path", () -> keystore.toString());
        registry.add("tamra.checkpoint.interval", () -> "500ms");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {
    }

    @Autowired
    HumanApprovalRecorder recorder;
    @Autowired
    AsyncLedgerWriter writer;
    @Autowired
    LedgerStore ledgerStore;
    @Autowired
    CheckpointStore checkpointStore;
    @Autowired
    LedgerCheckpointer checkpointer;

    @Test
    void humanApprovalEventIsSealedAndChains() {
        recorder.record("sess-1", "alice@corp", "APPROVED", "delete customer 42");
        writer.flush();

        long head = ledgerStore.head().sequence();
        assertTrue(head >= 0, "an event should have been sealed");
        List<SealedEvent> events = ledgerStore.readRange(0, head);
        assertTrue(events.stream().anyMatch(e -> e.event().eventType() == EventType.HUMAN_APPROVAL));
        assertTrue(HashChain.verifyChain(events).valid());
    }

    @Test
    void checkpointerSignsStoresAndVerifies() {
        recorder.record("sess-2", "bob@corp", "REJECTED", "wire $1M");
        SignedCheckpoint signed = checkpointer.checkpoint();

        assertNotNull(signed, "a non-empty ledger should produce a checkpoint");
        assertTrue(signed.verify());

        Optional<SignedCheckpoint> latest = checkpointStore.latest();
        assertTrue(latest.isPresent());
        assertTrue(latest.get().verify());
        assertEquals(ledgerStore.head().sequence(), latest.get().checkpoint().chainHeadSequence());
    }

    @Test
    void scheduledCheckpointsAppearOnInterval() throws InterruptedException {
        recorder.record("sess-3", "carol@corp", "APPROVED", "ship release");
        writer.flush();

        long before = checkpointStore.count();
        Thread.sleep(1_500); // interval is 500ms, so several checkpoints should fire
        assertTrue(checkpointStore.count() > before, "scheduled checkpoints should accumulate");
    }
}
