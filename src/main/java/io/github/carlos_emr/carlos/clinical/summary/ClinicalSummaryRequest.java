/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

/**
 * Explicit patient scope; encounter and artifact selection are not query-bindable.
 *
 * <p>{@code program} is the CAISI program of the chart window the request came from, already resolved by the caller
 * with {@code ChartProgramContext.resolve(request)} (the window's signed context, or the program captured for this
 * patient when the eChart was opened). It is never read from a request parameter here, and a null program means no
 * authorized chart program context, so the chart's notes are not included.
 */
public record ClinicalSummaryRequest(Integer demographicNo, Integer encounterNo, String workflow, String artifactId, String program) {
    public ClinicalSummaryRequest(Integer demographicNo, Integer encounterNo, String workflow, String artifactId) {
        this(demographicNo, encounterNo, workflow, artifactId, null);
    }

    public static ClinicalSummaryRequest chart(int demographicNo) {
        return chart(demographicNo, null);
    }

    public static ClinicalSummaryRequest chart(int demographicNo, String program) {
        return new ClinicalSummaryRequest(demographicNo, null, "patient-overview", null, program);
    }

    public static ClinicalSummaryRequest synthetic() {
        return new ClinicalSummaryRequest(null, null, "patient-overview", "synthetic-overview-001", null);
    }
}
