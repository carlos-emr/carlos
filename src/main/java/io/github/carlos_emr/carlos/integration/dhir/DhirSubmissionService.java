/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.integration.dhir;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.base.Ascii;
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

    record Receipt(String transaction, String responseId, boolean rejected) {
        Receipt(String transaction, String responseId) {
            this(transaction, responseId, false);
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
    }

    HttpClient client(Duration timeout) {
        return HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    Receipt submit(Endpoints endpoints, Bundle bundle, String requestId, String email, String token) throws IOException {
        if (email.chars().anyMatch(Character::isISOControl) || token.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid OneID headers");
        }
        byte[] body = DHIR.encodeSubmission(bundle, endpoints.registry().toASCIIString(), requestId)
                .getBytes(StandardCharsets.UTF_8);
        Duration timeout = Duration.ofMillis(endpoints.timeoutMillis());
        var request = HttpRequest.newBuilder(endpoints.backend())
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("x-oneid-email", email)
                .header("x-access-token", token)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        var http = client(timeout);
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
            } catch (TimeoutException | ExecutionException | java.util.concurrent.CancellationException e) {
                pending.cancel(true);
                throw new IOException("DHIR submission could not be confirmed");
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) return null;
            var result = JSON.readTree(response.body());
            if (result == null || !result.path("code").isIntegralNumber()
                    || !result.path("code").canConvertToInt()) return null;
            int code = result.path("code").asInt();
            // The registry's validation response is definitive. A gateway failure, timeout or
            // ambiguous response must retain the pending claim for reconciliation.
            if (code == 400 || code == 422) return new Receipt(null, null, true);
            if (code < 200 || code >= 300) return null;
            var headers = result.path("headers");
            return new Receipt(headers.path("hialTxId").textValue(), headers.path("client-response-id").textValue());
        } finally {
            http.shutdownNow();
        }
    }
}
