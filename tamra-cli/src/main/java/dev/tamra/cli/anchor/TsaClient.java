package dev.tamra.cli.anchor;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.bouncycastle.tsp.TSPAlgorithms;
import org.bouncycastle.tsp.TSPException;
import org.bouncycastle.tsp.TimeStampRequest;
import org.bouncycastle.tsp.TimeStampRequestGenerator;
import org.bouncycastle.tsp.TimeStampResponse;
import org.bouncycastle.tsp.TimeStampToken;

/**
 * A minimal RFC 3161 timestamp client. Given the 32-byte SHA-256 digest of a chain head, it
 * asks a Time-Stamp Authority to sign a timestamp over it and returns the timestamp token.
 *
 * <p>This is the only Tamra component that reaches the network, and only when {@code tamra
 * anchor --tsa} is explicitly invoked (CLAUDE.md invariant 4).
 */
public final class TsaClient {

    private TsaClient() {}

    /** Builds an RFC 3161 request over {@code sha256Digest} (a 32-byte SHA-256 value). */
    public static TimeStampRequest request(byte[] sha256Digest) {
        TimeStampRequestGenerator generator = new TimeStampRequestGenerator();
        generator.setCertReq(true);
        return generator.generate(TSPAlgorithms.SHA256, sha256Digest);
    }

    /**
     * Sends {@code request} to the TSA at {@code tsaUrl} and returns the validated timestamp
     * token's DER bytes. Network call.
     */
    public static byte[] timestamp(TimeStampRequest request, String tsaUrl) {
        try {
            HttpResponse<byte[]> response = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(15))
                    .build()
                    .send(HttpRequest.newBuilder(URI.create(tsaUrl))
                            .timeout(Duration.ofSeconds(30))
                            .header("Content-Type", "application/timestamp-query")
                            .POST(HttpRequest.BodyPublishers.ofByteArray(request.getEncoded()))
                            .build(), HttpResponse.BodyHandlers.ofByteArray());

            if (response.statusCode() != 200) {
                throw new AnchorException("TSA returned HTTP " + response.statusCode());
            }
            TimeStampResponse tsaResponse = new TimeStampResponse(response.body());
            tsaResponse.validate(request);
            TimeStampToken token = tsaResponse.getTimeStampToken();
            if (token == null) {
                throw new AnchorException("TSA did not return a timestamp token");
            }
            return token.getEncoded();
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new AnchorException("failed to obtain timestamp from " + tsaUrl, e);
        } catch (TSPException e) {
            throw new AnchorException("invalid TSA response from " + tsaUrl, e);
        }
    }
}
