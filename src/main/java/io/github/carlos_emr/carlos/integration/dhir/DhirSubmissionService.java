/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.integration.dhir;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.base.Ascii;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.fhir.api.DHIR;
import org.hl7.fhir.dstu3.model.Bundle;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** The default JSSE context uses the deployment's trust store and client key store, including for mTLS. */
class DhirSubmissionService {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * The definite outcome of one submission. An ambiguous outcome is no receipt at all ({@code null}
     * or an {@link IOException}), and the caller keeps its pending claim for reconciliation.
     *
     * @param transaction the gateway transaction id of an accepted bundle
     * @param responseId the registry's response id of an accepted bundle
     * @param rejected the registry's own validation refused the bundle
     * @param delivered false when the bundle certainly never reached the registry
     */
    record Receipt(String transaction, String responseId, boolean rejected, boolean delivered) {
        Receipt(String transaction, String responseId) {
            this(transaction, responseId, false, true);
        }

        Receipt(String transaction, String responseId, boolean rejected) {
            this(transaction, responseId, rejected, true);
        }

        /** Nothing reached the registry, so the same review may be sent again. */
        static Receipt notDelivered() {
            return new Receipt(null, null, false, false);
        }
    }

    record Endpoints(URI backend, URI registry, int timeoutMillis) {
        static Endpoints configured(String base, String registry, String timeout) {
            URI gateway = https(base);
            if (gateway.getQuery() != null) throw new IllegalArgumentException("Invalid gateway");
            String path = base.endsWith("/") ? "api/test" : "/api/test";
            return new Endpoints(URI.create(base + path), https(registry),
                    Math.clamp(Integer.parseInt(timeout), 1, 120) * 1000);
        }

        private static URI https(String value) {
            if (value == null) throw new IllegalArgumentException("Missing DHIR URL");
            URI uri = URI.create(value);
            if (uri.getScheme() == null || !Ascii.equalsIgnoreCase("https", uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getFragment() != null) {
                throw new IllegalArgumentException("Invalid DHIR URL");
            }
            return uri;
        }

        // FindSecBugs IMPROPER_UNICODE: serialize the configured HTTPS registry after host validation.
        // URI.toASCIIString percent-encodes non-ASCII text without case folding the destination.
        @SuppressFBWarnings(value = "IMPROPER_UNICODE",
                justification = "Serialize the validated HTTPS registry as an ASCII URI without case folding")
        String registryUrl() {
            return registry.toASCIIString();
        }
    }

    HttpClient client(Duration timeout) {
        return HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    Receipt submit(Endpoints endpoints, Bundle bundle, String requestId, String email, String token) throws IOException {
        final HttpRequest request;
        final HttpClient http;
        final Duration timeout;
        try {
            if (email.chars().anyMatch(Character::isISOControl) || token.chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("Invalid OneID headers");
            }
            byte[] body = DHIR.encodeSubmission(bundle, endpoints.registryUrl(), requestId)
                    .getBytes(StandardCharsets.UTF_8);
            timeout = Duration.ofMillis(endpoints.timeoutMillis());
            request = HttpRequest.newBuilder(endpoints.backend())
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("x-oneid-email", email)
                    .header("x-access-token", token)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
            http = client(timeout);
        } catch (RuntimeException preparationFailed) {
            // Nothing has been dispatched. The caller can release the claim and restore this review.
            return Receipt.notDelivered();
        }
        // Once sendAsync is invoked, a failure may still mean the registry received the bundle.
        try {
            var pending = http.sendAsync(request,
                    HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), MAX_BYTES));
            HttpResponse<byte[]> response;
            try {
                response = pending.get(endpoints.timeoutMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                pending.cancel(true);
                Thread.currentThread().interrupt();
                throw new IOException("DHIR interrupted");
            } catch (ExecutionException e) {
                pending.cancel(true);
                if (neverConnected(e.getCause())) return Receipt.notDelivered();
                throw new IOException("DHIR submission could not be confirmed");
            } catch (TimeoutException | java.util.concurrent.CancellationException e) {
                pending.cancel(true);
                throw new IOException("DHIR submission could not be confirmed");
            }
            // The gateway checks the caller's ONE ID token before it forwards anything, so a 401 or
            // 403 from it means the registry never saw the bundle.
            if (refusedCaller(response.statusCode())) return Receipt.notDelivered();
            if (response.statusCode() < 200 || response.statusCode() >= 300) return null;
            var result = JSON.readTree(response.body());
            if (result == null || !result.path("code").isIntegralNumber()
                    || !result.path("code").canConvertToInt()) return null;
            int code = result.path("code").asInt();
            // The registry's validation response is definitive. A gateway failure, timeout or
            // ambiguous response must retain the pending claim for reconciliation.
            if (code == 400 || code == 422) return new Receipt(null, null, true);
            // The registry refused the caller before reading the bundle: nothing was recorded.
            if (refusedCaller(code)) return Receipt.notDelivered();
            if (code < 200 || code >= 300) return null;
            var headers = result.path("headers");
            return new Receipt(headers.path("hialTxId").textValue(), headers.path("client-response-id").textValue());
        } finally {
            http.shutdownNow();
        }
    }

    private static boolean refusedCaller(int status) {
        return status == 401 || status == 403;
    }

    /**
     * Whether the request failed before any byte of it could leave this server: the connection was
     * refused, the host was unreachable or unresolvable, the connection attempt timed out, or the TLS
     * handshake failed. A failure after the connection was made may follow a delivered request, so
     * it stays ambiguous.
     */
    static boolean neverConnected(Throwable failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause()) {
            if (cause instanceof java.net.ConnectException
                    || cause instanceof java.net.http.HttpConnectTimeoutException
                    || cause instanceof java.nio.channels.UnresolvedAddressException
                    || cause instanceof javax.net.ssl.SSLHandshakeException) {
                return true;
            }
        }
        return false;
    }
}
