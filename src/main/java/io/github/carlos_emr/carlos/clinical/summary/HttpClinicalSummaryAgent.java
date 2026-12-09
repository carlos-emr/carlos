/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.Set;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.*;

/** Framework-neutral bridge to an operator-configured agent service on numeric loopback. */
public final class HttpClinicalSummaryAgent implements ClinicalSummaryAgent {
    /** The request field a host sets to {@link #PRESCREEN_REQUIRED} to get the pre-screen's counts back as proof. */
    public static final String PRESCREEN_FIELD = "prescreen";
    public static final String PRESCREEN_REQUIRED = "required";
    private final int port;
    private final String path;
    private final String name;
    private final int timeoutMs;
    private final int requestBytes;
    private final boolean chartCoverageAudit;
    private final Exchange exchange;

    /**
     * Where a request goes: the numeric-loopback service by default, or the clinic AI machine over mutual TLS
     * ({@link ClinicAiExchange}), which checks the machine's health before every send. The protocol checks below are the same.
     */
    interface Exchange {
        JsonNode post(String path, byte[] body, int timeoutMs) throws IOException;
    }

    public HttpClinicalSummaryAgent(int port, String path, String name, int timeoutMs) {
        this(port, path, name, timeoutMs, MIN_REQUEST_BYTES);
    }

    public HttpClinicalSummaryAgent(int port, String path, String name, int timeoutMs, int requestBytes) {
        this(port, path, name, timeoutMs, requestBytes, false);
    }

    HttpClinicalSummaryAgent(int port, String path, String name, int timeoutMs, int requestBytes, boolean chartCoverageAudit) {
        this(port, path, name, timeoutMs, requestBytes, chartCoverageAudit,
                (operation, body, timeout) -> ClinicalSummaryAgentProtocol.post(port, operation, body, timeout));
    }

    HttpClinicalSummaryAgent(int port, String path, String name, int timeoutMs, int requestBytes, boolean chartCoverageAudit,
            Exchange exchange) {
        this.chartCoverageAudit = chartCoverageAudit;
        this.exchange = java.util.Objects.requireNonNull(exchange);
        validateConnection(port, timeoutMs);
        if (requestBytes < MIN_REQUEST_BYTES || requestBytes > MAX_REQUEST_BYTES) {
            throw new IllegalArgumentException("Invalid HTTP agent request budget");
        }
        if (path == null || !path.matches("/[A-Za-z0-9/_-]+") || name == null || name.isBlank()
                || name.length() > 160 || name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid HTTP agent configuration");
        }
        this.port = port;
        this.path = path;
        this.name = name;
        this.timeoutMs = timeoutMs;
        this.requestBytes = requestBytes;
    }

    @Override
    public String displayName() { return name + " via agent API v1"; }

    /** Only the dedicated chart-update orchestration attests to coverage; older services may omit it. */
    @Override
    public boolean providesChartCoverageAudit() { return chartCoverageAudit; }

    @Override
    public int requestBytes() { return requestBytes; }

    /** This adapter can prove the pre-screen ran, provided the service answers the counts (see {@link #generate}). */
    @Override
    public boolean screensDocuments() { return true; }

    @Override
    public JsonNode generate(JsonNode request) throws IOException {
        // The agent API carries the canonical schema. Any provider grammar projection belongs
        // to the configured backend; the host still validates its returned output locally.
        JsonNode response = exchange.post(path, JSON.writeValueAsBytes(request), timeoutMs);
        if (PRESCREEN_REQUIRED.equals(request.path(PRESCREEN_FIELD).asText(null))) {
            // The host asked for proof that the document was screened: an answer without it (an older or different
            // service) is refused, and the proof must be exactly the four counts, not a claim of any other shape.
            if (!validPrescreenCounts(response.get(PRESCREEN_FIELD))) {
                throw new ClinicalSummaryAgentRefusedException(ClinicalSummaryAgentRefusedException.Kind.PRESCREEN_NOT_CONFIRMED);
            }
            exactFields(response, Set.of("contract_version", "request_id", "status", "output", PRESCREEN_FIELD));
        } else {
            exactFields(response, Set.of("contract_version", "request_id", "status", "output"));
        }
        if (!response.path("contract_version").isIntegralNumber()
                || !response.get("contract_version").equals(request.get("contract_version"))
                || !request.get("request_id").equals(response.path("request_id"))
                || !"completed".equals(response.path("status").asText())) {
            throw new IOException("Mismatched or incomplete agent response");
        }
        return response.get("output");
    }

    /**
     * The pre-screen's counts as a gateway proves them: an object of exactly {@code sentences}, {@code calls}, {@code flagged}
     * and {@code wrapped}, each a non-negative integer, with at least one sentence screened in at least one classifier call (a
     * document with text always has a sentence, so a proof of zero sentences or zero calls proves nothing and is refused), and no
     * more flagged sentences than sentences. It is the service's own claim: its shape is checked here, not its truth.
     */
    static boolean validPrescreenCounts(JsonNode counts) {
        if (counts == null || !counts.isObject() || counts.size() != 4) return false;
        for (String key : new String[] {"sentences", "calls", "flagged", "wrapped"}) {
            JsonNode value = counts.get(key);
            if (value == null || !value.isIntegralNumber() || !value.canConvertToInt() || value.asInt() < 0) return false;
        }
        int sentences = counts.get("sentences").asInt();
        return sentences >= 1 && counts.get("calls").asInt() >= 1 && counts.get("flagged").asInt() <= sentences;
    }

    @Override
    public JsonNode repair(JsonNode request) throws IOException {
        JsonNode response = exchange.post(path + "/repair", JSON.writeValueAsBytes(request), timeoutMs);
        if (response == null) return null;  // An agent without the repair operation answers nothing usable.
        exactFields(response, Set.of("contract_version", "request_id", "status", "statements"));
        if (!request.get("contract_version").equals(response.path("contract_version"))
                || !request.get("request_id").equals(response.path("request_id"))
                || !"completed".equals(response.path("status").asText())) {
            throw new IOException("Mismatched or incomplete agent repair response");
        }
        return response;
    }
}
