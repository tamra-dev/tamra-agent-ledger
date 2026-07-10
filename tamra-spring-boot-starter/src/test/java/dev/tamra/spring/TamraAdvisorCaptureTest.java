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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamra.core.chain.HashChain;
import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.crypto.Ed25519Signer;
import dev.tamra.core.model.EventType;
import dev.tamra.core.util.Sha256;
import dev.tamra.store.LedgerStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class TamraAdvisorCaptureTest {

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

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {
        /** A deterministic ChatModel that answers "4" and reports one tool call. */
        @Bean
        ChatModel chatModel() {
            return prompt -> {
                AssistantMessage message = new AssistantMessage(
                        "4",
                        Map.of(),
                        List.of(new AssistantMessage.ToolCall("call-1", "function", "calculator", "{\"expression\":\"2+2\"}")));
                ChatResponseMetadata metadata = ChatResponseMetadata.builder()
                        .model("mock-model")
                        .usage(new DefaultUsage(11, 7))
                        .build();
                return new ChatResponse(List.of(new Generation(message)), metadata);
            };
        }
    }

    @Autowired
    TamraChatAdvisor advisor;
    @Autowired
    ChatModel chatModel;
    @Autowired
    AsyncLedgerWriter writer;
    @Autowired
    LedgerStore ledgerStore;

    @Test
    @Timeout(30)
    void capturesLlmAndToolCallEventsThroughTheAdvisor() {
        ChatClient client = ChatClient.builder(chatModel).defaultAdvisors(advisor).build();

        String answer = client.prompt().user("what is 2+2?").call().content();
        assertEquals("4", answer);

        writer.flush();
        List<SealedEvent> events = ledgerStore.readRange(0, ledgerStore.head().sequence());

        SealedEvent llm = events.stream()
                .filter(e -> e.event().eventType() == EventType.LLM_CALL)
                .findFirst().orElseThrow(() -> new AssertionError("no LLM_CALL captured"));
        assertEquals("mock-model", llm.event().attributes().get("model"));
        assertEquals("11", llm.event().attributes().get("promptTokens"));

        SealedEvent tool = events.stream()
                .filter(e -> e.event().eventType() == EventType.TOOL_CALL)
                .findFirst().orElseThrow(() -> new AssertionError("no TOOL_CALL captured"));
        assertEquals("calculator", tool.event().attributes().get("tool"));

        assertTrue(HashChain.verifyChain(events).valid(), "captured chain must verify");
    }

    @Test
    @Timeout(30)
    void defaultConfigStoresHashesOnlyNotRawPayloads() {
        // Invariant 5: with the default config (full-payload=false), the ledger holds only
        // SHA-256 payload hashes — no raw prompt/response/tool arguments ever reach it. A
        // regression that silently persisted plaintext would fail here.
        ChatClient client = ChatClient.builder(chatModel).defaultAdvisors(advisor).build();
        assertEquals("4", client.prompt().user("what is 2+2?").call().content());

        writer.flush();
        List<SealedEvent> events = ledgerStore.readRange(0, ledgerStore.head().sequence());

        SealedEvent llm = events.stream()
                .filter(e -> e.event().eventType() == EventType.LLM_CALL)
                .findFirst().orElseThrow(() -> new AssertionError("no LLM_CALL captured"));
        assertFalse(llm.event().attributes().containsKey("prompt"), "prompt must not be stored by default");
        assertFalse(llm.event().attributes().containsKey("response"), "response must not be stored by default");
        assertTrue(llm.event().attributes().values().stream()
                        .noneMatch(v -> v.contains("what is 2+2?") || v.equals("4")),
                "no attribute may leak the raw prompt/response");
        assertTrue(llm.event().payloadHash().matches("[0-9a-f]{64}"), "payload must be a SHA-256 hex hash");

        SealedEvent tool = events.stream()
                .filter(e -> e.event().eventType() == EventType.TOOL_CALL)
                .findFirst().orElseThrow(() -> new AssertionError("no TOOL_CALL captured"));
        assertFalse(tool.event().attributes().containsKey("arguments"), "tool arguments must not be stored by default");
        assertTrue(tool.event().attributes().values().stream().noneMatch(v -> v.contains("expression")),
                "no attribute may leak the raw tool arguments");
        assertEquals(Sha256.hex("{\"expression\":\"2+2\"}".getBytes(StandardCharsets.UTF_8)),
                tool.event().payloadHash(), "tool payload hash is SHA-256 of the raw arguments");
    }
}
