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

import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import dev.tamra.core.util.Sha256;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.core.Ordered;

/**
 * A Spring AI {@link CallAdvisor} that captures each chat interaction as Tamra evidence: one
 * {@code LLM_CALL} event per call and one {@code TOOL_CALL} event per tool the model invoked.
 * Registering this bean is enough — Spring AI applies context {@code Advisor} beans to
 * ChatClients automatically, so agents need no Tamra imports.
 *
 * <p>Only payload <b>hashes</b> plus metadata (model, token counts, tool name) are recorded
 * unless full-payload capture is enabled (CLAUDE.md invariant 5). Capture never throws into
 * the agent: any failure is swallowed so instrumentation cannot break the actual call.
 *
 * <p><b>Known limitations (roadmap):</b>
 * <ul>
 *   <li><b>Tool calls:</b> this advisor records the tool calls present in the
 *       {@code ChatResponse} it observes. When a provider executes tools <i>internally</i> and
 *       returns only the final assistant text, those tool calls are not in the observed
 *       response and are therefore not captured. Robust per-round tool capture needs a
 *       {@code ToolCallingManager}/tool-callback hook rather than an outer advisor — a planned
 *       follow-up. Capture is correct for flows where the response carries the tool calls.</li>
 *   <li><b>Streaming:</b> only {@link CallAdvisor} is implemented, so {@code ChatClient.stream()}
 *       calls are not captured. Streaming capture (a {@code StreamAdvisor}) is future work.</li>
 * </ul>
 */
public final class TamraChatAdvisor implements CallAdvisor {

    /** Spring AI's key for the conversation id in the advisor context. */
    private static final String CONVERSATION_ID_KEY = "chat_memory_conversation_id";

    private final AsyncLedgerWriter writer;
    private final boolean captureFullPayload;

    public TamraChatAdvisor(AsyncLedgerWriter writer, TamraProperties properties) {
        this.writer = writer;
        this.captureFullPayload = properties.getCapture().isFullPayload();
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        ChatClientResponse response = chain.nextCall(request);
        try {
            capture(request, response);
        } catch (RuntimeException e) {
            System.err.println("tamra: failed to capture chat interaction: " + e.getMessage());
        }
        return response;
    }

    @Override
    public String getName() {
        return "tamraCaptureAdvisor";
    }

    @Override
    public int getOrder() {
        // Outermost, so the captured response is the final one (after any tool-call loops).
        return Ordered.HIGHEST_PRECEDENCE + 1000;
    }

    private void capture(ChatClientRequest request, ChatClientResponse response) {
        String conversationId = conversationId(request);
        String promptText = request.prompt() == null ? "" : nullToEmpty(request.prompt().getContents());
        ChatResponse chatResponse = response == null ? null : response.chatResponse();

        captureLlmCall(conversationId, promptText, chatResponse);
        captureToolCalls(conversationId, chatResponse);
    }

    private void captureLlmCall(String conversationId, String promptText, ChatResponse chatResponse) {
        String responseText = "";
        Map<String, String> attributes = new LinkedHashMap<>();

        if (chatResponse != null) {
            if (chatResponse.getResult() != null && chatResponse.getResult().getOutput() != null) {
                responseText = nullToEmpty(chatResponse.getResult().getOutput().getText());
            }
            ChatResponseMetadata metadata = chatResponse.getMetadata();
            if (metadata != null) {
                putIfPresent(attributes, "model", metadata.getModel());
                Usage usage = metadata.getUsage();
                if (usage != null) {
                    putIfPresent(attributes, "promptTokens", usage.getPromptTokens());
                    putIfPresent(attributes, "completionTokens", usage.getCompletionTokens());
                    putIfPresent(attributes, "totalTokens", usage.getTotalTokens());
                }
            }
        }
        if (captureFullPayload) {
            attributes.put("prompt", promptText);
            attributes.put("response", responseText);
        }

        String model = attributes.getOrDefault("model", "unknown-model");
        String payloadHash = Sha256.hex((promptText + "\n" + responseText).getBytes(StandardCharsets.UTF_8));
        submit(EventType.LLM_CALL, "model:" + model, conversationId, payloadHash, attributes);
    }

    private void captureToolCalls(String conversationId, ChatResponse chatResponse) {
        if (chatResponse == null) {
            return;
        }
        for (Generation generation : chatResponse.getResults()) {
            AssistantMessage message = generation.getOutput();
            if (message == null || !message.hasToolCalls()) {
                continue;
            }
            for (AssistantMessage.ToolCall toolCall : message.getToolCalls()) {
                Map<String, String> attributes = new LinkedHashMap<>();
                putIfPresent(attributes, "tool", toolCall.name());
                putIfPresent(attributes, "toolCallType", toolCall.type());
                String arguments = nullToEmpty(toolCall.arguments());
                if (captureFullPayload) {
                    attributes.put("arguments", arguments);
                }
                String payloadHash = Sha256.hex(arguments.getBytes(StandardCharsets.UTF_8));
                submit(EventType.TOOL_CALL, "tool:" + nullToEmpty(toolCall.name()), conversationId, payloadHash, attributes);
            }
        }
    }

    private void submit(EventType type, String actor, String conversationId, String payloadHash,
            Map<String, String> attributes) {
        EvidenceEvent draft = new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION,
                0L,
                EvidenceEvent.GENESIS_PREVIOUS_HASH,
                type,
                EvidenceEvent.formatTimestamp(Instant.now()),
                actor,
                conversationId,
                conversationId,
                payloadHash,
                attributes);
        writer.submit(draft);
    }

    private static String conversationId(ChatClientRequest request) {
        Object id = request.context() == null ? null : request.context().get(CONVERSATION_ID_KEY);
        return id == null ? "default" : id.toString();
    }

    private static void putIfPresent(Map<String, String> attributes, String key, Object value) {
        if (value != null) {
            attributes.put(key, value.toString());
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
