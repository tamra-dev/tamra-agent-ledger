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

import java.util.Objects;

/**
 * Metadata about the regulation an {@link Edict} maps to.
 *
 * @param name        human name, e.g. {@code "EU AI Act"}
 * @param reference   formal reference, e.g. {@code "Regulation (EU) 2024/1689"}
 * @param description a short description of scope
 */
public record Regulation(String name, String reference, String description) {

    public Regulation {
        Objects.requireNonNull(name, "name");
    }
}
