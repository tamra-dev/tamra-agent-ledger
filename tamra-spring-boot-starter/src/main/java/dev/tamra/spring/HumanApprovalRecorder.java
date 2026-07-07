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
import java.util.Objects;

/**
 * Records human oversight decisions as {@code HUMAN_APPROVAL} events — the EU AI Act
 * Article 14 story. This is the one Tamra API a developer calls explicitly; everything else
 * is captured automatically by the advisor.
 */
public final class HumanApprovalRecorder {

    private final AsyncLedgerWriter writer;
    private final boolean captureFullPayload;

    public HumanApprovalRecorder(AsyncLedgerWriter writer, TamraProperties properties) {
        this.writer = writer;
        this.captureFullPayload = properties.getCapture().isFullPayload();
    }

    /**
     * Records an approval decision. The {@code subject} (what was approved) is always hashed
     * into {@code payloadHash}; its plaintext is stored in attributes only when full-payload
     * capture is enabled (CLAUDE.md invariant 5).
     *
     * @param sessionId the agent session the decision belongs to
     * @param approver  who approved (recorded as the event actor)
     * @param decision  the decision, e.g. {@code "APPROVED"} / {@code "REJECTED"}
     * @param subject   what was approved (a tool call, an action, a summary)
     */
    public void record(String sessionId, String approver, String decision, String subject) {
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(approver, "approver");
        Objects.requireNonNull(decision, "decision");
        String safeSubject = subject == null ? "" : subject;

        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("decision", decision);
        if (captureFullPayload) {
            attributes.put("subject", safeSubject);
        }

        EvidenceEvent draft = new EvidenceEvent(
                EvidenceEvent.SCHEMA_VERSION,
                0L,
                EvidenceEvent.GENESIS_PREVIOUS_HASH,
                EventType.HUMAN_APPROVAL,
                EvidenceEvent.formatTimestamp(Instant.now()),
                approver,
                sessionId,
                sessionId,
                Sha256.hex(safeSubject.getBytes(StandardCharsets.UTF_8)),
                attributes);
        writer.submit(draft);
    }
}
