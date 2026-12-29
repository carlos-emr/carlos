/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import java.io.IOException;
import java.math.BigInteger;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.google.common.io.Closer;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EbsHttpsTestFixture.GatewayReply;
import io.github.carlos_emr.carlos.integration.ebs.client.ng.EbsHttpsTestFixture.ReplyHeader;
import io.github.carlos_emr.carlos.integration.mchcv.HCValidationResult;
import io.github.carlos_emr.carlos.integration.mchcv.OnlineHCValidator;
import java.io.Closeable;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.xml.namespace.QName;
import jakarta.xml.soap.SOAPConstants;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.UploadData;
import ca.ontario.health.hcv.HCValidation;
import ca.ontario.health.hcv.Requests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Real builder, TLS, WS-Security and MTOM exchanges with an independent synthetic peer. */
@Tag("unit")
@Tag("mcedt")
@Isolated("Temporarily supplies synthetic JVM key and trust stores and a proxy selector")
@Timeout(30)
class EdtClientBuilderTransportUnitTest {
    private static final List<BigInteger> RESOURCE_IDS = List.of(BigInteger.ONE);
    private final Requests hcvRequest = EbsFixtureContracts.request();
    @TempDir static Path keyDirectory;
    @TempDir Path temporaryDirectory;
    private static EbsHttpsTestFixture.Keys keys;
    private final Closer ports = Closer.create();
    private EbsHttpsTestFixture peer;

    @BeforeAll
    static void createKeys() throws Exception {
        keys = EbsHttpsTestFixture.createKeys(keyDirectory);
    }

    @BeforeEach
    void setUp() throws Exception {
        peer = new EbsHttpsTestFixture(keys, false);
    }

    @AfterEach
    void tearDown() throws IOException {
        try {
            ports.close();
        } finally {
            if (peer != null) peer.close();
        }
    }

    @Test
    void shouldRejectInvalidOntarioPayloads_againstArchivedSchemas() throws Exception {
        EbsOperationChecks.rejectMalformedXml();
    }

    @Test
    void shouldValidateHcv_withSignedEncryptedSoap() throws Exception {
        HCValidation client = client(HCValidation.class);
        EbsOperationChecks.validation(client, peer);
        peer.assertHealthy();
        assertThat(peer.requests).hasSize(2);
    }

    @Test
    void shouldRejectUnknownMandatoryReplyHeaders_forThisClientAndNextActor() throws Exception {
        var hcv = client(HCValidation.class);
        var edt = client(EDTDelegate.class);
        var code = new QName(EbsHttpsTestFixture.SOAP, "MustUnderstand");
        peer.replyHeader = new ReplyHeader(true, null);
        assertThatThrownBy(() -> hcv.validate(hcvRequest, "en"))
                .isInstanceOfSatisfying(SOAPFaultException.class,
                        fault -> assertThat(fault.getFault().getFaultCodeAsQName()).isEqualTo(code));
        peer.replyHeader = new ReplyHeader(true, SOAPConstants.URI_SOAP_ACTOR_NEXT);
        assertThatThrownBy(() -> edt.download(RESOURCE_IDS))
                .isInstanceOfSatisfying(SOAPFaultException.class,
                        fault -> assertThat(fault.getFault().getFaultCodeAsQName()).isEqualTo(code));
        peer.assertHealthy();
        assertReplaysReleased();
    }

    @Test
    void shouldKeepResultsAndDeclaredFaults_forOptionalOrOtherActorHeaders() throws Exception {
        var hcv = client(HCValidation.class);
        for (var header : List.of(new ReplyHeader(false, null), new ReplyHeader(true, "urn:fixture:other"))) {
            peer.replyHeader = header;
            EbsOperationChecks.validation(hcv, peer);
        }
        peer.assertHealthy();
        assertReplaysReleased();
    }

    @Test
    void shouldReadSignedSoap_withEmptyHttpContentTypeParameter() throws Exception {
        peer.mode = EbsHttpsTestFixture.Mode.EMPTY_HTTP_PARAMETER;

        var types = client(EDTDelegate.class).getTypeList();

        peer.assertHealthy();
        assertThat(types.getData().getFirst().getDescriptionFr()).isEqualTo("Synthétique");
        assertReplaysReleased();
    }

    @Test
    void shouldReadUtf8BomOnSignedResponses_withPlainSoapAndMtom() throws Exception {
        peer.prependUtf8Bom = true;
        var validation = client(HCValidation.class).validate(hcvRequest, "en");
        assertThat(validation.getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);

        peer.mode = EbsHttpsTestFixture.Mode.MULTIPLE_DOWNLOAD_FILES;
        var files = client(EDTDelegate.class).download(List.of(BigInteger.ONE, BigInteger.TWO)).getData();
        assertThat(files).hasSize(2);
        assertThat(files.getFirst().getContent()).containsExactly(EbsHttpsTestFixture.PAYLOAD);
        assertThat(files.getLast().getContent()).containsExactly(EbsHttpsTestFixture.SECOND_PAYLOAD);
        peer.assertHealthy();
        assertReplaysReleased();
    }

    @Test
    void shouldStopBeforeSending_whenConfiguredSigningAliasIsMissing() throws Exception {
        var builder = builder(peer.address(), true);
        builder.getConfig().setKeystoreUser("missing-fixture-alias");
        var client = configure(builder.build(EDTDelegate.class), keys);

        assertThatThrownBy(() -> client.download(RESOURCE_IDS))
                .isInstanceOf(SOAPFaultException.class)
                .hasMessageContaining("EBS security processing failed");
        peer.assertHealthy();
        assertThat(peer.requests).isEmpty();
        assertReplaysReleased();
    }

    @Test
    void shouldFailLocally_whenTheProviderCannotCreateASigningFault() throws Exception {
        var builder = builder(peer.address(), true);
        builder.getConfig().setKeystoreUser("missing-fixture-alias");
        var client = configure(builder.build(EDTDelegate.class), keys);
        var failure = new SOAPException("synthetic provider failure");

        try (var factories = mockStatic(SOAPFactory.class, CALLS_REAL_METHODS)) {
            factories.when(SOAPFactory::newInstance).thenThrow(failure);
            assertThatThrownBy(() -> client.download(RESOURCE_IDS))
                    .isInstanceOf(WebServiceException.class)
                    .hasMessage("EBS security processing failed")
                    .hasCause(failure);
        }
        peer.assertHealthy();
        assertThat(peer.requests).isEmpty();
        assertReplaysReleased();
    }

    private OnlineHCValidator onlineValidator() {
        OnlineHCValidator validator;
        try (var properties = mockStatic(CarlosProperties.class)) {
            var configuration = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(configuration);
            validator = new OnlineHCValidator();
        }
        validator.getBuilder().setConfig(builder(peer.address(), false).getConfig());
        return validator;
    }

    @Test
    void shouldReportTransportFailureWithoutInvalidatingTheCard_whenGatewayReturnsNonSoapData() throws Exception {
        try (var restore = isolateTlsProperties()) {
            System.setProperty("javax.net.ssl.trustStore", keyDirectory.resolve("client.p12").toString());
            System.setProperty("javax.net.ssl.trustStoreType", "PKCS12");
            System.setProperty("javax.net.ssl.trustStorePassword", EbsHttpsTestFixture.PASSWORD);
            var validator = onlineValidator();
            validator.getBuilder().setClientKeystoreFilename(keys.clientProperties().toUri().toString());

            for (var reply : List.of(new GatewayReply(200, "text/plain", "Service unavailable"),
                    new GatewayReply(500, "text/plain", "Service unavailable"),
                    new GatewayReply(200, "text/html", "<!DOCTYPE html><html>Unavailable</html>"),
                    new GatewayReply(500, "Text/HTML; charset=UTF-8", "<!doctype html><html>Outage</html>"),
                    new GatewayReply(500, "text/xml", "<error>Service unavailable</error>"))) {
                peer.gatewayReply = reply;
                // Batch callers see the transport failure. A single card has no Ministry decision.
                assertThatThrownBy(() -> validator.validate(hcvRequest, "en")).as(reply.toString())
                        .isInstanceOf(WebServiceException.class).isNotInstanceOf(SOAPFaultException.class)
                        .hasMessage("Unable to read EBS SOAP envelope").hasNoCause();
                var result = validator.validate("1234567890", "AB");
                assertNotChecked(result);
                assertThat(result.getEbsFault()).as(reply.toString()).isNull();
            }

            peer.gatewayReply = new GatewayReply(500, "text/xml", "<s:Envelope");
            var malformed = validator.validate("1234567890", "AB");
            assertNotChecked(malformed);
            assertThat(malformed.getEbsFault().getCode()).endsWith(":Server");
            peer.gatewayReply = null;
            peer.mode = EbsHttpsTestFixture.Mode.ENCRYPTED_SOAP_FAULT;
            var fault = validator.validate("1234567890", "AB");
            assertNotChecked(fault);
            assertThat(fault.getEbsFault().getMessage()).isEqualTo("synthetic service fault");
            peer.assertHealthy();
            assertThat(peer.requests).hasSize(12);
        }
    }

    private static void assertNotChecked(HCValidationResult result) {
        assertThat(result.isChecked()).isFalse();
        assertThat(result.isValid()).isFalse();
        assertThat(result.getResponseCode()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"unknown-alias, Client", "absent-alias, Server", "empty-alias, Server",
            "absent-token-user, Server", "absent-token-password, Server", "absent-service-id, Server",
            "absent-conformance-key, Server", "absent-audit-id, Server",
            "unconfigured-properties, Client", "missing-properties, Client", "malformed-properties, Server",
            "missing-store, Client", "malformed-store, Client", "wrong-password, Client", "encrypted-setting, Client"})
    void shouldReturnHcvFault_whenSigningConfigurationIsUnusable(String scenario, String faultCode) throws Exception {
        var validator = onlineValidator();
        var config = validator.getBuilder().getConfig();
        if (!scenario.equals("unconfigured-properties")) {
            validator.getBuilder().setClientKeystoreFilename(signingProperties(scenario, config).toUri().toString());
        }

        var result = validator.validate("0000000000", "ZZ");

        assertNotChecked(result);
        assertThat(result.getEbsFault().getCode()).endsWith(":" + faultCode);
        if (scenario.equals("encrypted-setting")) {
            assertThat(result.getEbsFault().getMessage()).contains("docs/migration/ebs-without-jasypt.md")
                    .doesNotContain("synthetic-value");
        } else {
            assertThat(result.getEbsFault().getMessage()).isEqualTo("EBS security processing failed");
        }
        peer.assertHealthy();
        assertThat(peer.requests).isEmpty();
    }

    private Path signingProperties(String scenario, EdtClientBuilderConfig config) throws IOException {
        Path file = temporaryDirectory.resolve("signing.properties");
        var properties = new Properties();
        try (var input = Files.newInputStream(keys.clientProperties())) {
            properties.load(input);
        }
        String prefix = "org.apache.wss4j.crypto.merlin.keystore.";
        Path store = temporaryDirectory.resolve("synthetic.p12");
        switch (scenario) {
            case "unknown-alias" -> config.setKeystoreUser("missing-fixture-alias");
            case "absent-alias" -> config.setKeystoreUser(null);
            case "empty-alias" -> config.setKeystoreUser("");
            case "absent-token-user" -> config.setUserNameTokenUser(null);
            case "absent-token-password" -> config.setUserNameTokenPassword(null);
            case "absent-service-id" -> config.setServiceId(null);
            case "absent-conformance-key" -> config.setConformanceKey(null);
            case "absent-audit-id" -> config.setAuditId(null);
            case "missing-properties" -> { return file; }
            case "malformed-properties" -> { return Files.writeString(file, "key=\\uZZZZ"); }
            case "missing-store", "malformed-store" -> {
                if (scenario.equals("malformed-store")) Files.writeString(store, "invalid fixture");
                properties.setProperty(prefix + "file", store.toUri().toString());
            }
            case "wrong-password" -> properties.setProperty(prefix + "password", "wrong-fixture-password");
            case "encrypted-setting" -> properties.setProperty(prefix + "password", "ENC(synthetic-value)");
            default -> throw new IllegalArgumentException(scenario);
        }
        try (var output = Files.newOutputStream(file)) {
            properties.store(output, "Synthetic HCV signing configuration");
        }
        return file;
    }

    @Test
    void shouldKeepPortIdentity_whenBuilderConfigurationChanges() throws Exception {
        var builder = builder(peer.address(), false);
        var client = configure(builder.build(HCValidation.class), keys);

        var config = builder.getConfig();
        config.setServiceId("TEST0002");
        config.setAuditId("second-audit");
        config.setConformanceKey("second-conformance");
        config.setUserNameTokenUser("second-user");
        config.setUserNameTokenPassword("second-password");
        config.setKeystoreUser("second-alias");
        config.setKeystorePassword("second-key-password");

        // The peer requires the original business headers, account password and signing key.
        EbsOperationChecks.validation(client, peer);
        peer.assertHealthy();
    }

    @Test
    void shouldIsolateHcvPorts_withIndependentEndpointsAndSigningKeys() throws Exception {
        var first = client(HCValidation.class);
        var otherKeys = EbsHttpsTestFixture.createKeys(temporaryDirectory);
        try (var other = new EbsHttpsTestFixture(otherKeys, false)) {
            var builder = builder(other.address(), false);
            builder.setClientKeystoreFilename(otherKeys.clientProperties().toUri().toString());
            var second = configure(builder.build(HCValidation.class), otherKeys);
            assertThat(context(first)).isNotSameAs(context(second));
            EbsOperationChecks.validation(second, other);
            EbsOperationChecks.validation(first, peer);
            other.assertHealthy();
            peer.assertHealthy();
        }
    }

    @ParameterizedTest
    @ValueSource(classes = {HCValidation.class, EDTDelegate.class})
    void shouldRefuseInvalidEndpoints_beforeCachingThePort(Class<?> contract) {
        for (String address : new String[]{null, "", "http://example.invalid", "https:/missing-host",
                "https://example.invalid/private path"}) {
            var config = new EdtClientBuilderConfig();
            config.setServiceUrl(address);
            assertThatThrownBy(() -> new EdtClientBuilder(config).build(contract))
                    .isInstanceOf(WebServiceException.class)
                    .hasMessage("Configure an absolute HTTPS URL for the Ontario service").hasNoCause();
        }
        assertThat(peer.requests).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(classes = {HCValidation.class, EDTDelegate.class})
    void shouldRefuseUnrecognisedPort_beforeSending(Class<?> contract) {
        var builder = builder(peer.address(), false);
        assertThatThrownBy(() -> builder.build(contract, new javax.xml.namespace.QName("fixture")))
                .isInstanceOf(WebServiceException.class).hasMessageContaining("Unknown Ontario SOAP port");
        assertThat(peer.requests).isEmpty();
    }

    private void upload(EDTDelegate client) throws Exception {
        UploadData upload = new UploadData();
        upload.setContent(EbsHttpsTestFixture.PAYLOAD);
        upload.setDescription("synthetic");
        upload.setResourceType("fixture");
        EbsOperationChecks.receipt(client.upload(List.of(upload)), ca.ontario.health.edt.ResourceStatus.UPLOADED);
        assertReplaysReleased();
    }

    @Test
    void shouldSignInlineUpload_whenMtomDisabled() throws Exception {
        EDTDelegate client = client(EDTDelegate.class, peer.address(), false);
        upload(client);
        EbsHttpsTestFixture.Request request = peer.requests.element();
        assertThat(request.multipart()).isFalse();
        assertThat(request.attachments()).isEmpty();
        assertThat(Base64.getDecoder().decode(request.inlineContent())).containsExactly(EbsHttpsTestFixture.PAYLOAD);
        peer.assertHealthy();
    }

    @Test
    void shouldNotRepeatUpload_whenPeerDisconnectsAfterAcceptingRequest() throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        peer.mode = EbsHttpsTestFixture.Mode.DROP_REPLY;

        assertThatThrownBy(() -> upload(client)).isInstanceOf(WebServiceException.class);

        peer.assertHealthy();
        assertThat(peer.requests).extracting(EbsHttpsTestFixture.Request::operation).containsExactly("upload");
        assertReplaysReleased();
    }

    @Test
    void shouldExchangeMtom_withSignedUploadAndEncryptedDownload() throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        upload(client);
        EbsHttpsTestFixture.Request request = peer.requests.element();
        assertThat(request.multipart()).isTrue();
        assertThat(request.attachments()).hasSize(1);
        assertThat(request.attachments().getFirst()).containsExactly(EbsHttpsTestFixture.PAYLOAD);
        var result = client.download(RESOURCE_IDS);
        assertThat(result.getAuditID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        assertThat(result.getData()).hasSize(1);
        assertThat(result.getData().getFirst().getContent()).containsExactly(EbsHttpsTestFixture.PAYLOAD);
        assertThat(result.getData().getFirst().getResult().getCode()).isEqualTo("IEDTS0001");
        assertThat(peer.sentEncryptedAttachment).isTrue();
        EbsOperationChecks.mailbox(client, peer);
        peer.assertHealthy();
        assertReplaysReleased();
        assertThat(temporaryDirectory).as("response attachment caches are released").isEmptyDirectory();
    }

    @ParameterizedTest
    @EnumSource(value = EbsHttpsTestFixture.Mode.class, names = {"NORMAL", "SIGNED_ONLY"})
    void shouldVerifyCompleteAttachmentSignature_includingMimeHeaders(EbsHttpsTestFixture.Mode mode) throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        peer.mode = mode;
        peer.signAttachmentWithDisposition = true;

        var result = client.download(RESOURCE_IDS);

        peer.assertHealthy();
        assertThat(peer.sentEncryptedAttachment).isEqualTo(mode == EbsHttpsTestFixture.Mode.NORMAL);
        assertThat(result.getData().getFirst().getContent()).containsExactly(EbsHttpsTestFixture.PAYLOAD);
        assertReplaysReleased();
    }

    @ParameterizedTest
    @EnumSource(value = EbsHttpsTestFixture.Mode.class,
            names = {"UNQUOTED_START", "MISSING_START_INFO", "EMPTY_HTTP_PARAMETER", "COMPLETE_SIGNATURE"})
    void shouldDownloadEncryptedAttachment_withMimeVariants(EbsHttpsTestFixture.Mode mode) throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        peer.mode = mode;

        var result = client.download(RESOURCE_IDS);

        peer.assertHealthy();
        assertThat(peer.sentEncryptedAttachment).isTrue();
        assertThat(result.getData().getFirst().getContent()).containsExactly(EbsHttpsTestFixture.PAYLOAD);
        assertReplaysReleased();
    }

    @ParameterizedTest
    @ValueSource(strings = {"synthetic%2Bdownload@fixture", "synthetic+download@fixture"})
    void shouldResolveEncryptedAttachmentOnce_withEscapedOrLiteralPlus(String id) throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        peer.firstAttachmentId = id;

        var result = client.download(RESOURCE_IDS);

        assertThat(peer.sentEncryptedAttachment).isTrue();
        assertThat(result.getData().getFirst().getContent()).containsExactly(EbsHttpsTestFixture.PAYLOAD);
        peer.mode = EbsHttpsTestFixture.Mode.TAMPERED_ATTACHMENT;
        assertThatThrownBy(() -> client.download(RESOURCE_IDS)).isInstanceOf(SOAPFaultException.class);
        peer.assertHealthy();
        assertReplaysReleased();
    }

    @Test
    void shouldReleaseResponseCaches_withMultipleEncryptedFiles() throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        peer.mode = EbsHttpsTestFixture.Mode.MULTIPLE_DOWNLOAD_FILES;
        context(client).put(EbsSoapClient.REQUEST_TIMEOUT, 10000);

        var result = client.download(List.of(BigInteger.ONE, BigInteger.TWO));

        assertThat(result.getData()).hasSize(2);
        assertThat(result.getData().getFirst().getResourceID()).isEqualTo(BigInteger.ONE);
        assertThat(result.getData().getFirst().getContent()).containsExactly(EbsHttpsTestFixture.PAYLOAD);
        assertThat(result.getData().getLast().getResourceID()).isEqualTo(BigInteger.TWO);
        assertThat(result.getData().getLast().getContent()).containsExactly(EbsHttpsTestFixture.SECOND_PAYLOAD);
        assertThat(peer.sentEncryptedAttachment).isTrue();
        peer.assertHealthy();
        assertReplaysReleased();
        assertThat(temporaryDirectory).isEmptyDirectory();
    }

    @ParameterizedTest
    @EnumSource(value = EbsHttpsTestFixture.Mode.class, names = {
            "UNSIGNED", "TAMPERED_SIGNATURE", "UNTRUSTED_SIGNER", "EXPIRED", "TAMPERED_ATTACHMENT",
            "DUPLICATE_ATTACHMENT", "DUPLICATE_HEADER"})
    void shouldRejectInvalidSecurity_withEncryptedMtom(EbsHttpsTestFixture.Mode mode) throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        peer.mode = mode;
        assertThatThrownBy(() -> client.download(RESOURCE_IDS))
                .isInstanceOf(SOAPFaultException.class);
        peer.assertHealthy();
        assertThat(peer.requests).hasSize(1);
        assertReplaysReleased();
        peer.mode = EbsHttpsTestFixture.Mode.NORMAL;
        assertThat(client.download(RESOURCE_IDS).getData().getFirst().getContent())
                .containsExactly(EbsHttpsTestFixture.PAYLOAD);
        assertReplaysReleased();
    }

    @ParameterizedTest
    @EnumSource(value = EbsHttpsTestFixture.Mode.class, names = {"STALLED_HEADERS", "STALLED_BODY"})
    void shouldAbortStalledResponse_withSocketReadTimeout(EbsHttpsTestFixture.Mode mode) throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        // Warm TLS, crypto and the endpoint before imposing a short read timeout.
        client.download(RESOURCE_IDS);
        long existingSpills;
        try (var files = Files.list(temporaryDirectory)) { existingSpills = files.count(); }
        context(client).put(EbsSoapClient.REQUEST_TIMEOUT, 500);
        peer.mode = mode;
        assertThatThrownBy(() -> client.download(RESOURCE_IDS))
                .isInstanceOf(WebServiceException.class)
                .isNotInstanceOf(SOAPFaultException.class)
                .satisfies(error -> assertThat(hasCause(error, SocketTimeoutException.class)).isTrue());
        assertReplaysReleased();
        try (var files = Files.list(temporaryDirectory)) {
            assertThat(files.count()).as("stalled read must not leak a partial replay").isEqualTo(existingSpills);
        }
        peer.assertHealthy();
        peer.mode = EbsHttpsTestFixture.Mode.NORMAL;
        context(client).put(EbsSoapClient.REQUEST_TIMEOUT, 3000);
        assertThat(client.download(RESOURCE_IDS).getData().getFirst().getContent())
                .containsExactly(EbsHttpsTestFixture.PAYLOAD);
        assertReplaysReleased();
    }

    @Test
    void shouldRejectTruncatedResponse_withoutReturningPartialData() throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        peer.mode = EbsHttpsTestFixture.Mode.TRUNCATED;
        assertThatThrownBy(() -> client.download(RESOURCE_IDS)).isInstanceOf(WebServiceException.class);
        peer.assertHealthy();
        assertThat(peer.requests).as("truncation follows peer request verification").hasSize(1);
        try (var files = Files.list(temporaryDirectory)) { assertThat(files).isEmpty(); }
    }

    @ParameterizedTest
    @EnumSource(value = EbsHttpsTestFixture.Mode.class, names = {"SOAP_FAULT", "ENCRYPTED_SOAP_FAULT"})
    void shouldReleaseReplay_withSignedServerSoapFault(EbsHttpsTestFixture.Mode mode) throws Exception {
        HCValidation client = client(HCValidation.class);
        peer.mode = mode;
        assertThatThrownBy(() -> client.validate(hcvRequest, "en"))
                .isInstanceOf(SOAPFaultException.class).hasMessageContaining("synthetic service fault");
        peer.assertHealthy();
        assertReplaysReleased();
        try (var files = Files.list(temporaryDirectory)) { assertThat(files).isEmpty(); }
        peer.mode = EbsHttpsTestFixture.Mode.NORMAL;
        assertThat(client.validate(hcvRequest, "en").getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        assertReplaysReleased();
    }

    @ParameterizedTest
    @EnumSource(value = EbsHttpsTestFixture.Mode.class, names = {"SOAP_FAULT", "ENCRYPTED_SOAP_FAULT"})
    void shouldClearAttachments_withMultipartServerFault(EbsHttpsTestFixture.Mode mode) throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        peer.mode = mode;
        assertThatThrownBy(() -> client.download(RESOURCE_IDS))
                .isInstanceOf(SOAPFaultException.class).hasMessageContaining("synthetic service fault");
        peer.assertHealthy();
        assertReplaysReleased();
        assertThat(temporaryDirectory).isEmptyDirectory();
        peer.mode = EbsHttpsTestFixture.Mode.NORMAL;
        assertThat(client.download(RESOURCE_IDS).getData().getFirst().getContent())
                .containsExactly(EbsHttpsTestFixture.PAYLOAD);
        assertReplaysReleased();
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 500})
    void shouldRejectUnverifiedSuccessAndFaultBodies_andReleaseTheReplay(int status) throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        String payload = status == 200 ? "<downloadResponse xmlns='http://edt.health.ontario.ca/'/>"
                : "<s:Fault><faultcode>s:Server</faultcode><faultstring>Untrusted message</faultstring></s:Fault>";
        peer.gatewayReply = new GatewayReply(status, "text/xml", "<s:Envelope xmlns:s='"
                + EbsHttpsTestFixture.SOAP + "'><s:Body>" + payload + "</s:Body></s:Envelope>");
        assertThatThrownBy(() -> client.download(RESOURCE_IDS)).isInstanceOf(SOAPFaultException.class)
                .hasMessage("EBS security processing failed");
        peer.assertHealthy();
        assertReplaysReleased();
        peer.gatewayReply = null;
        assertThat(client.download(RESOURCE_IDS).getData().getFirst().getContent())
                .containsExactly(EbsHttpsTestFixture.PAYLOAD);
        assertReplaysReleased();
    }

    @Test
    void shouldAcceptProgressingDownload_beyondOneReadTimeout() throws Exception {
        EDTDelegate client = client(EDTDelegate.class);
        client.download(RESOURCE_IDS);
        context(client).put(EbsSoapClient.REQUEST_TIMEOUT, 1000);
        peer.mode = EbsHttpsTestFixture.Mode.PROGRESSING_BODY;
        long started = System.nanoTime();
        assertThat(client.download(RESOURCE_IDS).getData().getFirst().getContent())
                .containsExactly(EbsHttpsTestFixture.PAYLOAD);
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isGreaterThan(1000);
        peer.assertHealthy();
        assertReplaysReleased();
    }

    @ParameterizedTest
    @ValueSource(strings = {"TLSv1.2", "TLSv1.3"})
    void shouldNegotiateSupportedTls_withExplicitProtocol(String protocol) throws Exception {
        HCValidation client = client(HCValidation.class);
        var tls = SSLContext.getInstance(protocol);
        tls.init(null, keys.trust(), null);
        context(client).put(EbsSoapClient.SSL_SOCKET_FACTORY, tls.getSocketFactory());
        assertThat(client.validate(hcvRequest, "en").getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        assertThat(peer.negotiatedProtocol).isEqualTo(protocol);
        peer.assertHealthy();
    }

    @Test
    void shouldConsultClinicProxySelector_forOntarioEndpoint() throws Exception {
        var client = client(EDTDelegate.class);
        var endpoint = URI.create(peer.address() + "/ebs");
        var previous = ProxySelector.getDefault();
        var selector = mock(ProxySelector.class);
        when(selector.select(endpoint)).thenReturn(List.of(Proxy.NO_PROXY));
        try {
            ProxySelector.setDefault(selector);
            client.download(RESOURCE_IDS);
        } finally {
            ProxySelector.setDefault(previous);
        }
        verify(selector, atLeastOnce()).select(endpoint);
        peer.assertHealthy();
    }

    @Test
    void shouldConsultJvmProxySelector_forConfiguredEbsEndpoint() throws Exception {
        var client = client(HCValidation.class);
        var endpoint = URI.create(peer.address() + "/ebs");
        var selector = mock(ProxySelector.class);
        when(selector.select(endpoint)).thenReturn(List.of(Proxy.NO_PROXY));
        // Keep the selector scoped to this invocation and send only to the loopback peer.
        try (var defaults = mockStatic(ProxySelector.class)) {
            defaults.when(ProxySelector::getDefault).thenReturn(selector);
            assertThat(client.validate(hcvRequest, "en").getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        }
        verify(selector).select(endpoint);
        peer.assertHealthy();
    }

    @Test
    void shouldRejectEndpointOverride_beforeContactingEitherPeer() throws Exception {
        HCValidation client = client(HCValidation.class);
        var settings = context(client);
        try (var other = new EbsHttpsTestFixture(keys, false)) {
            settings.put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, other.address() + "/ebs");
            assertThatThrownBy(() -> client.validate(hcvRequest, "en")).isInstanceOf(WebServiceException.class);
            assertThat(peer.requests).isEmpty();
            assertThat(other.requests).isEmpty();
            other.assertHealthy();
        }
        settings.put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, peer.address() + "/ebs");
        assertThat(client.validate(hcvRequest, "en").getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        peer.assertHealthy();
    }

    @Test
    void shouldVerifyServerIdentity_withScopedTransport() throws Exception {
        HCValidation client = client(HCValidation.class);
        var trusted = context(client).remove(EbsSoapClient.SSL_SOCKET_FACTORY);
        assertThatThrownBy(() -> client.validate(hcvRequest, "en")).isInstanceOf(WebServiceException.class);
        context(client).put(EbsSoapClient.SSL_SOCKET_FACTORY, trusted);
        var wrongName = client(HCValidation.class, peer.address().replace("localhost", "127.0.0.1"));
        assertThatThrownBy(() -> wrongName.validate(hcvRequest, "en")).isInstanceOf(WebServiceException.class);
        assertThat(peer.requests).isEmpty();
        assertThat(client.validate(hcvRequest, "en").getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        peer.assertHealthy();
    }

    @Test
    void shouldRequireClientCertificate_withMutualTls() throws Exception {
        peer.close();
        peer = new EbsHttpsTestFixture(keys, true);
        HCValidation client = client(HCValidation.class);
        assertThatThrownBy(() -> client.validate(hcvRequest, "en")).isInstanceOf(WebServiceException.class);
        assertThat(peer.requests).isEmpty();
        var tls = SSLContext.getInstance("TLS");
        tls.init(keys.clientIdentity(), keys.trust(), null);
        context(client).put(EbsSoapClient.SSL_SOCKET_FACTORY, tls.getSocketFactory());
        assertThat(client.validate(hcvRequest, "en").getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        peer.assertHealthy();
    }

    @ParameterizedTest
    @ValueSource(strings = {"file", "home", "classpath"})
    void shouldPresentJvmClientCertificate_withoutReplacingThePortSocketFactory(String source) throws Exception {
        peer.close();
        peer = new EbsHttpsTestFixture(keys, true);
        var defaults = HttpsURLConnection.getDefaultSSLSocketFactory();
        try (var restore = isolateTlsProperties()) {
            for (String store : List.of("javax.net.ssl.keyStore", "javax.net.ssl.trustStore")) {
                System.setProperty(store, keyDirectory.resolve("client.p12").toString());
                System.setProperty(store + "Type", "PKCS12");
                System.setProperty(store + "Password", EbsHttpsTestFixture.PASSWORD);
            }
            if ("home".equals(source)) {
                Files.copy(keyDirectory.resolve("client.p12"), temporaryDirectory.resolve(".keystore"));
                System.clearProperty("javax.net.ssl.keyStore");
            } else if ("classpath".equals(source)) {
                var thread = Thread.currentThread();
                var previous = thread.getContextClassLoader();
                var loader = restore.register(new URLClassLoader(new URL[]{keyDirectory.toUri().toURL()}, previous));
                restore.register(() -> thread.setContextClassLoader(previous));
                thread.setContextClassLoader(loader);
                System.setProperty("javax.net.ssl.keyStore", "client.p12");
            }
            var client = builder(peer.address(), false).build(HCValidation.class);
            try (var ignored = (Closeable) client) {
                assertThat(client.validate(hcvRequest, "en").getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
            }
            assertThat(peer.requests).hasSize(1);
            peer.assertHealthy();
            assertThat(HttpsURLConnection.getDefaultSSLSocketFactory()).isSameAs(defaults);
        }
    }

    @Test
    void shouldKeepOptionalIdentityOptional_whenDefaultStoreIsUnusable() throws Exception {
        var builder = builder(peer.address(), false);
        try (var restore = isolateTlsProperties()) {
            Files.writeString(temporaryDirectory.resolve(".keystore"), "unrelated file");
            try (var ignored = (Closeable) builder.build(HCValidation.class)) {
                assertThat(peer.requests).isEmpty();
            }
            System.clearProperty("user.home");
            try (var ignored = (Closeable) builder.build(HCValidation.class)) {
                assertThat(peer.requests).isEmpty();
            }
            System.setProperty("javax.net.ssl.keyStore", "");
            try (var ignored = (Closeable) builder.build(HCValidation.class)) {
                assertThat(peer.requests).isEmpty();
            }
        }
    }

    @Test
    void shouldRejectUnusableJvmIdentity_beforeCallingOntario() throws Exception {
        var builder = builder(peer.address(), true);
        try (var restore = isolateTlsProperties()) {
            var client = builder.build(EDTDelegate.class);
            try (var ignored = (Closeable) client) {
                assertThat(context(client)).containsKey(EbsSoapClient.SSL_SOCKET_FACTORY);
            }
            System.setProperty("javax.net.ssl.keyStore", keyDirectory.resolve("missing.p12").toString());
            assertThatThrownBy(() -> builder.build(EDTDelegate.class)).isInstanceOf(WebServiceException.class)
                    .hasMessage("Unable to initialize EBS client identity");
            System.setProperty("javax.net.ssl.keyStore", keyDirectory.resolve("client.p12").toString());
            System.setProperty("javax.net.ssl.keyStoreType", "PKCS12");
            System.setProperty("javax.net.ssl.keyStorePassword", EbsHttpsTestFixture.PASSWORD);
            System.setProperty("javax.net.ssl.keyPassword", "invalid-synthetic-key");
            assertThatThrownBy(() -> builder.build(EDTDelegate.class)).isInstanceOf(WebServiceException.class)
                    .hasMessage("Unable to initialize EBS client identity").hasNoCause();
            assertThat(peer.requests).isEmpty();
        }
    }

    private Closer isolateTlsProperties() {
        var restore = Closer.create();
        for (String key : List.of("user.home", "javax.net.ssl.keyStore", "javax.net.ssl.keyStoreType",
                "javax.net.ssl.keyStorePassword", "javax.net.ssl.keyPassword",
                "javax.net.ssl.trustStore", "javax.net.ssl.trustStoreType", "javax.net.ssl.trustStorePassword")) {
            String previous = System.clearProperty(key);
            restore.register(() -> {
                if (previous == null) System.clearProperty(key);
                else System.setProperty(key, previous);
            });
        }
        System.setProperty("user.home", temporaryDirectory.toString());
        return restore;
    }

    @Test
    void shouldKeepOtherClientsOnDefaultTransport_withScopedSettings() throws Exception {
        var systemFactory = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory();
        HCValidation client = client(HCValidation.class);
        assertThat(client.validate(hcvRequest, "en").getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        assertThat(javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory()).isSameAs(systemFactory);
        assertThat(context(client).get(EbsSoapClient.SSL_SOCKET_FACTORY)).isNotSameAs(systemFactory);
        peer.assertHealthy();
    }

    @Test
    void shouldAcceptSignedOnlyReply_whenNoEncryptedKeyIsPresent() throws Exception {
        HCValidation client = client(HCValidation.class);
        peer.mode = EbsHttpsTestFixture.Mode.SIGNED_ONLY;
        assertThat(client.validate(hcvRequest, "en").getAuditUID()).isEqualTo(EbsHttpsTestFixture.AUDIT);
        peer.assertHealthy();
        assertReplaysReleased();
    }

    @Test
    void shouldExchangeConcurrentDownloads_withIndependentClients() throws Exception {
        Path unrelated = Files.writeString(temporaryDirectory.resolve("unrelated.tmp"), "synthetic unrelated file");
        List<EDTDelegate> ports = new ArrayList<>();
        for (int i = 0; i < 4; i++) ports.add(client(EDTDelegate.class));
        assertThat(context(ports.getFirst())).isNotSameAs(context(ports.getLast()));
        List<Callable<Boolean>> work = new ArrayList<>();
        for (EDTDelegate port : ports) work.add(() -> {
            for (int i = 0; i < 2; i++) {
                assertThat(port.download(RESOURCE_IDS).getData().getFirst().getContent())
                        .containsExactly(EbsHttpsTestFixture.PAYLOAD);
            }
            return true;
        });
        try (var workers = Executors.newFixedThreadPool(4)) {
            for (var result : workers.invokeAll(work)) assertThat(result.get()).isTrue();
        }
        assertThat(peer.requests).hasSize(8);
        peer.assertHealthy();
        try (var files = Files.list(temporaryDirectory)) {
            assertThat(files).as("unrelated file survives cleanup of concurrent responses").containsExactly(unrelated);
        }
        assertThat(Files.readString(unrelated)).isEqualTo("synthetic unrelated file");
    }

    private void assertReplaysReleased() {
        assertThat(temporaryDirectory).as("response cache released").isEmptyDirectory();
    }

    private static boolean hasCause(Throwable error, Class<? extends Throwable> type) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) return true;
        }
        return false;
    }

    private static java.util.Map<String, Object> context(Object client) {
        return ((EbsSoapClient<?>) client).getRequestContext();
    }

    private <T> T client(Class<T> contract) throws Exception {
        return client(contract, peer.address());
    }

    private <T> T client(Class<T> contract, String address) throws Exception {
        return client(contract, address, contract == EDTDelegate.class);
    }

    private EdtClientBuilder builder(String address, boolean mtom) {
        EdtClientBuilderConfig config = new EdtClientBuilderConfig();
        config.setServiceUrl(address + "/ebs");
        config.setConformanceKey("fixture-conformance");
        config.setAuditId("fixture-audit");
        config.setServiceId("TEST0001");
        config.setKeystoreUser("client");
        config.setKeystorePassword(EbsHttpsTestFixture.PASSWORD);
        config.setUserNameTokenUser("synthetic-user");
        config.setUserNameTokenPassword(EbsHttpsTestFixture.TOKEN_PASSWORD);
        config.setMtomEnabled(mtom);
        EdtClientBuilder builder = new EdtClientBuilder(config);
        builder.setClientKeystoreFilename(keys.clientProperties().toUri().toString());
        return builder;
    }

    private <T> T client(Class<T> contract, String address, boolean mtom) throws Exception {
        return configure(builder(address, mtom).build(contract), keys);
    }

    private <T> T configure(T port, EbsHttpsTestFixture.Keys identity) throws Exception {
        ports.register((Closeable) port);
        var tls = SSLContext.getInstance("TLS");
        tls.init(null, identity.trust(), null);
        var settings = context(port);
        assertThat(settings).containsEntry(EbsSoapClient.CONNECT_TIMEOUT, 100_000)
                .containsEntry(EbsSoapClient.REQUEST_TIMEOUT, 240_000);
        settings.put(EbsSoapClient.SSL_SOCKET_FACTORY, tls.getSocketFactory());
        settings.put(EbsSoapClient.CONNECT_TIMEOUT, 5_000);
        settings.put(EbsSoapClient.REQUEST_TIMEOUT, 5_000);
        settings.put("attachment-directory", temporaryDirectory.toString());
        settings.put("attachment-memory-threshold", 128);
        return port;
    }
}
