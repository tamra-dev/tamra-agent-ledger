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
package com.example.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.model.EventType;
import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.spring.AsyncLedgerWriter;
import dev.tamra.store.LedgerStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AgentIntegrationTest {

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
        registry.add("tamra.checkpoint.interval", () -> "1h");
    }

    @Autowired
    TestRestTemplate http;
    @Autowired
    LedgerStore ledgerStore;
    @Autowired
    AsyncLedgerWriter writer;
    @Autowired
    ChatModel chatModel;
    @Autowired
    AgentTools tools;
    @Autowired
    List<Advisor> advisors;

    @Test
    void producesAVerifiableLedgerByAddingOneDependency() {
        assertEquals(200, http.postForEntity("/chat?message=what-is-2-plus-2", null, String.class)
                .getStatusCode().value());
        assertEquals(200, http.postForEntity("/approve?subject=refund-order-42&decision=APPROVED", null, String.class)
                .getStatusCode().value());

        writer.flush();
        List<SealedEvent> events = ledgerStore.readRange(0, ledgerStore.head().sequence());

        Set<EventType> types = events.stream().map(e -> e.event().eventType()).collect(Collectors.toSet());
        assertTrue(types.contains(EventType.LLM_CALL), "LLM_CALL captured automatically");
        assertTrue(types.contains(EventType.TOOL_CALL), "TOOL_CALL captured automatically");
        assertTrue(types.contains(EventType.HUMAN_APPROVAL), "HUMAN_APPROVAL recorded via the API");
        assertTrue(HashChain.verifyChain(events).valid(), "the produced chain must verify");
    }

    @Test
    @Timeout(120)
    void captureOverheadPerCallIsSmall() {
        ChatClient captured = ChatClient.builder(chatModel).defaultAdvisors(advisors).defaultTools(tools).build();
        ChatClient baseline = ChatClient.builder(chatModel).defaultTools(tools).build();

        warmUp(captured);
        warmUp(baseline);

        int iterations = 1_000;
        long baselineNanos = timeCalls(baseline, iterations);
        long capturedNanos = timeCalls(captured, iterations);
        writer.flush();

        double baselineMicros = baselineNanos / 1_000.0 / iterations;
        double capturedMicros = capturedNanos / 1_000.0 / iterations;
        double addedMicros = capturedMicros - baselineMicros;

        System.out.printf(
                "Tamra capture overhead: baseline=%.1f us/call, with capture=%.1f us/call, added=%.1f us/call%n",
                baselineMicros, capturedMicros, addedMicros);

        // Absolute added cost per call must be tiny; against a real multi-hundred-ms LLM call
        // this is well under 1%.
        assertTrue(addedMicros < 2_000, "per-call capture overhead should be sub-millisecond, was " + addedMicros + " us");
    }

    private static void warmUp(ChatClient client) {
        for (int i = 0; i < 200; i++) {
            client.prompt().user("warmup").call().content();
        }
    }

    private static long timeCalls(ChatClient client, int iterations) {
        long start = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            client.prompt().user("question " + i).call().content();
        }
        return System.nanoTime() - start;
    }
}
