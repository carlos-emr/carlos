/*
 * Copyright (c) 2026 CARLOS Contributors.
 * Licensed under the GNU General Public License, version 3 or later.
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import javax.crypto.KeyGenerator;
import javax.xml.parsers.DocumentBuilderFactory;

import ca.ontario.health.hcv.HCValidation;
import jakarta.xml.ws.WebServiceException;
import org.apache.wss4j.common.crypto.Crypto;
import org.apache.wss4j.common.crypto.Merlin;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.engine.WSSConfig;
import org.apache.wss4j.dom.engine.WSSecurityEngine;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.message.WSSecEncrypt;
import org.apache.wss4j.dom.message.WSSecHeader;
import org.apache.wss4j.dom.message.WSSecSignature;
import org.apache.wss4j.dom.message.WSSecTimestamp;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Exercises the EBS Crypto-loading paths, including the legacy property prefix. */
@Tag("unit")
@Tag("mcedt")
class EdtWsSecurityWithoutJasyptUnitTest {
    private static final String ALIAS = "synthetic-ebs";
    private static final String PASSWORD = "synthetic-keystore-password";
    private static final String DEFAULT_STORE_TYPE = "PKCS12";
    @TempDir
    static Path directory;
    private static final Map<String, Path> KEYSTORES = new HashMap<>();

    @BeforeAll
    static void createKeystore() throws Exception {
        WSSConfig.init();
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var pair = generator.generateKeyPair();
        var subject = new X500Name("CN=Synthetic EBS fixture");
        Instant now = Instant.now();
        var certificate = new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(subject, BigInteger.ONE,
                        Date.from(now.minusSeconds(60)), Date.from(now.plusSeconds(86400)),
                        subject, pair.getPublic())
                        .build(new JcaContentSignerBuilder("SHA256withRSA").build(pair.getPrivate())));
        for (String type : List.of("PKCS12", "JKS")) {
            KeyStore store = KeyStore.getInstance(type);
            store.load(null, null);
            store.setKeyEntry(ALIAS, pair.getPrivate(), PASSWORD.toCharArray(),
                    new java.security.cert.Certificate[]{certificate});
            Path file = directory.resolve("synthetic-" + type + ".keystore");
            try (OutputStream out = Files.newOutputStream(file)) {
                store.store(out, PASSWORD.toCharArray());
            }
            KEYSTORES.put(type, file);
        }
    }

    @Test
    void shouldExcludeJasypt_fromRuntimeClasspath() {
        assertThatThrownBy(() -> Class.forName("org.jasypt.encryption.pbe.StandardPBEStringEncryptor"))
                .isInstanceOf(ClassNotFoundException.class);
    }

    @ParameterizedTest
    @CsvSource({Merlin.OLD_PREFIX + ",PKCS12", Merlin.PREFIX + ",PKCS12",
            Merlin.OLD_PREFIX + ",JKS", Merlin.PREFIX + ",JKS"})
    void shouldSignAndDecrypt_withProductionCryptoConfiguration(String prefix, String storeType) throws Exception {
        EdtClientBuilder builder = builder(prefix, PASSWORD, storeType);
        var crypto = builder.crypto();
        Crypto signing = crypto.get();
        Crypto decrypting = crypto.get();
        assertThat(decrypting).isSameAs(signing);

        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(
                ("<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'>"
                        + "<s:Header/><s:Body><result xmlns='urn:synthetic-ebs'>ok</result>"
                        + "</s:Body></s:Envelope>").getBytes(StandardCharsets.UTF_8)));
        var header = new WSSecHeader(document);
        header.insertSecurityHeader();
        new WSSecTimestamp(header).build();
        var signature = new WSSecSignature(header);
        signature.setUserInfo(ALIAS, PASSWORD);
        signature.setKeyIdentifierType(WSConstants.BST_DIRECT_REFERENCE);
        signature.build(signing);
        var encryption = new WSSecEncrypt(header);
        encryption.setUserInfo(ALIAS);
        encryption.setKeyIdentifierType(WSConstants.BST_DIRECT_REFERENCE);
        encryption.setSymmetricEncAlgorithm(WSConstants.AES_128);
        encryption.setKeyEncAlgo(WSConstants.KEYTRANSPORT_RSA15);
        var keyGenerator = KeyGenerator.getInstance("AES");
        keyGenerator.init(128);
        encryption.build(signing, keyGenerator.generateKey());

        RequestData receiving = request(builder);
        receiving.setSigVerCrypto(decrypting);
        receiving.setDecCrypto(decrypting);
        receiving.setAllowRSA15KeyTransportAlgorithm(true);
        var results = new WSSecurityEngine().processSecurityHeader(document, receiving);
        assertThat(results.getActionResults()).containsKeys(WSConstants.TS, WSConstants.SIGN, WSConstants.ENCR);
        assertThat(document.getElementsByTagNameNS("urn:synthetic-ebs", "result").item(0).getTextContent())
                .isEqualTo("ok");
    }

    @ParameterizedTest
    @CsvSource({Merlin.PREFIX + "," + Merlin.KEYSTORE_PASSWORD,
            Merlin.OLD_PREFIX + "," + Merlin.KEYSTORE_PASSWORD,
            Merlin.PREFIX + "," + Merlin.TRUSTSTORE_PASSWORD,
            Merlin.OLD_PREFIX + "," + Merlin.TRUSTSTORE_PASSWORD})
    void shouldExplainEncryptedPassword_onFirstOutboundProxyCall(String prefix, String passwordProperty)
            throws Exception {
        String ciphertext = "synthetic-secret-ciphertext";
        Path propertiesFile = signaturePropertiesPath(prefix, PASSWORD, DEFAULT_STORE_TYPE);
        EdtClientBuilder builder = builder(propertiesFile);
        builder.setClientKeystoreFilename(propertiesFile.toUri().toString());
        HCValidation proxy = builder.build(HCValidation.class);
        try (var ignored = (java.io.Closeable) proxy) {
            // The deployed client reads the updated properties at the first signing operation.
            updateCryptoProperty(propertiesFile, prefix + passwordProperty, "ENC(" + ciphertext + ")");
            Throwable failure = catchThrowable(() -> proxy.validate(EbsFixtureContracts.request(), "en"));
            assertThat(failure).isInstanceOf(WebServiceException.class)
                    .hasMessageContaining("ENC(...) WS-Security Crypto passwords are not supported")
                    .hasMessageContaining("docs/migration/ebs-without-jasypt.md");
            assertThat(org.apache.commons.lang3.exception.ExceptionUtils.getStackTrace(failure))
                    .doesNotContain(ciphertext);
        }
    }

    @Test
    void shouldDeferSignatureProperties_untilFirstUse() throws Exception {
        Path existingFile = signaturePropertiesPath(Merlin.PREFIX, PASSWORD, DEFAULT_STORE_TYPE);
        EdtClientBuilder builder = builder(existingFile);
        // Keep supporting bare paths containing spaces.
        Path provisionedLater = directory.resolve("provisioned later.properties");
        builder.setClientKeystoreFilename(provisionedLater.toString());

        // Building the client must not require the signature file to exist yet.
        var outbound = builder.crypto();
        Files.copy(existingFile, provisionedLater);

        Crypto crypto = outbound.get();
        assertThat(crypto.getPrivateKey(ALIAS, PASSWORD)).isNotNull();
    }

    @Test
    void shouldReadSignatureProperties_atFirstUseRatherThanClientCreation() throws Exception {
        var file = signaturePropertiesPath(Merlin.PREFIX, "incorrect-initial-password", DEFAULT_STORE_TYPE);
        var outbound = builder(file).crypto();
        updateCryptoProperty(file, Merlin.PREFIX + Merlin.KEYSTORE_PASSWORD, PASSWORD);

        Crypto crypto = outbound.get();
        assertThat(crypto.getPrivateKey(ALIAS, PASSWORD)).isNotNull();
    }

    @Test
    void shouldKeepKeystoreFailure_whenPlaintextPasswordIsWrong() throws Exception {
        EdtClientBuilder builder = builder(Merlin.PREFIX, "incorrect-synthetic-password", DEFAULT_STORE_TYPE);
        Throwable failure = catchThrowable(() -> builder.crypto().get());
        assertThat(failure).isInstanceOf(WebServiceException.class).hasCauseInstanceOf(WSSecurityException.class)
                .hasStackTraceContaining("java.io.IOException");
        assertThat(failure.getMessage()).doesNotContain("ENC(...)");
    }

    @Test
    void shouldRejectEncryptedProperties_withoutExposingCiphertext() throws Exception {
        String ciphertext = "synthetic-secret-ciphertext";
        EdtClientBuilder builder = builder(Merlin.PREFIX, "ENC(" + ciphertext + ")", DEFAULT_STORE_TYPE);
        Throwable failure = catchThrowable(() -> builder.crypto().get());
        assertThat(failure).isInstanceOf(WebServiceException.class);
        assertThat(org.apache.commons.lang3.exception.ExceptionUtils.getStackTrace(failure))
                .doesNotContain(ciphertext);
        assertThat(failure).hasRootCauseInstanceOf(UnsupportedOperationException.class)
                .hasStackTraceContaining("deployment-managed Crypto properties")
                .hasStackTraceContaining("ebs-without-jasypt.md")
                .hasStackTraceContaining("ENC(...)");
    }

    private static void updateCryptoProperty(Path file, String key, String value) throws IOException {
        Properties properties = new Properties();
        try (var in = Files.newInputStream(file)) {
            properties.load(in);
        }
        properties.setProperty(key, value);
        try (var out = Files.newOutputStream(file)) {
            properties.store(out, "Synthetic fixture updated before first use");
        }
    }

    private static EdtClientBuilder builder(String prefix, String storePassword, String storeType) throws Exception {
        return builder(signaturePropertiesPath(prefix, storePassword, storeType));
    }

    private static Path signaturePropertiesPath(String prefix, String storePassword, String storeType) throws Exception {
        Path keystore = KEYSTORES.get(storeType);
        Properties properties = new Properties();
        properties.setProperty(prefix + Merlin.KEYSTORE_TYPE, storeType);
        properties.setProperty(prefix + Merlin.KEYSTORE_FILE, keystore.toString());
        properties.setProperty(prefix + Merlin.KEYSTORE_PASSWORD, storePassword);
        properties.setProperty(prefix + Merlin.TRUSTSTORE_TYPE, storeType);
        properties.setProperty(prefix + Merlin.TRUSTSTORE_FILE, keystore.toString());
        properties.setProperty(prefix + Merlin.TRUSTSTORE_PASSWORD, PASSWORD);
        Path configFile = Files.createTempFile(directory, "crypto-", ".properties");
        try (OutputStream out = Files.newOutputStream(configFile)) {
            properties.store(out, "Synthetic fixture only");
        }
        return configFile;
    }

    private static EdtClientBuilder builder(Path configFile) {
        var config = new EdtClientBuilderConfig();
        config.setServiceUrl("https://localhost:1/synthetic-ebs");
        config.setConformanceKey("synthetic-conformance");
        config.setServiceId("TEST0001");
        config.setKeystoreUser(ALIAS);
        config.setKeystorePassword(PASSWORD);
        config.setUserNameTokenUser("synthetic-user");
        config.setUserNameTokenPassword("synthetic-user-password");
        var builder = new EdtClientBuilder(config);
        builder.setClientKeystoreFilename(configFile.toString());
        return builder;
    }

    private static RequestData request(EdtClientBuilder builder) {
        var request = new RequestData();
        var config = builder.getConfig();
        request.setCallbackHandler(new ClientPasswordCallback(config.getUserNameTokenUser(),
                config.getUserNameTokenPassword(), config.getKeystoreUser(), config.getKeystorePassword()));
        return request;
    }
}
