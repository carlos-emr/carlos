/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Modifications by CARLOS Contributors, 2026: derived from BC billingReport_*.jspf fragments.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * Immutable view model holding rendered rows and totals for all five BC billing report fragments
 * ({@code billingReport_unbilled.jspf}, {@code billingReport_billed.jspf},
 * {@code billingReport_unsettled.jspf}, {@code billingReport_billob.jspf},
 * {@code billingReport_flu.jspf}).
 *
 * @param billedRows     List of rows for the Billed, needs action report
 * @param unbilledRows   List of rows for the Unbilled report
 * @param unsettledRows  List of rows for the Unsettled report
 * @param billobRows     List of rows for the OB report
 * @param billobTotal    String formatted paid OB total
 * @param fluRows        List of rows for the Flu report
 * @param fluClinicCount int count of appointment-clinic flu rows
 * @param fluWalkInCount int count of walk-in flu rows
 * @param fluClinicTotal String formatted appointment-clinic flu total
 * @param fluWalkInTotal String formatted walk-in flu total
 * @since 2027-01-01
 */
public record BcBillingReportFragmentViewModel(
        List<BilledRow> billedRows,
        List<UnbilledRow> unbilledRows,
        List<UnsettledRow> unsettledRows,
        List<BillobRow> billobRows,
        String billobTotal,
        List<FluRow> fluRows,
        int fluClinicCount,
        int fluWalkInCount,
        String fluClinicTotal,
        String fluWalkInTotal) {

    public BcBillingReportFragmentViewModel {
        billedRows = billedRows == null ? List.of() : List.copyOf(billedRows);
        unbilledRows = unbilledRows == null ? List.of() : List.copyOf(unbilledRows);
        unsettledRows = unsettledRows == null ? List.of() : List.copyOf(unsettledRows);
        billobRows = billobRows == null ? List.of() : List.copyOf(billobRows);
        billobTotal = billobTotal == null ? "0.00" : billobTotal;
        fluRows = fluRows == null ? List.of() : List.copyOf(fluRows);
        fluClinicTotal = fluClinicTotal == null ? "0.00" : fluClinicTotal;
        fluWalkInTotal = fluWalkInTotal == null ? "0.00" : fluWalkInTotal;
    }

    /** Returns an empty fragment view model when no report action is selected. */
    public static BcBillingReportFragmentViewModel emptyModel() {
        return new BcBillingReportFragmentViewModel(
                List.of(), List.of(), List.of(), List.of(), "0.00", List.of(), 0, 0, "0.00", "0.00");
    }

    /** Row displayed in {@code billingReport_billed.jspf}. */
    public record BilledRow(
            String apptDate,
            String apptTime,
            String demoName,
            String statusMessageKey,
            String rawStatus,
            String note,
            int billingId,
            boolean odd) {
    }

    /** Row displayed in {@code billingReport_unbilled.jspf}. */
    public record UnbilledRow(
            String apptDate,
            String apptTime,
            String demoName,
            String reason,
            String billingUrl,
            boolean odd) {
    }

    /** Row displayed in {@code billingReport_unsettled.jspf}. */
    public record UnsettledRow(
            String apptDate,
            String apptTime,
            String demoName,
            String note,
            int billingId,
            String status,
            boolean odd) {
    }

    /** Row displayed in {@code billingReport_billob.jspf}. */
    public record BillobRow(
            int billingId,
            String demoName,
            String apptDate,
            List<String> serviceCodes,
            String total,
            String status,
            boolean odd) {

        public BillobRow {
            serviceCodes = serviceCodes == null ? List.of() : List.copyOf(serviceCodes);
        }
    }

    /** Row displayed in {@code billingReport_flu.jspf}. */
    public record FluRow(
            int billingId,
            String demoName,
            String apptDate,
            String total,
            String status,
            boolean walkIn,
            boolean odd) {
    }
}
