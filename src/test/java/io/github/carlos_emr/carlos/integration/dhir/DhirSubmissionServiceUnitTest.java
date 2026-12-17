/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.integration.dhir;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.hl7.fhir.dstu3.model.Bundle;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import io.github.carlos_emr.carlos.integration.fhir.api.DHIR;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class DhirSubmissionServiceUnitTest extends CarlosUnitTestBase {
    private static final String HOST = "https://example.invalid/registry";
    private final DhirSubmissionService.Endpoints endpoints = DhirSubmissionService.Endpoints.configured(HOST, HOST, "12");

    @ParameterizedTest
    @ValueSource(strings = {"//example.invalid", "http://example.invalid", "https://example.invalid/#ref", "", "https://x@example.invalid"})
    void shouldRejectInvalidUrls_beforePreparingTheMessage(String invalid) {
        assertThatIllegalArgumentException().isThrownBy(() -> DhirSubmissionService.Endpoints.configured(invalid, HOST, "60"));
        assertThatIllegalArgumentException().isThrownBy(() -> DhirSubmissionService.Endpoints.configured(HOST, invalid, "60"));
    }

    @org.junit.jupiter.api.Test
    void shouldAcceptMixedCaseHttps_whenConfiguringTheGateway() {
        var configured = DhirSubmissionService.Endpoints.configured("HtTpS://example.invalid", HOST, "12");
        assertThat(configured.backend().getPath()).isEqualTo("/api/test");
    }

    @Test
    void shouldPreserveCaseAndEscapes_whenEncodingTheRegistryUrl() {
        var configured = DhirSubmissionService.Endpoints.configured(HOST,
                "https://example.invalid/Clinique/Québec%2FEst?site=École", "12");
        assertThat(configured.registryUrl())
                .isEqualTo("https://example.invalid/Clinique/Qu%C3%A9bec%2FEst?site=%C3%89cole");
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 302, 503, 422})
    @SuppressWarnings("unchecked")
    void shouldSendTheExactCompatibilityEnvelope_whenSubmitting(int status) throws Exception {
        var service = spy(new DhirSubmissionService());
        var client = mock(HttpClient.class);
        doReturn(client).when(service).client(Duration.ofSeconds(12));
        HttpResponse<byte[]> reply = mock(HttpResponse.class);
        when(reply.statusCode()).thenReturn(status == 422 ? 200 : status);
        if (status == 200 || status == 422) {
            when(reply.body()).thenReturn(("{\"code\":" + status + ",\"headers\":{\"hialTxId\":\"unit\"}}")
                    .getBytes(StandardCharsets.UTF_8));
        }
        when(client.sendAsync(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<byte[]>>any()))
                .thenReturn(CompletableFuture.completedFuture(reply));
        var bundle = new Bundle().setType(Bundle.BundleType.MESSAGE);
        var receipt = service.submit(endpoints, bundle, "fixture-id", "actor@example.invalid", "unit");
        if (status == 200) assertThat(receipt.transaction()).isEqualTo("unit");
        else if (status == 422) assertThat(receipt.rejected()).isTrue();
        else assertThat(receipt).isNull();
        var sent = org.mockito.ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).sendAsync(sent.capture(), any());
        verify(client).shutdownNow();
        var request = sent.getValue();
        assertThat(request.timeout()).contains(Duration.ofSeconds(12));
        assertThat(request.uri()).isEqualTo(endpoints.backend());
        assertThat(request.method()).isEqualTo("POST");
        var bytes = HttpResponse.BodySubscribers.ofByteArray();
        request.bodyPublisher().orElseThrow().subscribe(new java.util.concurrent.Flow.Subscriber<java.nio.ByteBuffer>() {
            public void onSubscribe(java.util.concurrent.Flow.Subscription subscription) { bytes.onSubscribe(subscription); }
            public void onNext(java.nio.ByteBuffer buffer) { bytes.onNext(java.util.List.of(buffer)); }
            public void onComplete() { bytes.onComplete(); }
            public void onError(Throwable error) { bytes.onError(error); }
        });
        String envelope = new String(bytes.getBody().toCompletableFuture().get(2, TimeUnit.SECONDS), StandardCharsets.UTF_8);
        assertThat(envelope).isEqualTo(DHIR.encodeSubmission(bundle, HOST, "fixture-id"));
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(envelope).path("client-request-id").asText())
                .isEqualTo("fixture-id");
    }

    @SuppressWarnings("unchecked")
    private DhirSubmissionService replying(int status, String body) {
        var service = spy(new DhirSubmissionService());
        var client = mock(HttpClient.class);
        doReturn(client).when(service).client(Duration.ofSeconds(12));
        HttpResponse<byte[]> reply = mock(HttpResponse.class);
        when(reply.statusCode()).thenReturn(status);
        if (body != null) when(reply.body()).thenReturn(body.getBytes(StandardCharsets.UTF_8));
        when(client.sendAsync(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<byte[]>>any()))
                .thenReturn(CompletableFuture.completedFuture(reply));
        return service;
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403})
    void shouldReportNotDelivered_whenGatewayOrRegistryRefusesTheCaller(int status) throws Exception {
        var bundle = new Bundle().setType(Bundle.BundleType.MESSAGE);
        var byGateway = replying(status, null).submit(endpoints, bundle, "id", "actor", "token");
        var byRegistry = replying(200, "{\"code\":" + status + "}").submit(endpoints, bundle, "id", "actor", "token");
        for (var receipt : java.util.List.of(byGateway, byRegistry)) {
            assertThat(receipt.delivered()).isFalse();
            assertThat(receipt.rejected()).isFalse();
            assertThat(receipt.transaction()).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {500, 502, 504})
    void shouldKeepTheOutcomeUnknown_whenGatewayFailsAfterAcceptingTheRequest(int status) throws Exception {
        var bundle = new Bundle().setType(Bundle.BundleType.MESSAGE);
        assertThat(replying(status, null).submit(endpoints, bundle, "id", "actor", "token")).isNull();
        assertThat(replying(200, "{\"code\":" + status + "}").submit(endpoints, bundle, "id", "actor", "token")).isNull();
    }

    @Test
    void shouldReportNotDelivered_whenConnectionCannotBeMade() throws Exception {
        var service = spy(new DhirSubmissionService());
        var client = mock(HttpClient.class);
        doReturn(client).when(service).client(Duration.ofSeconds(12));
        when(client.sendAsync(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<byte[]>>any()))
                .thenReturn(CompletableFuture.failedFuture(new java.net.ConnectException("synthetic")))
                .thenReturn(CompletableFuture.failedFuture(new java.io.IOException("wrapped",
                        new java.net.http.HttpConnectTimeoutException("synthetic"))))
                .thenReturn(CompletableFuture.failedFuture(new javax.net.ssl.SSLHandshakeException("synthetic")))
                .thenReturn(CompletableFuture.failedFuture(new java.io.IOException("connection reset")));
        var bundle = new Bundle().setType(Bundle.BundleType.MESSAGE);
        for (int attempt = 0; attempt < 3; attempt++) {
            assertThat(service.submit(endpoints, bundle, "id", "actor", "token").delivered()).isFalse();
        }
        assertThatIOException().isThrownBy(() -> service.submit(endpoints, bundle, "id", "actor", "token"));
        verify(client, times(4)).shutdownNow();
    }

    @Test
    void shouldTreatOnlyPreConnectionFailures_asNeverSent() {
        assertThat(DhirSubmissionService.neverConnected(null)).isFalse();
        assertThat(DhirSubmissionService.neverConnected(new java.net.http.HttpTimeoutException("request"))).isFalse();
        assertThat(DhirSubmissionService.neverConnected(new java.net.SocketException("reset"))).isFalse();
        assertThat(DhirSubmissionService.neverConnected(new IllegalStateException("x",
                new java.nio.channels.UnresolvedAddressException()))).isTrue();
    }

    @Test
    void shouldCancelAStalledRequest_whenDeadlineExpires() {
        var service = spy(new DhirSubmissionService());
        var client = mock(HttpClient.class);
        doReturn(client).when(service).client(Duration.ofMillis(5));
        var pending = new CompletableFuture<HttpResponse<byte[]>>();
        when(client.sendAsync(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<byte[]>>any()))
                .thenReturn(pending);
        var fast = new DhirSubmissionService.Endpoints(endpoints.backend(), endpoints.registry(), 5);
        var message = new Bundle().setType(Bundle.BundleType.MESSAGE);
        assertThatIOException().isThrownBy(() -> service.submit(fast, message, "id", "actor", "token"));
        assertThat(pending.isCancelled()).isTrue();
        verify(client).shutdownNow();
    }

    @Test
    void shouldDisableRedirects_whenConstructingTheClient() {
        try (var client = new DhirSubmissionService().client(Duration.ofSeconds(3))) {
            assertThat(client.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
            assertThat(client.connectTimeout()).contains(Duration.ofSeconds(3));
        }
    }

    @Test
    void shouldRejectInvalidHeader_beforeConnecting() throws Exception {
        var transport = spy(new DhirSubmissionService());
        var bundle = new Bundle();
        assertThat(transport.submit(endpoints, bundle, "id", "a", "bad\r")).isEqualTo(DhirSubmissionService.Receipt.notDelivered());
        org.mockito.Mockito.verify(transport, org.mockito.Mockito.never()).client(org.mockito.ArgumentMatchers.any());
    }
}
