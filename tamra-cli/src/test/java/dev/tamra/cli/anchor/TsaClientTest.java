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
