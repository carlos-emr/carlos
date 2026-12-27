/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Adapted from EdtClientBuilderTransportUnitTest.java.
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.UploadData;
import ca.ontario.health.hcv.HCValidation;
import ca.ontario.health.hcv.HCValidationService;
import com.sun.xml.ws.developer.JAXWSProperties;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.WebServiceException;

import javax.net.ssl.SSLContext;

import java.math.BigInteger;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.util.List;
import com.google.common.io.Closer;
import java.io.Closeable;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static io.github.carlos_emr.carlos.integration.ebs.client.ng.EbsHttpsTestFixture.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Exercise the generated Ontario ports against the independent synthetic peer. */
@Tag("unit")
@Tag("mcedt")
class OntarioEbsContractUnitTest {

    @Test
    void shouldExchangeAllOperations_withGeneratedOntarioPorts(@TempDir Path dir) throws Exception {
        EbsOperationChecks.rejectMalformedXml();
        var keys = EbsHttpsTestFixture.createKeys(dir);
        try (var peer = new EbsHttpsTestFixture(keys, true); var ports = Closer.create()) {
            var tls = SSLContext.getInstance("TLS");
            tls.init(keys.clientIdentity(), keys.trust(), null);
            var builder = new EdtClientBuilder(configuration(peer));
            builder.setClientKeystoreFilename(keys.clientProperties().toUri().toString());
            var hcv = configure(ports, tls, builder.build(HCValidation.class));
            var secondary = configure(ports, tls, builder.build(HCValidation.class, HCValidationService.HCValidationPort1));
            builder.getConfig().setMtomEnabled(true);
            var edt = configure(ports, tls, builder.build(EDTDelegate.class));
            // Reusing the builder for another identity must not change existing ports.
            String originalService = builder.getConfig().getServiceId();
            builder.getConfig().setServiceId("TEST0002");
            var context = ((BindingProvider) edt).getRequestContext();
            var cache = Files.createDirectory(dir.resolve("attachments"));
            context.put("attachment-directory", cache.toString());
            context.put("attachment-memory-threshold", 128);
            try {
                EbsOperationChecks.validation(hcv, peer);
                EbsOperationChecks.validation(secondary, peer);
                builder.getConfig().setServiceId(originalService);
                var upload = new UploadData();
                upload.setContent(PAYLOAD);
                upload.setDescription("synthetic");
                upload.setResourceType("fixture");
                EbsOperationChecks.receipt(edt.upload(List.of(upload)), ca.ontario.health.edt.ResourceStatus.UPLOADED);
                var request = peer.requests.stream().filter(item -> "upload".equals(item.operation())).findFirst().orElseThrow();
                assertThat(request.multipart()).isTrue();
                assertThat(request.attachments()).hasSize(1);
                assertThat(request.attachments().getFirst()).containsExactly(PAYLOAD);
                var download = edt.download(List.of(BigInteger.ONE));
                assertThat(download.getAuditID()).isEqualTo(AUDIT);
                assertThat(download.getData().getFirst().getContent()).containsExactly(PAYLOAD);
                assertThat(download.getData().getFirst().getResult().getCode()).isEqualTo("IEDTS0001");
                assertThat(peer.sentEncryptedAttachment).isTrue();
                EbsOperationChecks.mailbox(edt, peer);
                peer.mode = Mode.MULTIPLE_DOWNLOAD_FILES;
                var multiple = edt.download(List.of(BigInteger.ONE, BigInteger.TWO));
                assertThat(multiple.getData()).hasSize(2);
                assertThat(multiple.getData().getFirst().getContent()).containsExactly(PAYLOAD);
                assertThat(multiple.getData().getLast().getContent()).containsExactly(SECOND_PAYLOAD);
                for (Mode mode : List.of(Mode.UNSIGNED, Mode.TAMPERED_SIGNATURE, Mode.UNTRUSTED_SIGNER,
                        Mode.EXPIRED, Mode.TAMPERED_ATTACHMENT)) {
                    peer.mode = mode;
                    assertThatThrownBy(() -> edt.download(List.of(BigInteger.ONE))).as(mode.name())
                            .isInstanceOf(WebServiceException.class).hasMessageContaining("EBS security processing failed");
                }
                for (Mode mode : List.of(Mode.SOAP_FAULT, Mode.ENCRYPTED_SOAP_FAULT)) {
                    peer.mode = mode;
                    assertThatThrownBy(() -> hcv.validate(EbsFixtureContracts.request(), "en")).as(mode.name())
                            .isInstanceOf(jakarta.xml.ws.soap.SOAPFaultException.class)
                            .hasMessageContaining("synthetic service fault");
                    assertThatThrownBy(() -> edt.download(List.of(BigInteger.ONE))).as(mode.name())
                            .isInstanceOf(jakarta.xml.ws.soap.SOAPFaultException.class)
                            .hasMessageContaining("synthetic service fault");
                }
                peer.mode = Mode.NORMAL;
                context.put("carlos.mcedt.response-max-size", 1024);
                assertThatThrownBy(() -> edt.download(List.of(BigInteger.ONE)))
                        .isInstanceOf(WebServiceException.class).hasMessageContaining("configured limit");
                context.remove("carlos.mcedt.response-max-size");
                context.put(JAXWSProperties.REQUEST_TIMEOUT, 750);
                for (Mode mode : List.of(Mode.STALLED_HEADERS, Mode.STALLED_BODY)) {
                    peer.mode = mode;
                    assertThatThrownBy(() -> edt.download(List.of(BigInteger.ONE))).as(mode.name())
                            .isInstanceOf(WebServiceException.class).hasRootCauseInstanceOf(SocketTimeoutException.class);
                }
                context.put(JAXWSProperties.REQUEST_TIMEOUT, 5000);
                peer.mode = Mode.TRUNCATED;
                assertThatThrownBy(() -> edt.download(List.of(BigInteger.ONE))).as("truncation")
                        .isInstanceOf(WebServiceException.class);
                peer.mode = Mode.NORMAL;
                assertThat(edt.download(List.of(BigInteger.ONE)).getData().getFirst().getContent()).containsExactly(PAYLOAD);
                assertThat(peer.requests).hasSize(28);
                assertThat(cache).isEmptyDirectory();
                peer.mode = Mode.PROGRESSING_BODY;
                context.put(JAXWSProperties.REQUEST_TIMEOUT, 1000);
                long started = System.nanoTime();
                assertThat(edt.download(List.of(BigInteger.ONE)).getData().getFirst().getContent()).containsExactly(PAYLOAD);
                assertThat(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isGreaterThan(1000);
                assertThat(cache).isEmptyDirectory();
                peer.mode = Mode.NORMAL;
                var unrelated = Files.writeString(cache.resolve("unrelated.txt"), "unrelated fixture");
                try (var workers = java.util.concurrent.Executors.newFixedThreadPool(4)) {
                    var jobs = new java.util.ArrayList<java.util.concurrent.Callable<Boolean>>();
                    for (int i = 0; i < 4; i++) {
                        var client = configure(ports, tls, builder.build(EDTDelegate.class));
                        var scoped = ((BindingProvider) client).getRequestContext();
                        scoped.put("attachment-directory", cache.toString());
                        scoped.put("attachment-memory-threshold", 128);
                        jobs.add(() -> {
                            for (int j = 0; j < 2; j++) {
                                var data = client.download(List.of(BigInteger.ONE)).getData().getFirst().getContent();
                                assertThat(data).containsExactly(PAYLOAD);
                            }
                            return true;
                        });
                    }
                    for (var job : workers.invokeAll(jobs)) assertThat(job.get()).isTrue();
                    assertThat(Files.readString(unrelated)).isEqualTo("unrelated fixture");
                } finally {
                    Files.deleteIfExists(unrelated);
                }
                assertThat(peer.requests).hasSize(37);
                assertThat(cache).isEmptyDirectory();
            } finally {
                peer.assertHealthy();
            }
        }
    }

    private static <T> T configure(Closer ports, SSLContext tls, T client) {
        ports.register((Closeable) client);
        ((BindingProvider) client).getRequestContext().put(JAXWSProperties.SSL_SOCKET_FACTORY, tls.getSocketFactory());
        return client;
    }

    private static EdtClientBuilderConfig configuration(EbsHttpsTestFixture peer) {
        var config = new EdtClientBuilderConfig();
        config.setServiceUrl(peer.address() + "/ebs");
        config.setConformanceKey("fixture-conformance");
        config.setAuditId("fixture-audit");
        config.setServiceId("TEST0001");
        config.setKeystoreUser("client");
        config.setKeystorePassword(PASSWORD);
        config.setUserNameTokenUser("synthetic-user");
        config.setUserNameTokenPassword(TOKEN_PASSWORD);
        return config;
    }
}
