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
package io.github.carlos_emr.carlos.integration.dhdr.viewmodel;

import java.util.List;
import java.util.Objects;

/**
 * The paging of one list on an audit page: what is shown, of how many, and the links.
 *
 * @param total     long how many rows match
 * @param page      int the page shown, counted from 0
 * @param pageCount int how many pages there are, at least 1
 * @param summary   String "Rows 1 to 50 of 120", or the words for an empty list
 * @param links     List&lt;DhdrPageLink&gt; the pagination bar; empty when there is one page
 * @since 2026-12-08
 */
public record DhdrPager(long total, int page, int pageCount, String summary, List<DhdrPageLink> links) {

    /** Copies the links. */
    public DhdrPager {
        Objects.requireNonNull(summary, "summary");
        links = links == null ? List.of() : List.copyOf(links);
    }
}
