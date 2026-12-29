/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.CertPathBuilder;
import java.security.cert.CertPathBuilderException;
import java.security.cert.CertStore;
import java.security.cert.Certificate;
import java.security.cert.CollectionCertStoreParameters;
import java.security.cert.PKIXBuilderParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.X509CertSelector;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;

/**
 * The PKCS#7 signature that encloses every OLIS message (OLIS Interface Specification R01.33, 11.5): the message
 * itself is inside the signed data, together with the certificates of the signer.
 *
 * @since 2026-12-25
 */
final class OlisSignedMessage {

    private OlisSignedMessage() {
    }

    /**
     * Opens signed data of OLIS and returns the message only when the signature fits it and the signer's certificate
     * leads to one that the clinic trusts.
     *
     * <p>The specification verifies signatures with the certificate authority that also vouches for the HTTPS server
     * (11.4), so both use the trusted certificates of the OLIS settings. Whether a certificate was revoked is not
     * looked up.</p>
     *
     * @param base64  String Base64 text of the PKCS#7 signed data, or {@code null}
     * @param trusted Collection of the certificates in the OLIS settings
     * @param now     Instant at which the signer's certificate has to be valid
     * @return byte[] the message
     * @throws OlisTransportException with a category for each reason to refuse the message
     */
    static byte[] open(String base64, Collection<X509Certificate> trusted, Instant now) {
        if (base64 == null || base64.isBlank()) {
            throw refused(OlisFailureCause.REPLY_NOT_SIGNED, "SIGNED_DATA_MISSING", null);
        }
        try {
            return open(new CMSSignedData(Base64.getMimeDecoder().decode(base64)), trusted, now);
        } catch (OlisTransportException ex) {
            throw ex;
        } catch (CMSException | RuntimeException ex) {
            // The library reads parts of the data only when they are used and then reports damage unchecked.
            throw refused(OlisFailureCause.REPLY_NOT_SIGNED, "SIGNED_DATA_UNREADABLE", ex);
        }
    }

    private static byte[] open(CMSSignedData signed, Collection<X509Certificate> trusted, Instant now) {
        if (signed.isDetachedSignature()) {
            throw refused(OlisFailureCause.REPLY_NOT_SIGNED, "SIGNED_DATA_UNREADABLE", null);
        }
        Collection<SignerInformation> signers = signed.getSignerInfos().getSigners();
        if (signers.isEmpty()) {
            throw refused(OlisFailureCause.REPLY_NOT_SIGNED, "SIGNER_MISSING", null);
        }
        try {
            List<X509Certificate> known = new ArrayList<>(trusted);
            JcaX509CertificateConverter converter = new JcaX509CertificateConverter();
            for (X509CertificateHolder holder : signed.getCertificates().getMatches(null)) {
                known.add(converter.getCertificate(holder));
            }
            for (SignerInformation signer : signers) {
                X509Certificate certificate = certificateOf(signer, known);
                // The key alone: with the certificate, the library would mix its dates into the answer.
                if (!signer.verify(new JcaSimpleSignerInfoVerifierBuilder().build(certificate.getPublicKey()))) {
                    throw refused(OlisFailureCause.REPLY_ALTERED, "SIGNATURE_DOES_NOT_MATCH", null);
                }
                requireTrusted(certificate, known, trusted, now);
            }
            return (byte[]) signed.getSignedContent().getContent();
        } catch (CMSException | OperatorCreationException ex) {
            throw refused(OlisFailureCause.REPLY_ALTERED, "SIGNATURE_DOES_NOT_MATCH", ex);
        } catch (GeneralSecurityException | IOException ex) {
            throw refused(OlisFailureCause.REPLY_SIGNER_UNKNOWN, "SIGNER_CERTIFICATE_UNREADABLE", ex);
        }
    }

    private static X509Certificate certificateOf(SignerInformation signer, List<X509Certificate> candidates)
            throws GeneralSecurityException, IOException {
        for (X509Certificate candidate : candidates) {
            if (signer.getSID().match(new X509CertificateHolder(candidate.getEncoded()))) {
                return candidate;
            }
        }
        throw refused(OlisFailureCause.REPLY_SIGNER_UNKNOWN, "SIGNER_CERTIFICATE_MISSING", null);
    }

    private static void requireTrusted(X509Certificate signer, List<X509Certificate> known,
            Collection<X509Certificate> trusted, Instant now) throws GeneralSecurityException {
        if (leadsToTrusted(signer, known, trusted, now)) {
            return;
        }
        // A chain that held when the certificate was issued is refused for its dates only.
        throw leadsToTrusted(signer, known, trusted, signer.getNotBefore().toInstant())
                ? refused(OlisFailureCause.REPLY_SIGNER_EXPIRED, "SIGNER_CERTIFICATE_NOT_VALID_TODAY", null)
                : refused(OlisFailureCause.REPLY_SIGNER_UNKNOWN, "SIGNER_CERTIFICATE_REFUSED", null);
    }

    private static boolean leadsToTrusted(X509Certificate signer, List<X509Certificate> known,
            Collection<X509Certificate> trusted, Instant at) throws GeneralSecurityException {
        Date date = Date.from(at);
        if (trusted.contains(signer)) {
            return !date.before(signer.getNotBefore()) && !date.after(signer.getNotAfter());
        }
        Set<TrustAnchor> anchors = trusted.stream()
                .map(certificate -> new TrustAnchor(certificate, null)).collect(Collectors.toSet());
        X509CertSelector target = new X509CertSelector();
        target.setCertificate(signer);
        PKIXBuilderParameters parameters = new PKIXBuilderParameters(anchors, target);
        parameters.addCertStore(CertStore.getInstance("Collection", new CollectionCertStoreParameters(known)));
        parameters.setRevocationEnabled(false);
        parameters.setDate(date);
        try {
            CertPathBuilder.getInstance("PKIX").build(parameters);
            return true;
        } catch (CertPathBuilderException ex) {
            return false;
        }
    }

    private static OlisTransportException refused(String category, String code, Exception cause) {
        return new OlisTransportException(category, code,
                "The answer of OLIS was refused: " + OlisFailureCause.inWords(category), cause);
    }

    /**
     * Signs a message with the clinic's signing certificate from the OLIS settings.
     *
     * @param content     byte[] message to sign
     * @param credentials OlisDecryptedSoapCredentials holder of the signing keystore
     * @return byte[] PKCS#7 signed data in DER, with the message inside it
     * @throws OlisTransportException when the keystore cannot be used
     */
    static byte[] sign(byte[] content, OlisDecryptedSoapCredentials credentials) {
        byte[] keystoreBytes = credentials.getWssKeystoreBytes();
        char[] password = credentials.getWssPassword();
        try {
            KeyStore keystore = OlisCredentialVaultService.loadKeyStoreInMemory(
                    keystoreBytes, password, "signing keystore");
            String alias = OlisCredentialVaultService.loadAndValidateKeyStore(
                    keystoreBytes, password, "signing keystore").alias();
            PrivateKey key = (PrivateKey) keystore.getKey(alias, password);
            Certificate[] certChain = keystore.getCertificateChain(alias);
            if (key == null || certChain == null || certChain.length == 0
                    || !(certChain[0] instanceof X509Certificate signingCert)) {
                throw new OlisTransportException(
                        OlisFailureCause.TLS_OR_SIGNATURE_ERROR, "SIGNING_FAILED",
                        "The OLIS signing keystore does not contain a usable private key and X.509 certificate chain");
            }
            List<Certificate> chain = Arrays.asList(certChain);

            ContentSigner signer = new JcaContentSignerBuilder(
                    "EC".equals(key.getAlgorithm()) ? "SHA256withECDSA" : "SHA256withRSA").build(key);
            CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
            generator.addSignerInfoGenerator(
                    new JcaSignerInfoGeneratorBuilder(new JcaDigestCalculatorProviderBuilder().build())
                            .build(signer, signingCert));
            generator.addCertificates(new JcaCertStore(chain));
            return generator.generate(new CMSProcessableByteArray(content), true).getEncoded("DER");
        } catch (GeneralSecurityException | OperatorCreationException | CMSException | IOException
                | OlisCredentialVaultException ex) {
            throw new OlisTransportException(
                    OlisFailureCause.TLS_OR_SIGNATURE_ERROR, "SIGNING_FAILED",
                    "The OLIS request could not be signed with the signing certificate of the OLIS settings", ex);
        } finally {
            Arrays.fill(keystoreBytes, (byte) 0);
            Arrays.fill(password, '\0');
        }
    }
}
