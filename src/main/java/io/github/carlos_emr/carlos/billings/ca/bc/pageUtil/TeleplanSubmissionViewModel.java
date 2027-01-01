/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * View model for the BC Teleplan submission page ({@code TeleplanSubmission.jsp}).
 *
 * @param thisYear       String 4-digit year shown in the Activity List
 * @param yearColor      String table row background color for {@code thisYear}
 * @param years          List of the 5 archive years shown in the archive menu
 * @param canGenerate    boolean whether the user may generate claim files for any practitioner
 * @param canGenerateAll boolean whether the user may select {@code all} providers
 * @param providers      List of active practitioners the user may generate claim files for
 * @param batches        List of visible Teleplan batch rows for {@code thisYear}
 * @param error          String error message to display, or {@code null}
 * @param moreInvoices   boolean {@code true} when additional eligible invoices remain after batch truncation
 * @since 2027-01-01
 */
public record TeleplanSubmissionViewModel(
        String thisYear,
        String yearColor,
        List<String> years,
        boolean canGenerate,
        boolean canGenerateAll,
        List<ProviderOption> providers,
        List<BatchRow> batches,
        String error,
        boolean moreInvoices) {

    /**
     * Copies lists so the view model stays immutable.
     */
    public TeleplanSubmissionViewModel {
        years = years == null ? List.of() : List.copyOf(years);
        providers = providers == null ? List.of() : List.copyOf(providers);
        batches = batches == null ? List.of() : List.copyOf(batches);
    }

    /**
     * Select option for a billing practitioner.
     *
     * @param ohipNo    String practitioner billing number
     * @param lastName  String provider surname
     * @param firstName String provider given name
     */
    public record ProviderOption(String ohipNo, String lastName, String firstName) {
    }

    /**
     * Single row of the Teleplan Activity List.
     *
     * @param id                 int batch activity identifier
     * @param rowColor           String background color for this row
     * @param providerOhipNo     String single practitioner number when available
     * @param groupNo            String billing group number
     * @param updateDateTime     String formatted batch creation timestamp
     * @param claimRecord        String claim record count
     * @param sendState          String one of {@code SEND_AGAIN}, {@code IN_PROGRESS}, {@code SEND}, {@code OUT_OF_SCOPE}, {@code SENT}
     * @param unconfirmedAttempt String unconfirmed upload attempt number when {@code sendState} is {@code SEND_AGAIN}
     * @param unconfirmedAt      String formatted timestamp of an unconfirmed or in-progress upload
     * @param downloadableMsp    boolean whether the user may download the MSP claim file
     * @param ohipFilename       String MSP claim file name
     * @param downloadableHtml   boolean whether the user may download the HTML report file
     * @param htmlFilename       String HTML report file name
     */
    public record BatchRow(
            int id,
            String rowColor,
            String providerOhipNo,
            String groupNo,
            String updateDateTime,
            String claimRecord,
            String sendState,
            String unconfirmedAttempt,
            String unconfirmedAt,
            boolean downloadableMsp,
            String ohipFilename,
            boolean downloadableHtml,
            String htmlFilename) {
    }
}
