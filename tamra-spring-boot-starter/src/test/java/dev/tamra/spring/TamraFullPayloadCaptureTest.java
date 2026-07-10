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
import static org.junit.jupiter.api.Assertions.assertTrue;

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

/**
 * The opt-in half of invariant 5: with {@code tamra.capture.full-payload=true}, the raw prompt,
 * response, and tool arguments ARE stored — and the {@code payloadHash} is still exactly the
 * SHA-256 of those raw bytes, cross-checked here against the stored values.
 */
@SpringBootTest
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class TamraFullPayloadCaptureTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static Path keystore;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws IOException {
        keystore = Files.createTempDirectory("tamra-keystore-fp");
        Files.writeString(keystore.resolve("ed25519-private.pem"), Ed25519Signer.generate().privateKeyPem());
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("tamra.keystore.path", () -> keystore.toString());
        registry.add("tamra.checkpoint.interval", () -> "1h");
        registry.add("tamra.capture.full-payload", () -> "true");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {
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
    void fullPayloadConfigStoresRawPayloadsAndHashMatches() {
        ChatClient client = ChatClient.builder(chatModel).defaultAdvisors(advisor).build();
        assertEquals("4", client.prompt().user("what is 2+2?").call().content());

        writer.flush();
        List<SealedEvent> events = ledgerStore.readRange(0, ledgerStore.head().sequence());

        SealedEvent llm = events.stream()
                .filter(e -> e.event().eventType() == EventType.LLM_CALL)
                .findFirst().orElseThrow(() -> new AssertionError("no LLM_CALL captured"));
        String prompt = llm.event().attributes().get("prompt");
        String response = llm.event().attributes().get("response");
        assertTrue(prompt != null && prompt.contains("2+2"), "raw prompt must be stored when full-payload=true");
        assertEquals("4", response, "raw response must be stored when full-payload=true");
        // payloadHash is exactly SHA-256(prompt + "\n" + response) over the stored raw values.
        assertEquals(Sha256.hex((prompt + "\n" + response).getBytes(StandardCharsets.UTF_8)),
                llm.event().payloadHash(), "LLM payload hash must be SHA-256 of the raw prompt+response");

        SealedEvent tool = events.stream()
                .filter(e -> e.event().eventType() == EventType.TOOL_CALL)
                .findFirst().orElseThrow(() -> new AssertionError("no TOOL_CALL captured"));
        String arguments = tool.event().attributes().get("arguments");
        assertEquals("{\"expression\":\"2+2\"}", arguments, "raw tool arguments must be stored when full-payload=true");
        assertEquals(Sha256.hex(arguments.getBytes(StandardCharsets.UTF_8)),
                tool.event().payloadHash(), "tool payload hash must be SHA-256 of the raw arguments");
    }
}
