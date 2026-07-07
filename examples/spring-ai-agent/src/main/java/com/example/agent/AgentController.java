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

import dev.tamra.spring.HumanApprovalRecorder;
import java.util.Map;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The agent's HTTP surface.
 *
 * <p>{@link HumanApprovalRecorder} is the single Tamra symbol used anywhere in this app — the
 * explicit human-oversight touch point (EU AI Act Article 14). LLM and tool-call capture need
 * no code at all; they happen automatically because the starter is on the classpath.
 */
@RestController
public class AgentController {

    private final ChatClient chatClient;
    private final HumanApprovalRecorder approvals;

    public AgentController(ChatClient chatClient, HumanApprovalRecorder approvals) {
        this.chatClient = chatClient;
        this.approvals = approvals;
    }

    /** Ask the agent something; it may use its tools. Every call is captured as evidence. */
    @PostMapping("/chat")
    public Map<String, String> chat(@RequestParam String message) {
        String answer = chatClient.prompt().user(message).call().content();
        return Map.of("answer", answer);
    }

    /** Record a human approval decision for a sensitive action. */
    @PostMapping("/approve")
    public Map<String, String> approve(
            @RequestParam String subject,
            @RequestParam(defaultValue = "APPROVED") String decision,
            @RequestParam(defaultValue = "operator@demo") String approver) {
        approvals.record("web-session", approver, decision, subject);
        return Map.of("status", "recorded", "subject", subject, "decision", decision);
    }
}
