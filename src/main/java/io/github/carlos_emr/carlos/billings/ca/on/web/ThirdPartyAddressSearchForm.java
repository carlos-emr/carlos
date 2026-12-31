/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

/**
 * What the search window of the bill-to address book sends.
 *
 * @param param       the field of the bill that gets the address
 * @param search_mode the column to search: {@code search_name}, {@code postcode} or {@code telephone}
 * @param limit1      how many addresses of the result come before the page to show
 * @since 2026-12-29
 */
public record ThirdPartyAddressSearchForm(String param, String keyword, String search_mode, Integer limit1) {
}
