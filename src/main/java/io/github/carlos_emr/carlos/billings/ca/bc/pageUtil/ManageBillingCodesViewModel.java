/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * View model for the BC Teleplan billing code update preview ({@code teleplan/ManageBillingCodes.jsp}).
 *
 * @param codes List of billing code rows compared against local BC fees
 * @since 2027-01-01
 */
public record ManageBillingCodesViewModel(List<BillingCodeRow> codes) {

    /**
     * Copies the code list so the view model stays immutable.
     */
    public ManageBillingCodesViewModel {
        codes = codes == null ? List.of() : List.copyOf(codes);
    }

    /**
     * Single billing code comparison row.
     *
     * @param code     String 5-character BC fee item code
     * @param oldFee   String currently stored BC fee value, or {@code ---} for new codes
     * @param newFee   String MSP fee value formatted as text
     * @param desc     String MSP fee description
     * @param status   String row status class ({@code newCode}, {@code nochange}, {@code down}, {@code up}, {@code error})
     * @param selected boolean whether the checkbox starts checked
     * @param line     String fixed-width payload posted back on commit
     */
    public record BillingCodeRow(
            String code,
            String oldFee,
            String newFee,
            String desc,
            String status,
            boolean selected,
            String line) {
    }
}
