/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.util.List;
import java.util.Objects;

/**
 * One page of an administration list, with what is needed to page through the rest.
 *
 * @param <T>      the row type
 * @param rows     List&lt;T&gt; the page's rows
 * @param total    long how many rows match the filters
 * @param page     int this page, counted from 0
 * @param pageSize int the most rows a page holds
 * @since 2026-12-08
 */
public record DhdrAuditPage<T>(List<T> rows, long total, int page, int pageSize) {

    /** Copies the list and refuses impossible numbers. */
    public DhdrAuditPage {
        rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
        if (total < 0 || page < 0 || pageSize < 1) {
            throw new IllegalArgumentException("a page needs a size and cannot be negative");
        }
    }

    /**
     * @param pageSize int the most rows a page holds
     * @param <T>      the row type
     * @return DhdrAuditPage&lt;T&gt; an empty first page
     */
    public static <T> DhdrAuditPage<T> empty(int pageSize) {
        return new DhdrAuditPage<>(List.of(), 0, 0, pageSize);
    }

    /**
     * @return int how many pages there are; at least 1, so that an empty list still has a page
     */
    public int pageCount() {
        return (int) Math.max(1, (total + pageSize - 1) / pageSize);
    }

    /**
     * @param total    long how many rows match
     * @param wanted   int the page asked for
     * @param pageSize int the most rows a page holds
     * @return int the page asked for, or the last page when it is past the end
     */
    public static int clamp(long total, int wanted, int pageSize) {
        int last = (int) Math.max(0, (total + pageSize - 1) / pageSize - 1);
        return Math.max(0, Math.min(wanted, last));
    }
}
