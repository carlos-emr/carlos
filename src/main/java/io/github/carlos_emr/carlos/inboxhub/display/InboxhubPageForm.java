/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.inboxhub.display;

/**
 * Which part of the results the script of the inbox asks for.
 *
 * @param page              the page, from 1
 * @param pageSize          how many documents and hospital reports a page has (1 to {@value #MAX_PAGE_SIZE})
 * @param demographicFilter the patient chosen beside the list; 0 for reports without a patient
 * @param typeFilter        the kind of report chosen with the patient: doc, lab, hrm or all
 * @param refreshTotals     whether the totals of the search come with the first page
 */
public record InboxhubPageForm(Integer page, Integer pageSize, String demographicFilter, String typeFilter,
                               Boolean refreshTotals) {
    /** Maximum page size accepted per request, matching the document inbox limit. */
    public static final int MAX_PAGE_SIZE = 200;
    private static final int USUAL_PAGE_SIZE = 20;

    public InboxhubPageForm {
        page = page == null ? 1 : Math.max(1, page);
        pageSize = pageSize == null ? USUAL_PAGE_SIZE : Math.min(MAX_PAGE_SIZE, Math.max(1, pageSize));
    }
}
