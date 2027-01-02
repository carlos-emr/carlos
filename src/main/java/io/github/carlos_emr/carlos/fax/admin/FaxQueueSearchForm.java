/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.admin;

/**
 * What the faxes are searched for on the page "Manage Faxes". The value -1 of a list stands for its first line, "all".
 *
 * @param team      the user name of a fax account
 * @param dateBegin the first day, as yyyy-MM-dd
 * @param dateEnd   the last day
 * @param oscarUser the provider who sent the fax
 * @since 2026-12-31
 */
public record FaxQueueSearchForm(String status, String team, String dateBegin, String dateEnd, String oscarUser,
        String demographic_no) {
}
