/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.integration.dhir;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.fhir.api.DHIR;
import org.hl7.fhir.dstu3.model.Bundle;

import javax.net.ssl.HttpsURLConnection;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** The default JSSE context uses the deployment's trust store and client key store, including for mTLS. */
class DhirTransport {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper();

    record Receipt(String transaction, String responseId) { }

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
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getFragment() != null) {
                throw new IllegalArgumentException("Invalid DHIR URL");
            }
            return uri;
        }
    }

    HttpsURLConnection connect(URI endpoint) throws IOException {
        return (HttpsURLConnection) endpoint.toURL().openConnection();
    }

    Receipt submit(Endpoints endpoints, Bundle bundle, String requestId, String email, String token) throws IOException {
        if (email.chars().anyMatch(Character::isISOControl) || token.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid OneID headers");
        }
        byte[] body = DHIR.encodeSubmission(bundle, endpoints.registry().toASCIIString(), requestId)
                .getBytes(StandardCharsets.UTF_8);
        var connection = connect(endpoints.backend());
        try {
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(endpoints.timeoutMillis());
            connection.setReadTimeout(endpoints.timeoutMillis());
            connection.setDoOutput(true);
            connection.setUseCaches(false);
            connection.setFixedLengthStreamingMode(body.length);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("x-oneid-email", email);
            connection.setRequestProperty("x-access-token", token);
            try (var out = connection.getOutputStream()) {
                out.write(body);
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) return null;
            try (var in = connection.getInputStream()) {
                byte[] response = in.readNBytes(MAX_BYTES + 1);
                if (response.length > MAX_BYTES) throw new IOException("DHIR response too large");
                var result = JSON.readTree(response);
                if (result == null || !result.path("code").isIntegralNumber()
                        || !result.path("code").canConvertToInt()) return null;
                int code = result.path("code").asInt();
                if (code < 200 || code >= 300) return null;
                var headers = result.path("headers");
                return new Receipt(headers.path("hialTxId").textValue(), headers.path("client-response-id").textValue());
            }
        } finally {
            connection.disconnect();
        }
    }
}
