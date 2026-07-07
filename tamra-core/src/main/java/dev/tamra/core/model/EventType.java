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
package dev.tamra.core.model;

/**
 * The categories of agent activity Tamra captures in the MVP.
 *
 * <p>These names are part of the frozen canonical serialization (an event's type is
 * hashed by its enum name) and are referenced by edicts when mapping events to
 * regulatory controls. Adding, removing, or renaming a value is a hash-affecting,
 * spec-versioned change (CLAUDE.md invariant 2) — not a casual edit.
 */
public enum EventType {
    /** A call to a language model (request/response). */
    LLM_CALL,
    /** An agent tool / function invocation. */
    TOOL_CALL,
    /** A retrieval / context-augmentation lookup. */
    RETRIEVAL,
    /** A recorded human oversight decision (the EU AI Act Article 14 story). */
    HUMAN_APPROVAL,
    /** Start of an agent session / trace. */
    SESSION_START,
    /** End of an agent session / trace. */
    SESSION_END
}
