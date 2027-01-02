/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

/**
 * Immutable page model for {@code WEB-INF/jsp/admin/providersearchresults.jsp}.
 *
 * @param keyword         String search keyword
 * @param searchMode      String {@code search_name} or {@code search_providerno}
 * @param searchStatus    String {@code "1"}, {@code "0"}, or {@code null} for all statuses
 * @param orderBy         String sort column
 * @param offset          int starting row offset
 * @param limit           int maximum rows per page
 * @param nextOffset      int offset for the next page
 * @param hasPrevious     boolean whether a previous page link should render
 * @param previousOffset  int offset for the previous page
 * @param previousHistory String encoded offset stack for the previous page link
 * @param hasNext         boolean whether a next page link should render
 * @param nextHistory     String encoded offset stack for the next page link
 * @param failed          boolean whether the search query returned {@code null}
 * @param rows            List&lt;ProviderRow&gt; visible provider rows
 * @since 2027-01-01
 */
public record ProviderSearchResultsViewModel(
        String keyword,
        String searchMode,
        String searchStatus,
        String orderBy,
        int offset,
        int limit,
        int nextOffset,
        boolean hasPrevious,
        int previousOffset,
        String previousHistory,
        boolean hasNext,
        String nextHistory,
        boolean failed,
        List<ProviderRow> rows) {

    /** Defensively copies the rows list and normalizes strings. */
    public ProviderSearchResultsViewModel {
        keyword = keyword == null ? "" : keyword;
        searchMode = searchMode == null ? "search_name" : searchMode;
        orderBy = orderBy == null ? "last_name" : orderBy;
        previousHistory = previousHistory == null ? "" : previousHistory;
        nextHistory = nextHistory == null ? "" : nextHistory;
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * One rendered provider row.
     *
     * @param providerNo String provider identifier
     * @param fullName   String formatted {@code Last, First} name
     * @param ohipNo     String provincial billing number
     * @param specialty  String provider specialty
     * @param team       String provider team
     * @param sex        String provider sex code
     * @param phone      String provider phone number
     * @param status     String {@code "1"}, {@code "0"}, or {@code null}
     */
    public record ProviderRow(
            String providerNo,
            String fullName,
            String ohipNo,
            String specialty,
            String team,
            String sex,
            String phone,
            String status) {
    }
}
