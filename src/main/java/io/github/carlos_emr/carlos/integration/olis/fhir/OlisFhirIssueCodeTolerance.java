/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.olis.fhir;

import ca.uhn.fhir.parser.LenientErrorHandler;

/**
 * Lets an OLIS answer be read although the issue code of a warning in it is not one of FHIR R4.
 *
 * <p>The published OLIS guide prints the issue code of its warnings 320, 920 and 924 as
 * {@code information}. FHIR R4 has only {@code informational}, and the parser refuses a whole answer over
 * one such value, so a search with a consent block would end without results and without the consent step.
 * CARLOS never decides by this code: it reads the OLIS number in {@code issue.details}.</p>
 *
 * <p>Every other invalid value, such as the status of a report, still makes the answer unreadable. The
 * code passed over is not logged, because the log must hold nothing that an answer contains.</p>
 *
 * @since 2026-12-25
 */
public final class OlisFhirIssueCodeTolerance extends LenientErrorHandler {

    /** How the FHIR library begins its message about a code outside the value set of issue codes. */
    private static final String UNKNOWN_ISSUE_CODE = "Unknown IssueType code";

    @Override
    public void invalidValue(IParseLocation location, String value, String error) {
        if (error == null || !error.startsWith(UNKNOWN_ISSUE_CODE)) {
            super.invalidValue(location, value, error);
        }
    }
}
