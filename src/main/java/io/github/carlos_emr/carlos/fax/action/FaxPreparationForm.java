/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.action;

import jakarta.validation.constraints.NotNull;

import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;

/**
 * What is to be faxed, and to whom if that is known already.
 *
 * @param transactionId  the number of the eForm or document
 * @param renderApproval from the page that shows what is missing in an eForm, once the user has accepted that
 * @since 2026-12-31
 */
public record FaxPreparationForm(@NotNull TransactionType transactionType, @NotNull Integer transactionId,
                                 Integer demographicNo, String recipient, String recipientFaxNumber,
                                 String letterheadFax, String renderApproval) {
}
