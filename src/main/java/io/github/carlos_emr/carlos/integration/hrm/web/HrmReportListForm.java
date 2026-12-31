/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

/**
 * Which hospital reports the list shows. DataTables sends the first three; the order of the rows has names with
 * brackets, which {@link HrmInboxListAndCategoryController} reads itself.
 *
 * @param draw       the number of the request, which the answer repeats
 * @param start      how many reports come before the page
 * @param length     how many reports the page has at most
 * @param providerNo a provider, or {@code ALL}. It counts only for who may see the reports of all providers
 * @since 2026-12-31
 */
public record HrmReportListForm(Integer draw, Integer start, Integer length, String providerNo,
                                boolean providerUnmatched, boolean noSignOff, boolean demographicUnmatched,
                                String reportClass, boolean eNotificationOnly) {
}
