/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Shared strict JSON and bounded loopback transport for agent adapters. */
final class ClinicalSummaryAgentProtocol {
    static final int VERSION = 1;
    static final int MAX_REQUEST_BYTES = 60000;
    /**
     * Smallest per-request budget an adapter may be configured with.
     *
     * <p>The generation prompt is a fixed cost paid on every request, so the budget must leave room
     * for clinical text beside it. Below this floor a note can be too large to fit yet smaller than
     * the pipeline's 1024-character split threshold, which makes it unprocessable rather than merely
     * slow. Rejecting such a budget when the adapter is configured surfaces that as a configuration
     * error instead of a generation failure on whichever chart happens to contain a mid-sized note.
     */
    static final int MIN_REQUEST_BYTES = 16000;
    static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;
    static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private ClinicalSummaryAgentProtocol() { }

    static int timeoutMillis(String configured) {
        int seconds = Integer.parseInt(configured);
        if (seconds < 1 || seconds > 1800) {
            throw new IllegalArgumentException("Agent timeout must be between 1 and 1800 seconds");
        }
        return seconds * 1000;
    }

    static void validateConnection(int port, int timeoutMs) {
        if (port < 1 || port > 65535 || timeoutMs < 1 || timeoutMs > 1800000) {
            throw new IllegalArgumentException("Invalid agent connection configuration");
        }
    }

    static JsonNode post(int port, String path, byte[] body, int timeoutMs) throws IOException {
        return exchange(port, path, body, timeoutMs);
    }

    static JsonNode get(int port, String path, int timeoutMs) throws IOException {
        return exchange(port, path, null, timeoutMs);
    }

    /** Provider grammar omits document evidence uniqueness; the host validator enforces it. */
    static ObjectNode providerWireSchema(JsonNode request) {
        ObjectNode schema = request.get("output_schema").deepCopy();
        if ("single-document-summary".equals(request.path("workflow").asText())) {
            JsonNode evidence = schema.at("/properties/points/items/properties/evidence");
            if (!evidence.isObject() || !evidence.path("uniqueItems").isBoolean()
                    || !evidence.get("uniqueItems").booleanValue()) {
                throw new IllegalArgumentException("Expected canonical document evidence uniqueness");
            }
            ((ObjectNode) evidence).remove("uniqueItems");
        }
        return schema;
    }

    private static JsonNode exchange(int port, String path, byte[] body, int timeoutMs) throws IOException {
        validateConnection(port, timeoutMs);
        if (!path.matches("/[A-Za-z0-9/_-]+") || (body != null && body.length > MAX_REQUEST_BYTES)) {
            throw new IllegalArgumentException("Invalid agent path or oversized request");
        }
        return throughGate(SummaryLaneGate.shared(), path, body, timeoutMs,
                (left, permit) -> send(port, path, body, left, permit));
    }

    /** One model call made under the gate: {@code leftMs} is its time left after the wait; {@code permit} is null for a call that does not generate. */
    @FunctionalInterface
    interface GatedCall {
        JsonNode call(int leftMs, SummaryLaneGate.Permit permit) throws IOException;
    }

    /**
     * Runs {@code call} under {@code gate}, for every transport that reaches a model: the loopback agents here and the clinic AI
     * machine ({@link ClinicAiExchange}). A call that makes the model generate waits its turn at the one gate (interactive
     * first; background calls are cancelled for a clinician). Model listings and /api/show do not occupy the model and pass
     * straight through. The call registers its own cancel hook on the permit, since only it knows how to close its connection.
     */
    static JsonNode throughGate(SummaryLaneGate gate, String path, byte[] body, int timeoutMs, GatedCall call)
            throws IOException {
        long waitStarted = System.nanoTime();
        SummaryLaneGate.Permit permit = generates(path, body) ? admit(gate, timeoutMs) : null;
        // One budget for the wait and the call together: time spent queued at the gate comes off the read timeout, so a
        // queued call never runs to twice its configured timeout.
        int left = (int) Math.max(1, timeoutMs - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - waitStarted));
        try {
            return call.call(left, permit);
        } catch (IOException failure) {
            // A background call whose connection the gate closed reports that, not "agent unavailable".
            if (permit != null && permit.cancelled()) throw new SummaryLaneGate.ModelCallCancelledException();
            throw failure;
        } finally {
            if (permit != null) permit.close();
        }
    }

    /** Whether a call occupies the model: every POST except the model-information lookup. */
    static boolean generates(String path, byte[] body) {
        return body != null && !"/api/show".equals(path);
    }

    private static SummaryLaneGate.Permit admit(SummaryLaneGate gate, int timeoutMs) throws IOException {
        try {
            // The wait counts against the call's own timeout and the generation's time left, never beyond either.
            return gate.acquire(GenerationDeadline.clamp(timeoutMs));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new java.io.InterruptedIOException("Interrupted while waiting for the AI model");
        }
    }

    // FindSecBugs URLCONNECTION_SSRF_FD: the host is always 127.0.0.1; the port is validated and the path limited to
    // /[A-Za-z0-9/_-]+ (by the caller above), from code constants or server configuration; no proxy and no redirects, so no
    // request can choose the target.
    @SuppressFBWarnings(value = "URLCONNECTION_SSRF_FD", justification = "loopback-only host; validated configured port and character-limited path; no proxy or redirects")
    static JsonNode send(int port, String path, byte[] body, int timeoutMs, SummaryLaneGate.Permit permit)
            throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + path)
                .toURL().openConnection(Proxy.NO_PROXY);
        // Closing the connection is how the gate stops a background call in flight. Before the connection opens,
        // disconnect() does nothing (the JDK then connects and sends as usual), so a cancel that lands that early is
        // caught by the two checks below instead: one before anything is sent, one before the body is written.
        if (permit != null) permit.onCancel(connection::disconnect);
        throwIfCancelled(permit);
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(3000);
        // Under a generation deadline the call never outlives it: the read timeout is cut to the time left (#3630 F3).
        connection.setReadTimeout(GenerationDeadline.clamp(timeoutMs));
        connection.setRequestMethod(body == null ? "GET" : "POST");
        if (body != null) {
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
        }
        try {
            if (body != null) {
                try (var output = connection.getOutputStream()) {
                    // The connection is open now, so a cancel from here on closes it; one that came while it opened
                    // stops the call before the server has a body to generate from.
                    throwIfCancelled(permit);
                    output.write(body);
                }
            }
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw rejection(connection, status);
            }
            try (InputStream input = connection.getInputStream()) {
                // Read in chunks so a body that trickles in cannot outlast the generation deadline: a read timeout
                // limits each read, not the whole body.
                java.io.ByteArrayOutputStream collected = new java.io.ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int read;
                while ((read = input.read(chunk, 0, (int) Math.min(chunk.length, MAX_RESPONSE_BYTES + 1L - collected.size()))) > 0) {
                    collected.write(chunk, 0, read);
                    if (collected.size() > MAX_RESPONSE_BYTES) {
                        throw new IOException("Agent response too large");
                    }
                    GenerationDeadline.check();
                }
                return JSON.readTree(collected.toByteArray());
            }
        } finally {
            connection.disconnect();
        }
    }

    private static void throwIfCancelled(SummaryLaneGate.Permit permit) throws SummaryLaneGate.ModelCallCancelledException {
        if (permit != null && permit.cancelled()) throw new SummaryLaneGate.ModelCallCancelledException();
    }

    /**
     * A non-200 answer as an exception. Two fixed answers a gateway gives (422 {@code prescreen_failed}, 504 {@code deadline})
     * become a {@link ClinicalSummaryAgentRefusedException} so the clinician is told the real reason; every other status, and
     * any body that is not exactly one of them, stays the generic rejection. At most 1 KiB of the error body is read, and
     * nothing of it is kept.
     */
    private static IOException rejection(HttpURLConnection connection, int status) {
        if (status == 422 || status == 504) {
            try (InputStream error = connection.getErrorStream()) {
                if (error != null) {
                    byte[] bytes = error.readNBytes(1025);
                    if (bytes.length <= 1024) {
                        ClinicalSummaryAgentRefusedException refused =
                                ClinicalSummaryAgentRefusedException.fromGatewayAnswer(status, JSON.readTree(bytes));
                        if (refused != null) return refused;
                    }
                }
            } catch (IOException | RuntimeException unreadable) {
                // An unreadable error body is just a rejection.
            }
        }
        return new IOException("Agent request rejected");
    }

    static String resource(String name) throws IOException {
        try (InputStream input = ClinicalSummaryAgentProtocol.class.getResourceAsStream("/clinical/summary/" + name)) {
            if (input == null) throw new IOException("Missing agent contract resource");
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static void exactFields(JsonNode object, Set<String> expected) {
        Set<String> actual = new HashSet<>();
        if (object == null || !object.isObject()) throw new IllegalArgumentException("Expected agent object");
        object.fieldNames().forEachRemaining(actual::add);
        if (!expected.equals(actual)) throw new IllegalArgumentException("Unexpected agent fields");
    }
}
