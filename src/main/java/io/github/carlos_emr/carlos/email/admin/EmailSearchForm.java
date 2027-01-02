/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.admin;

import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;

/** What the list of sent emails is searched for. The days are needed, anything else may be left out. */
public record EmailSearchForm(String dateBegin, String dateEnd, Integer demographic_no, String senderEmailAddress,
        EmailStatus emailStatus) {
}
