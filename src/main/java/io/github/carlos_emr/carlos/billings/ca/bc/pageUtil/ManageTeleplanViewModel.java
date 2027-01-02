/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

/**
 * View model for the BC Teleplan management page ({@code teleplan/ManageTeleplan.jsp}).
 *
 * @param userNameStored     boolean {@code true} when Teleplan credentials have been configured
 * @param lastSequenceNumber String last recorded Teleplan claim sequence number
 * @param dataCenterId       String configured Teleplan data center identifier, or {@code Not Set}
 * @param canWriteBilling    boolean whether the user holds write privilege on {@code _billing} or {@code _admin.billing}
 * @param billingSuperuser   boolean whether the user matches {@code BILLING_SUPERUSER}
 * @param canFetchRemittance boolean whether the user holds write privilege on {@code _admin.billing}
 * @param error              String error message to display, or {@code null}
 * @param message            String status message to display, or {@code null}
 * @since 2027-01-01
 */
public record ManageTeleplanViewModel(
        boolean userNameStored,
        String lastSequenceNumber,
        String dataCenterId,
        boolean canWriteBilling,
        boolean billingSuperuser,
        boolean canFetchRemittance,
        String error,
        String message) {
}
