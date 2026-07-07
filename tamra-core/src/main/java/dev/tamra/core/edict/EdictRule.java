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
package dev.tamra.core.edict;

import dev.tamra.core.model.EventType;
import dev.tamra.core.model.EvidenceEvent;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One mapping rule: events of the listed {@code eventTypes} (optionally further constrained by
 * matching {@code attributes}) satisfy the named {@code control}.
 *
 * @param control     the control identifier, e.g. {@code "Art. 12(1)"}
 * @param title       short human title for the control
 * @param description human-readable description of the obligation
 * @param eventTypes  the event types this rule applies to (at least one)
 * @param attributes  additional attribute key/values that must all match (may be empty)
 */
public record EdictRule(
        String control,
        String title,
        String description,
        List<EventType> eventTypes,
        Map<String, String> attributes) {

    public EdictRule {
        Objects.requireNonNull(control, "control");
        Objects.requireNonNull(eventTypes, "eventTypes");
        if (eventTypes.isEmpty()) {
            throw new IllegalArgumentException("rule '" + control + "' matches no event types");
        }
        eventTypes = List.copyOf(eventTypes);
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    /** True if {@code event} satisfies this rule: its type is listed and all required attributes match. */
    public boolean matches(EvidenceEvent event) {
        if (!eventTypes.contains(event.eventType())) {
            return false;
        }
        for (Map.Entry<String, String> required : attributes.entrySet()) {
            if (!required.getValue().equals(event.attributes().get(required.getKey()))) {
                return false;
            }
        }
        return true;
    }
}
