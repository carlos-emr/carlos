/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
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

    // IMPROPER_UNICODE: case-insensitive read of a boolean configuration value, not a security or authorization decision
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive read of a boolean configuration value, not a security or authorization decision")
    static boolean requirePrescreen(Properties properties) {
        return !"false".equalsIgnoreCase(properties.getProperty(REQUIRE_PRESCREEN, "true").trim());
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
        if (!"http".equals(properties.getProperty(PREFIX + "agent", "ollama"))) {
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
        return switch (properties.getProperty(PREFIX + "agent", "ollama")) {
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
            default -> throw new IllegalArgumentException("Unknown clinical summary agent adapter");
        };
    }
}
