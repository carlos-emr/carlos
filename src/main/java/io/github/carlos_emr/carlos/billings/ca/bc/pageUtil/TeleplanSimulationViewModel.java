/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * View model for the BC Teleplan simulation page ({@code TeleplanSimulation.jsp}).
 *
 * @param providers        List of active billing providers offered in the selector
 * @param selectedProvider String currently selected practitioner number or {@code all}
 * @param fromDate         String billing-from date filter ({@code yyyy-MM-dd})
 * @param throughDate      String billing-through date filter ({@code yyyy-MM-dd})
 * @param error            String error text to display, or {@code null}
 * @param hasReport        boolean {@code true} when a simulation report was generated
 * @param rows             List of parsed report table rows
 * @param fallbackText     String plain text fallback when the report contains no HTML table
 * @since 2027-01-01
 */
public record TeleplanSimulationViewModel(
        List<ProviderOption> providers,
        String selectedProvider,
        String fromDate,
        String throughDate,
        String error,
        boolean hasReport,
        List<ReportRow> rows,
        String fallbackText) {

    /**
     * Copies lists so the view model stays immutable.
     */
    public TeleplanSimulationViewModel {
        providers = providers == null ? List.of() : List.copyOf(providers);
        rows = rows == null ? List.of() : List.copyOf(rows);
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
     * Single row of a Teleplan simulation report table.
     *
     * @param bgColor String allowlisted row background color ({@code red}, {@code orange}, or empty)
     * @param cells   List of cells in display order
     */
    public record ReportRow(String bgColor, List<ReportCell> cells) {

        /**
         * Copies the cell list so the row stays immutable.
         */
        public ReportRow {
            bgColor = bgColor == null ? "" : bgColor;
            cells = cells == null ? List.of() : List.copyOf(cells);
        }
    }

    /**
     * Single cell of a Teleplan simulation report row.
     *
     * @param text       String plain cell text (encoded at render time)
     * @param nbsp       boolean {@code true} when the cell intentionally renders a non-breaking space
     * @param cssClass   String allowlisted CSS class ({@code bodytext} or empty)
     * @param width      String allowlisted width percentage (e.g. {@code 12%}) or empty
     * @param align      String allowlisted horizontal alignment ({@code left}, {@code right}, {@code center}, or empty)
     * @param colspan    String allowlisted numeric column span or empty
     * @param dx3Padding boolean {@code true} when DX3 right padding should be applied
     * @param linkPage   String allowlisted BC correction route ({@code reprocessBill} or {@code billingTeleplanCorrectionWCB}), or {@code null}
     * @param linkParam  String allowlisted query parameter matching {@code linkPage}, or {@code null}
     * @param linkId     String decoded claim/billing identifier for {@code linkParam}, or {@code null}
     */
    public record ReportCell(
            String text,
            boolean nbsp,
            String cssClass,
            String width,
            String align,
            String colspan,
            boolean dx3Padding,
            String linkPage,
            String linkParam,
            String linkId) {

        /**
         * Returns whether this cell contains a validated correction popup link.
         *
         * @return boolean {@code true} when a correction link is present
         */
        public boolean hasLink() {
            return linkPage != null && linkParam != null && linkId != null;
        }
    }
}
