/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications by CARLOS Contributors, 2026: derived from billTransactions.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.util.List;

/**
 * View model for the BC billing transaction history fragment ({@code billTransactions.jsp}).
 *
 * @param authorized   boolean whether the signed-in user may view billing transaction history
 * @param transactions List<Row> formatted transaction history rows
 * @since 2026-12-31
 */
public record BillTransactionsViewModel(boolean authorized, List<Row> transactions) {

    /**
     * Creates an unauthorized empty model so the fragment renders no transaction history.
     *
     * @return BillTransactionsViewModel empty unauthorized view model
     */
    public static BillTransactionsViewModel unauthorized() {
        return new BillTransactionsViewModel(false, List.of());
    }

    /**
     * Single formatted row of BC billing transaction history.
     *
     * @param statusDesc       String short billing status description
     * @param seqNum           String Teleplan sequence number
     * @param billingType      String billing type code
     * @param providerInitials String practitioner initials
     * @param amount           String formatted bill amount or {@code "Unknown"}
     * @param paymentTypeDesc  String payment type description
     * @param amountAdjusted   String formatted adjustment/payment amount
     * @param archiveDate      String archive timestamp text
     */
    public record Row(String statusDesc, String seqNum, String billingType, String providerInitials,
                      String amount, String paymentTypeDesc, String amountAdjusted, String archiveDate) {
    }
}
