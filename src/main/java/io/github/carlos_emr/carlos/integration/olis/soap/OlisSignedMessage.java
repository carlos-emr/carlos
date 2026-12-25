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
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.List;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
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
            List<Certificate> chain = Arrays.asList(keystore.getCertificateChain(alias));

            ContentSigner signer = new JcaContentSignerBuilder(
                    "EC".equals(key.getAlgorithm()) ? "SHA256withECDSA" : "SHA256withRSA").build(key);
            CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
            generator.addSignerInfoGenerator(
                    new JcaSignerInfoGeneratorBuilder(new JcaDigestCalculatorProviderBuilder().build())
                            .build(signer, (X509Certificate) chain.getFirst()));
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
