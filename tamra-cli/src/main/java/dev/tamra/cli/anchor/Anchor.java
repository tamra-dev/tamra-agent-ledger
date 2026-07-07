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
package dev.tamra.cli.anchor;

/**
 * An external publication of a chain head (CLAUDE.md vocabulary). Anchoring the head to a place
 * outside the operator's own database — a git repo and/or an RFC 3161 timestamp authority —
 * closes the "a root user recomputed the entire chain" hole: to forge history undetectably, an
 * attacker would also have to rewrite the external record.
 *
 * @param sequence     the anchored chain-head sequence number
 * @param hash         the anchored chain-head content hash
 * @param anchoredAt   when the anchor was created (ISO-8601 UTC)
 * @param tsaTokenB64  base64 RFC 3161 timestamp token over the hash, if a TSA was used (nullable)
 */
public record Anchor(long sequence, String hash, String anchoredAt, String tsaTokenB64) {
}
