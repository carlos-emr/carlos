/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.util.Properties;
import io.github.carlos_emr.CarlosProperties;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.timeoutMillis;

/** Server configuration, never browser parameters, selects the adapter. Unknown adapters fail closed. */
public final class ClinicalSummaryAgents {
    private static final String PREFIX = "clinical.ai_summary_generation.";

    private ClinicalSummaryAgents() { }

    public static ClinicalSummaryAgent configured() { return configured(CarlosProperties.getInstance()); }

    /** Property that makes a document summary refuse unless the pre-screen is proven to have run (default on). */
    static final String REQUIRE_PRESCREEN = PREFIX + "require_prescreen";

    /**
     * Whether a single-document summary must carry proof that the document was screened for instructions to an AI before it
     * was summarised. On unless the property is exactly {@code false} (a typo keeps it on): fail-closed. Switching it off
     * is the operator's decision to run without that proof, for example on the direct Ollama adapter, which has no pre-screen.
     */
    public static boolean requirePrescreen() { return requirePrescreen(CarlosProperties.getInstance()); }

    static boolean requirePrescreen(Properties properties) {
        // The clinic AI machine receives real documents, so its pre-screen proof is never optional.
        if (CLINIC.equals(agent(properties))) return true;
        return !"false".equalsIgnoreCase(properties.getProperty(REQUIRE_PRESCREEN, "true").trim());
    }

    /** The adapter that sends to the clinic AI machine over mutual TLS (design v2). */
    static final String CLINIC = "clinic";
    /** {@code local-only}: the reviewed document route may take a real patient's document, to the clinic AI machine only. */
    static final String REAL_DOCUMENTS = "clinical.ai_document_summary.real_documents";

    /**
     * Whether the reviewed document route may summarise a document of a patient who is not a synthetic fixture: only when
     * {@link #REAL_DOCUMENTS} is exactly {@code local-only} AND the configured adapter is the clinic AI machine. Anything else
     * (absent, a typo, the cloud gateway, the direct Ollama adapter) keeps today's synthetic-only rule. The machine's own
     * health is checked at every send ({@link ClinicAiExchange}), so a stopped or reconfigured machine refuses there.
     */
    public static boolean realDocumentsPermitted() { return realDocumentsPermitted(CarlosProperties.getInstance()); }

    static boolean realDocumentsPermitted(Properties properties) {
        return "local-only".equals(properties.getProperty(REAL_DOCUMENTS, "").trim())
                && CLINIC.equals(agent(properties));
    }

    /** Whether the configured adapter is the clinic AI machine, whose gateway accepts real text. */
    public static boolean clinicAgentConfigured() {
        return CLINIC.equals(agent(CarlosProperties.getInstance()));
    }

    /**
     * The configured adapter's name, trimmed. java.util.Properties keeps trailing spaces, so without the trim a line
     * {@code agent=clinic␠} would silently mean another adapter, while the freeze-day check (which trims) reports clinic.
     */
    static String agent(Properties properties) {
        return properties.getProperty(PREFIX + "agent", "ollama").trim();
    }

    /** Uses the same configured model and transport, with a document-specific HTTP operation. */
    public static ClinicalSummaryAgent configuredDocument() {
        return configuredDocument(CarlosProperties.getInstance());
    }

    /** Dedicated operation: the agent returns proposals, never chart-write instructions. */
    public static ClinicalSummaryAgent configuredChartUpdates() {
        return configuredChartUpdates(CarlosProperties.getInstance());
    }

    static ClinicalSummaryAgent configuredChartUpdates(Properties properties) {
        return configuredDocument(properties, "/v1/chart-update-proposals", true);
    }

    static ClinicalSummaryAgent configuredDocument(Properties properties) {
        return configuredDocument(properties,
                properties.getProperty("clinical.ai_document_summary.http.path", "/v1/document-summary"), false);
    }

    private static ClinicalSummaryAgent configuredDocument(Properties properties, String path, boolean chartCoverageAudit) {
        if (CLINIC.equals(agent(properties))) {
            return clinic(properties, path, chartCoverageAudit);
        }
        if (!"http".equals(agent(properties))) {
            return configured(properties);
        }
        return new HttpClinicalSummaryAgent(
                Integer.parseInt(properties.getProperty(PREFIX + "http.port", "11435")),
                path,
                properties.getProperty(PREFIX + "http.name", "Configured agent"),
                timeoutMillis(properties.getProperty(PREFIX + "http.timeoutSeconds", "600")),
                Integer.parseInt(properties.getProperty(PREFIX + "http.requestBytes",
                        String.valueOf(ClinicalSummaryAgentProtocol.MIN_REQUEST_BYTES))), chartCoverageAudit);
    }

    static ClinicalSummaryAgent configured(Properties properties) {
        return switch (agent(properties)) {
            case "ollama" -> new OllamaClinicalSummaryAgent(
                    Integer.parseInt(properties.getProperty(PREFIX + "ollama.port", "11434")),
                    properties.getProperty(PREFIX + "ollama.model", "qwen3.5:35b"),
                    timeoutMillis(properties.getProperty(PREFIX + "ollama.timeoutSeconds", "600")));
            case "http" -> new HttpClinicalSummaryAgent(
                    Integer.parseInt(properties.getProperty(PREFIX + "http.port", "11435")),
                    properties.getProperty(PREFIX + "http.path", "/v1/clinical-summary"),
                    properties.getProperty(PREFIX + "http.name", "Configured agent"),
                    timeoutMillis(properties.getProperty(PREFIX + "http.timeoutSeconds", "600")),
                    Integer.parseInt(properties.getProperty(PREFIX + "http.requestBytes",
                            String.valueOf(ClinicalSummaryAgentProtocol.MIN_REQUEST_BYTES))));
            case CLINIC -> clinic(properties, properties.getProperty(PREFIX + "http.path", "/v1/clinical-summary"), false);
            default -> throw new IllegalArgumentException("Unknown clinical summary agent adapter");
        };
    }

    private static final String CLINIC_PREFIX = PREFIX + "clinic.";
    /** One transport per configuration: its connection pool outlives a request. Holds no document data. */
    private static final java.util.concurrent.atomic.AtomicReference<ClinicLink> CLINIC_LINK =
            new java.util.concurrent.atomic.AtomicReference<>();

    private record ClinicLink(String configuration, ClinicAiTransport transport, ClinicAiExchange exchange) { }

    /**
     * The clinic AI machine adapter, from {@code clinical.ai_summary_generation.clinic.*}: {@code address} (a private or
     * loopback IP literal), {@code port}, {@code server_key_sha256} (the pin), {@code client_keystore} and
     * {@code client_keystore_password} (CARLOS's PKCS12 key), {@code model} and {@code model_digest} (what the machine must
     * report), {@code gateway_code_sha256} (the {@code code_sha256} the gateway's {@code /health} reports, as the M8 freeze
     * records it; when the freeze changes, it is read again from {@code /health} and set again), {@code prescreen_fence}
     * ({@code true} or {@code false}: the gateway's fence setting as the freeze measured it, compared with {@code /health}
     * before every send, since the gateway's private config is outside the code hash), and optionally
     * {@code timeoutSeconds}, {@code requestBytes} and {@code name}. Every refusal has a fixed message.
     */
    static ClinicalSummaryAgent clinic(Properties properties, String path, boolean chartCoverageAudit) {
        String address = properties.getProperty(CLINIC_PREFIX + "address", "");
        int port;
        try {
            port = Integer.parseInt(properties.getProperty(CLINIC_PREFIX + "port", "11437").trim());
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid clinic AI machine port");
        }
        String pin = properties.getProperty(CLINIC_PREFIX + "server_key_sha256", "").trim();
        String keystore = properties.getProperty(CLINIC_PREFIX + "client_keystore", "").trim();
        String password = properties.getProperty(CLINIC_PREFIX + "client_keystore_password", "");
        String model = properties.getProperty(CLINIC_PREFIX + "model", "qwen3.5:35b").trim();
        String digest = properties.getProperty(CLINIC_PREFIX + "model_digest", "").trim();
        String gatewayCode = properties.getProperty(CLINIC_PREFIX + "gateway_code_sha256", "").trim();
        String prescreenFence = properties.getProperty(CLINIC_PREFIX + "prescreen_fence", "").trim();
        // The configuration fingerprint keeps the password out of the string it is compared as.
        String configuration = String.join("\n", address.trim(), Integer.toString(port), pin, keystore, model, digest,
                gatewayCode, prescreenFence, Integer.toHexString(password.hashCode()));
        ClinicLink link = CLINIC_LINK.get();
        if (link == null || !link.configuration().equals(configuration)) link = openClinicLink(configuration, address, port,
                pin, keystore, password, model, digest, gatewayCode, prescreenFence);
        int requestBytes;
        try {
            requestBytes = Integer.parseInt(properties.getProperty(CLINIC_PREFIX + "requestBytes",
                    String.valueOf(ClinicalSummaryAgentProtocol.MIN_REQUEST_BYTES)).trim());
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid clinic AI request budget");
        }
        return new HttpClinicalSummaryAgent(port, path,
                properties.getProperty(CLINIC_PREFIX + "name", "Clinic AI machine (" + link.exchange().modelIdentity() + ")"),
                timeoutMillis(properties.getProperty(CLINIC_PREFIX + "timeoutSeconds", "600")),
                requestBytes, chartCoverageAudit, link.exchange());
    }

    /** Builds and publishes the link for a new configuration; one at a time, so a pool is never closed under another build. */
    private static synchronized ClinicLink openClinicLink(String configuration, String address, int port, String pin,
            String keystore, String password, String model, String digest, String gatewayCode, String prescreenFence) {
        ClinicLink current = CLINIC_LINK.get();
        if (current != null && current.configuration().equals(configuration)) return current;
        var inet = ClinicAiEndpoint.privateAddress(address);
        char[] secret = password.toCharArray();
        try {
            var transport = new ClinicAiTransport(inet, port, pin, ClinicAiTransport.loadKeystore(keystore, secret), secret);
            ClinicAiExchange exchange;
            try {
                exchange = new ClinicAiExchange(transport, model, digest, gatewayCode, prescreenFence);
            } catch (IllegalArgumentException invalid) {
                try { transport.close(); } catch (java.io.IOException ignored) { /* never used */ }
                throw invalid;
            }
            ClinicLink fresh = new ClinicLink(configuration, transport, exchange);
            CLINIC_LINK.set(fresh);
            if (current != null) {
                // Closing the superseded pool also ends a request still in flight on it. That happens only when an
                // administrator edits the clinic properties mid-generation; the request fails, and nothing is left open.
                try { current.transport().close(); } catch (java.io.IOException ignored) { /* a superseded pool */ }
            }
            return fresh;
        } finally {
            java.util.Arrays.fill(secret, '\0');
        }
    }

    /**
     * For the audit row: {@code upstream=clinic-ai,model=<name>@<12>,server_key=<12>,code=<12>,fence=<on|off>}, or null when
     * no clinic link is open.
     */
    public static String clinicAuditIdentity() {
        ClinicLink link = CLINIC_LINK.get();
        return link == null ? null : "upstream=clinic-ai,model=" + link.exchange().modelIdentity()
                + ",server_key=" + link.transport().serverKeyShort() + ",code=" + link.exchange().gatewayCodeShort()
                + ",fence=" + link.exchange().prescreenFenceLabel();
    }
}
