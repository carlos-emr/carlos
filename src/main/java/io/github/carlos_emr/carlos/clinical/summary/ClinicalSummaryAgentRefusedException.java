/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;

/**
 * An agent service refused a document request in a way the clinician should be told about in plain words, instead of the
 * generic "agent unavailable": its pre-screen (the safety check that keeps instructions in a document from the AI) could not
 * complete, was switched off, or was not confirmed, or the service's shared time budget ran out.
 *
 * <p>Carries one fixed {@link Kind} and nothing else: never a message, status body or document text from the service.
 */
public final class ClinicalSummaryAgentRefusedException extends IOException {
    private static final long serialVersionUID = 1L;

    /** Why the service refused. */
    public enum Kind {
        /** The request asked for proof of the pre-screen and the answer carried none (an older or different service). */
        PRESCREEN_NOT_CONFIRMED,
        /** The service's pre-screen could not complete (the classifier call failed, or its answer was not exactly right). */
        PRESCREEN_FAILED,
        /** The service has its pre-screen switched off. */
        PRESCREEN_OFF,
        /** The service's time budget, shared by the pre-screen and the summary, ran out. */
        DEADLINE
    }

    private final Kind kind;

    ClinicalSummaryAgentRefusedException(Kind kind) {
        super(kind.name(), null);
        this.kind = kind;
    }

    public Kind kind() { return kind; }

    /**
     * The refusal a gateway's error answer stands for, or null when it is not one of the two fixed answers (422
     * {@code prescreen_failed} with a fixed reason, 504 {@code deadline}); an unrecognised body is just a rejection.
     */
    static ClinicalSummaryAgentRefusedException fromGatewayAnswer(int status, JsonNode body) {
        if (body == null || !body.isObject()) return null;
        String error = body.path("error").asText("");
        if (status == 504 && "deadline".equals(error)) return new ClinicalSummaryAgentRefusedException(Kind.DEADLINE);
        if (status == 422 && "prescreen_failed".equals(error)) {
            return switch (body.path("reason").asText("")) {
                case "off" -> new ClinicalSummaryAgentRefusedException(Kind.PRESCREEN_OFF);
                case "deadline" -> new ClinicalSummaryAgentRefusedException(Kind.DEADLINE);
                case "answer", "call" -> new ClinicalSummaryAgentRefusedException(Kind.PRESCREEN_FAILED);
                default -> null;
            };
        }
        return null;
    }
}
