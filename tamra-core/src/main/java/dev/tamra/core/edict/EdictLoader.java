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

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads {@link Edict} rule packs from YAML — built-in ones bundled on the classpath under
 * {@code /edicts/<id>.edict.yaml}, or user-supplied files. No rule engine; just parsing and
 * validation into the immutable {@link Edict} model.
 */
public final class EdictLoader {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private EdictLoader() {}

    /** Parses an edict from a YAML stream. The caller owns the stream. */
    public static Edict load(InputStream yaml) {
        try {
            return YAML.readValue(yaml, Edict.class);
        } catch (IOException e) {
            throw new EdictException("failed to parse edict: " + e.getMessage(), e);
        }
    }

    /** Loads an edict from a YAML file. */
    public static Edict load(Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            return load(in);
        } catch (IOException e) {
            throw new EdictException("failed to read edict file: " + path, e);
        }
    }

    /** Loads a bundled edict by id, e.g. {@code builtIn("eu-ai-act")}. */
    public static Edict builtIn(String id) {
        String resource = "/edicts/" + id + ".edict.yaml";
        try (InputStream in = EdictLoader.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new EdictException("no built-in edict named '" + id + "' (expected " + resource + ")");
            }
            return load(in);
        } catch (IOException e) {
            throw new EdictException("failed to read built-in edict '" + id + "'", e);
        }
    }
}
