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
package dev.tamra.cli;

import java.io.InputStream;
import java.util.Properties;
import picocli.CommandLine.IVersionProvider;

/**
 * Supplies {@code tamra --version} from {@code tamra-version.properties}, which Maven resource
 * filtering populates with the build {@code ${project.version}} — so the reported version can
 * never drift from the actual build the way a hardcoded string does.
 */
final class VersionProvider implements IVersionProvider {

    @Override
    public String[] getVersion() throws Exception {
        Properties props = new Properties();
        try (InputStream in = VersionProvider.class.getResourceAsStream("/tamra-version.properties")) {
            if (in != null) {
                props.load(in);
            }
        }
        return new String[] {"tamra " + props.getProperty("version", "(unknown)")};
    }
}
