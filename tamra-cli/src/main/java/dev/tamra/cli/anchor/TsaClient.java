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

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformationVerifier;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.OperatorCreationException;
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

    /**
     * Validates an RFC 3161 timestamp token: checks it is a well-formed token signed by the
     * certificate embedded in it, and that its message imprint matches {@code expectedSha256Digest}
     * (the 32-byte SHA-256 of the anchored chain head). Returns the TSA's timestamp. Throws if the
     * token is malformed, its signature is invalid, or it does not cover the given head.
     *
     * <p>As with a bundle's public key, trusting the <em>identity</em> of the TSA (its root
     * certificate) is done out of band; this method proves the token is authentic and covers this
     * exact head.
     */
    public static Instant verifyToken(byte[] tokenBytes, byte[] expectedSha256Digest) {
        try {
            TimeStampToken token = new TimeStampToken(new CMSSignedData(tokenBytes));
            if (!Arrays.equals(token.getTimeStampInfo().getMessageImprintDigest(), expectedSha256Digest)) {
                throw new AnchorException("TSA token does not cover this chain head");
            }
            Collection<X509CertificateHolder> signerCerts = token.getCertificates().getMatches(token.getSID());
            if (signerCerts.isEmpty()) {
                throw new AnchorException("TSA token carries no signer certificate");
            }
            SignerInformationVerifier verifier = new JcaSimpleSignerInfoVerifierBuilder()
                    .setProvider(new BouncyCastleProvider())
                    .build(signerCerts.iterator().next());
            token.validate(verifier);
            return token.getTimeStampInfo().getGenTime().toInstant();
        } catch (TSPException | org.bouncycastle.cms.CMSException | java.security.cert.CertificateException
                | OperatorCreationException | IOException e) {
            throw new AnchorException("invalid TSA timestamp token", e);
        }
    }
}
