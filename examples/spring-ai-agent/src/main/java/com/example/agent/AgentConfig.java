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

import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the agent's {@link ChatClient}.
 *
 * <p>Note the two Tamra-free touch points: {@code List<Advisor>} injects every Spring AI
 * advisor bean in the context — including Tamra's capture advisor — so capture is applied
 * generically, with no Tamra import. And {@link #chatModel()} is a deterministic stub so the
 * demo runs with <b>no API key</b>; add a real Spring AI model starter (e.g. OpenAI) and it
 * takes over automatically.
 */
@Configuration
public class AgentConfig {

    @Bean
    ChatClient chatClient(ChatModel chatModel, List<Advisor> advisors, AgentTools tools) {
        return ChatClient.builder(chatModel)
                .defaultAdvisors(advisors)
                .defaultTools(tools)
                .build();
    }

    /** Deterministic offline model: answers, and reports using both tools. Replaceable by a real one. */
    @Bean
    @ConditionalOnMissingBean(ChatModel.class)
    ChatModel chatModel() {
        return prompt -> {
            String question = prompt.getContents();
            AssistantMessage message = new AssistantMessage(
                    "Using the time and calculator tools to answer: " + question,
                    Map.of(),
                    List.of(
                            new AssistantMessage.ToolCall("call-time", "function", "currentTime", "{}"),
                            new AssistantMessage.ToolCall("call-add", "function", "add", "{\"a\":2,\"b\":2}")));
            ChatResponseMetadata metadata = ChatResponseMetadata.builder()
                    .model("tamra-demo-model")
                    .usage(new DefaultUsage(12, 8))
                    .build();
            return new ChatResponse(List.of(new Generation(message)), metadata);
        };
    }
}
