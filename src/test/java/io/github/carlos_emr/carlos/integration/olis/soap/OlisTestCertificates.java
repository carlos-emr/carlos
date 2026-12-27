/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

/** FAKE certificates for tests, made anew in every run: an authority and what it issues. */
record OlisTestCertificates(
        PrivateKey key,
        X509Certificate certificate,
        X509Certificate issuer) {

    static final String PASSWORD = UUID.randomUUID().toString();

    private static final AtomicLong SERIAL = new AtomicLong(System.nanoTime());

    static OlisTestCertificates authority(String name) {
        Instant now = Instant.now();
        return issue(name, null, null, now.minus(Duration.ofDays(400)), now.plus(Duration.ofDays(400)), "RSA");
    }

    OlisTestCertificates issue(String name, String host) {
        Instant now = Instant.now();
        return issue(name, host, now.minus(Duration.ofHours(1)), now.plus(Duration.ofDays(30)));
    }

    OlisTestCertificates issue(String name, String host, Instant from, Instant until) {
        return issue(name, host, this, from, until, "RSA");
    }

    OlisTestCertificates issueWithEllipticCurve(String name) {
        Instant now = Instant.now();
        return issue(name, null, this, now.minus(Duration.ofHours(1)), now.plus(Duration.ofDays(30)), "EC");
    }

    private static OlisTestCertificates issue(String name, String host, OlisTestCertificates authority,
            Instant from, Instant until, String algorithm) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(algorithm);
            generator.initialize("EC".equals(algorithm) ? 256 : 2048);
            KeyPair pair = generator.generateKeyPair();
            X500Name subject = new X500Name("CN=" + name + ", O=FAKE, C=CA");
            X500Name issuer = authority == null ? subject
                    : X500Name.getInstance(authority.certificate().getSubjectX500Principal().getEncoded());
            JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(issuer,
                    BigInteger.valueOf(SERIAL.incrementAndGet()), Date.from(from), Date.from(until), subject,
                    pair.getPublic());
            builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(authority == null));
            if (host != null) {
                builder.addExtension(Extension.subjectAlternativeName, false,
                        new GeneralNames(new GeneralName(GeneralName.dNSName, host)));
            }
            X509Certificate certificate = new JcaX509CertificateConverter().getCertificate(builder.build(
                    new JcaContentSignerBuilder("SHA256withRSA")
                            .build(authority == null ? pair.getPrivate() : authority.key())));
            return new OlisTestCertificates(pair.getPrivate(), certificate,
                    authority == null ? null : authority.certificate());
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    KeyStore keystore() throws Exception {
        KeyStore keystore = KeyStore.getInstance("PKCS12");
        keystore.load(null, null);
        keystore.setKeyEntry("fake", key, PASSWORD.toCharArray(), issuer == null
                ? new Certificate[] {certificate} : new Certificate[] {certificate, issuer});
        return keystore;
    }

    byte[] keystoreBytes() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        keystore().store(out, PASSWORD.toCharArray());
        return out.toByteArray();
    }

    String pem() throws Exception {
        return "-----BEGIN CERTIFICATE-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                        .encodeToString(certificate.getEncoded())
                + "\n-----END CERTIFICATE-----\n";
    }
}
