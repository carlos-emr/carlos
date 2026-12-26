/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

/**
 * What {@code fetchReports.jsp} shows. It names no patient and no report.
 *
 * @param outcome         Outcome result of the fetch the user asked for, or null
 * @param newReports      int number of reports stored by that fetch
 * @param fetchedAt       String local time of that fetch
 * @param enabled         boolean whether the clinic receives reports through HRM
 * @param intervalMinutes int how often CARLOS fetches reports by itself
 * @param lastSuccessAt   String local time of the last fetch without an error, or empty
 * @param nextFetchAt     String local time from which the user can fetch again, or empty for now
 * @since 2026-12-25
 */
public record HrmFetchReportsViewModel(
        Outcome outcome,
        int newReports,
        String fetchedAt,
        boolean enabled,
        int intervalMinutes,
        String lastSuccessAt,
        String nextFetchAt) {

    /** How a fetch ended, as far as it matters to somebody who waits for a report. */
    public enum Outcome {
        FETCHED,
        INCOMPLETE,
        FAILED,
        BUSY
    }
}
