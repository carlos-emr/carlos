/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.admin;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * What the script of the page "Manage Faxes" gets after an operation on one fax.
 *
 * @param message    what the page shows, if it is more than that the operation failed
 * @param messageKey the reason why a typed number was refused; the page then asks for the number again
 * @since 2026-12-31
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FaxQueueAnswerDto(boolean success, String message, String messageKey) {

    static FaxQueueAnswerDto refused(String message) {
        return new FaxQueueAnswerDto(false, message, null);
    }
}
