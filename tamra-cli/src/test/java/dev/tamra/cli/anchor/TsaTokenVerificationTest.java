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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.tamra.core.util.Sha256;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.SignerInfoGenerator;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.DigestCalculator;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.bouncycastle.tsp.TSPAlgorithms;
import org.bouncycastle.tsp.TimeStampRequest;
import org.bouncycastle.tsp.TimeStampResponse;
import org.bouncycastle.tsp.TimeStampResponseGenerator;
import org.bouncycastle.tsp.TimeStampTokenGenerator;
import org.junit.jupiter.api.Test;

class TsaTokenVerificationTest {

    @Test
    void verifiesAGenuineTokenAndRejectsAWrongDigest() throws Exception {
        byte[] headDigest = Sha256.digest("chain-head".getBytes(UTF_8));
        TimeStampRequest request = TsaClient.request(headDigest);

        byte[] token = localTsa().stamp(request);

        Instant when = TsaClient.verifyToken(token, headDigest);
        assertNotNull(when, "a genuine token over the head digest should verify and carry a timestamp");

        byte[] otherDigest = Sha256.digest("different".getBytes(UTF_8));
        assertThrows(AnchorException.class, () -> TsaClient.verifyToken(token, otherDigest),
                "a token whose imprint does not match the head must be rejected");
        assertThrows(AnchorException.class, () -> TsaClient.verifyToken("garbage".getBytes(UTF_8), headDigest));
    }

    /** A minimal in-process RFC 3161 Time-Stamp Authority for the test (no network). */
    private static Tsa localTsa() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair keyPair = kpg.generateKeyPair();

        X500Name dn = new X500Name("CN=Tamra Test TSA");
        Instant now = Instant.now();
        ContentSigner contentSigner = new JcaContentSignerBuilder("SHA256withRSA").build(keyPair.getPrivate());
        X509CertificateHolder certHolder = new JcaX509v3CertificateBuilder(
                dn, BigInteger.ONE, Date.from(now.minusSeconds(60)), Date.from(now.plusSeconds(3600)), dn,
                keyPair.getPublic())
                .addExtension(Extension.extendedKeyUsage, true, new ExtendedKeyUsage(KeyPurposeId.id_kp_timeStamping))
                .build(contentSigner);
        X509Certificate cert = new JcaX509CertificateConverter().getCertificate(certHolder);

        SignerInfoGenerator signerInfo = new JcaSimpleSignerInfoGeneratorBuilder()
                .build("SHA256withRSA", keyPair.getPrivate(), cert);
        DigestCalculator sha256 = new JcaDigestCalculatorProviderBuilder().build()
                .get(new org.bouncycastle.asn1.x509.AlgorithmIdentifier(TSPAlgorithms.SHA256));

        TimeStampTokenGenerator tokenGen = new TimeStampTokenGenerator(
                signerInfo, sha256, new ASN1ObjectIdentifier("1.3.6.1.4.1.99999.1"));
        tokenGen.addCertificates(new JcaCertStore(List.of(cert)));
        TimeStampResponseGenerator responseGen = new TimeStampResponseGenerator(tokenGen, TSPAlgorithms.ALLOWED);
        return request -> responseGen.generate(request, BigInteger.ONE, Date.from(Instant.now()))
                .getTimeStampToken().getEncoded();
    }

    @FunctionalInterface
    private interface Tsa {
        byte[] stamp(TimeStampRequest request) throws Exception;
    }
}
