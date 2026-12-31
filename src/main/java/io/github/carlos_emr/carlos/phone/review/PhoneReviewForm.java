/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Query;

/**
 * What the page of the review shows. The marks are {@code 1} if they are set.
 *
 * @param record the number of one record of the table, or {@code null} for all
 */
record PhoneReviewForm(ListName list, Integer page, String includeDeleted, String group, String history, String table,
        String record) {

    private static final String SET = "1";

    /** @throws IllegalArgumentException if the fields do not fit together */
    Query toQuery() {
        return new Query(list == null ? ListName.toReview : list, page == null ? 1 : page, SET.equals(includeDeleted),
                SET.equals(group), SET.equals(history), table == null || table.isEmpty() ? null : table, record);
    }
}
