/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * Sends to the clinic AI machine only while it reports itself as the configured local model (design v2, section 4).
 *
 * <p>Before every request the machine's {@code /health} must say: the clinic gateway, local mode, the local Ollama upstream,
 * the configured model and digest, the configured gateway code hash, the pre-screen on, and real text permitted (which the
 * gateway derives from its own configuration and verified loopback transport, never from a request). The code hash is the
 * {@code code_sha256} the gateway's {@code /health} reports and the M8 freeze records: its code, prompts and schemas. Pinning
 * it catches drift on the machine after the freeze (an update and a restart), not a hostile gateway; the SPKI pin is what
 * proves which machine answers. A passing report is trusted for
 * {@link #HEALTH_SECONDS}; a failing or unreachable one is never cached, and nothing is sent. The report is a claim by the
 * pinned machine, so it proves configuration, not behaviour: the pin proves which machine answers.
 *
 * <p>Every send that makes the model generate goes through {@link SummaryLaneGate}, like the loopback agents, so the clinic
 * machine serves clinicians first and background summaries only when no clinician waits.
 */
final class ClinicAiExchange implements HttpClinicalSummaryAgent.Exchange {
    static final int HEALTH_SECONDS = 60;
    static final String UNAVAILABLE = "The clinic AI machine is not available or not set up for local summaries";
    static final String SERVICE = "carlos-clinic-ai-gateway";
    static final String UPSTREAM = "ollama-local";
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");
    private static final int HEALTH_TIMEOUT_MS = 5000;

    /** The machine's health report: {@link ClinicAiTransport#get} in service, a stub in tests. */
    interface Health {
        JsonNode read(int timeoutMs) throws IOException;
    }

    /**
     * The send itself: {@link ClinicAiTransport#post} in service, a stub in tests. {@code permit} is the call's place at the model
     * gate (null for a call that does not generate); the send registers how to stop its request on it.
     */
    interface Send {
        JsonNode post(String path, byte[] body, int timeoutMs, SummaryLaneGate.Permit permit) throws IOException;
    }

    private final Health health;
    private final Send send;
    private final SummaryLaneGate gate;
    private final String model;
    private final String digest;
    private final String gatewayCode;
    private final boolean prescreenFence;
    private final LongSupplier clockMillis;
    private final Object lock = new Object();
    private long healthyUntil = Long.MIN_VALUE;

    ClinicAiExchange(ClinicAiTransport transport, String model, String digest, String gatewayCode, String prescreenFence) {
        this(timeout -> transport.get("/health", timeout), transport::post, model, digest, gatewayCode, prescreenFence,
                System::currentTimeMillis);
    }

    ClinicAiExchange(Health health, Send send, String model, String digest, String gatewayCode, String prescreenFence,
            LongSupplier clockMillis) {
        this(health, send, model, digest, gatewayCode, prescreenFence, clockMillis, SummaryLaneGate.shared());
    }

    ClinicAiExchange(Health health, Send send, String model, String digest, String gatewayCode, String prescreenFence,
            LongSupplier clockMillis, SummaryLaneGate gate) {
        if (model == null || model.isBlank() || model.length() > 200 || model.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid clinic AI model name");
        }
        if (digest == null || !DIGEST.matcher(digest).matches()) {
            throw new IllegalArgumentException("The clinic AI model digest must be 64 lower-case hex characters");
        }
        if (gatewayCode == null || !DIGEST.matcher(gatewayCode).matches()) {
            throw new IllegalArgumentException("The clinic AI gateway code hash must be 64 lower-case hex characters");
        }
        // Exactly "true" or "false": the fence is part of what the freeze measured, so there is no default to fall back on.
        if (!"true".equals(prescreenFence) && !"false".equals(prescreenFence)) {
            throw new IllegalArgumentException("The clinic AI pre-screen fence setting must be true or false");
        }
        this.prescreenFence = Boolean.parseBoolean(prescreenFence);
        this.health = Objects.requireNonNull(health);
        this.send = Objects.requireNonNull(send);
        this.gate = Objects.requireNonNull(gate);
        this.model = model;
        this.digest = digest;
        this.gatewayCode = gatewayCode;
        this.clockMillis = Objects.requireNonNull(clockMillis);
    }

    /** The configured model, as {@code name@<first 12 of its digest>}: for the audit row and the admin page. */
    String modelIdentity() {
        return model + "@" + digest.substring(0, 12);
    }

    /** The first 12 hex of the configured gateway code hash: for the audit row. */
    String gatewayCodeShort() {
        return gatewayCode.substring(0, 12);
    }

    /** The configured pre-screen fence setting, {@code on} or {@code off}: for the audit row. */
    String prescreenFenceLabel() {
        return prescreenFence ? "on" : "off";
    }

    /**
     * Sends through the same model gate as the loopback agents (#6503): a clinician's call goes first, and a background call is
     * cancelled for one, its request aborted even before its connection opens. Health is checked before the wait, so a machine
     * that is down fails at once without queueing or holding the model's slot, and again once admitted, which reads
     * {@code /health} again only if the passing report expired while the call queued.
     */
    @Override
    public JsonNode post(String path, byte[] body, int timeoutMs) throws IOException {
        requireHealthy();
        return ClinicalSummaryAgentProtocol.throughGate(gate, path, body, timeoutMs, (left, permit) -> {
            // A /health re-read here (only when the passing report lapsed while the call queued) spends the same budget as
            // the wait and the send: what it took is taken off the send, so the call never runs past timeoutMs (agent 4's
            // review of #6513).
            long checking = System.nanoTime();
            requireHealthy();
            int remaining = (int) Math.max(1, left - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - checking));
            return send.post(path, body, remaining, permit);
        });
    }

    /** Refuses unless the machine's report passes (cached while it passed less than {@link #HEALTH_SECONDS} ago). */
    void requireHealthy() throws IOException {
        synchronized (lock) {
            long now = clockMillis.getAsLong();
            if (now >= healthyUntil - HEALTH_SECONDS * 1000L && now < healthyUntil) return;
            // MIN_VALUE means "no passing report". It works with the test above only because MIN_VALUE - 60 000 wraps
            // round to a large positive value, so now >= it is false for any real clock. Keep that in mind if this changes.
            healthyUntil = Long.MIN_VALUE;
            JsonNode report;
            try {
                report = health.read(HEALTH_TIMEOUT_MS);
            } catch (IOException | RuntimeException unreachable) {
                throw new IOException(UNAVAILABLE);
            }
            if (!passes(report)) throw new IOException(UNAVAILABLE);
            healthyUntil = now + HEALTH_SECONDS * 1000L;
        }
    }

    private boolean passes(JsonNode report) {
        return report != null && report.isObject()
                && SERVICE.equals(text(report, "service"))
                && "local".equals(text(report, "mode"))
                && UPSTREAM.equals(text(report, "upstream"))
                && model.equals(text(report, "model"))
                && digest.equals(text(report, "digest"))
                && gatewayCode.equals(text(report, "code_sha256"))
                && report.path("prescreen").isBoolean() && report.get("prescreen").booleanValue()
                // The fence changes the answers and sits in the gateway's private config, outside code_sha256: a gateway
                // restarted with the other value is refused here, not only at the next manual check.
                && report.path("prescreen_fence").isBoolean() && report.get("prescreen_fence").booleanValue() == prescreenFence
                && report.path("real_text_permitted").isBoolean() && report.get("real_text_permitted").booleanValue();
    }

    private static String text(JsonNode report, String field) {
        JsonNode value = report.get(field);
        return value != null && value.isTextual() ? value.textValue() : null;
    }
}
