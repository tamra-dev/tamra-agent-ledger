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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import dev.tamra.core.util.Sha256;
import java.nio.charset.StandardCharsets;
import org.bouncycastle.tsp.TimeStampRequest;
import org.junit.jupiter.api.Test;

class TsaClientTest {

    @Test
    void buildsAWellFormedRfc3161RequestOverTheDigest() throws Exception {
        byte[] digest = Sha256.digest("chain-head".getBytes(StandardCharsets.UTF_8));

        TimeStampRequest request = TsaClient.request(digest);
        // Re-parse the encoded request to prove it is a valid RFC 3161 structure carrying our digest.
        TimeStampRequest reparsed = new TimeStampRequest(request.getEncoded());

        assertArrayEquals(digest, reparsed.getMessageImprintDigest());
    }
}
