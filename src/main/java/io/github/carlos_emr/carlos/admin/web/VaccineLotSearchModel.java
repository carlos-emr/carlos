/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

/**
 * View model for the vaccine lot number search results page.
 *
 * @param keyword String the raw search keyword echoed back into the form and links
 * @param searchMode String the selected search mode parameter
 * @param rows List&lt;Row&gt; active lot number records for the current page
 * @param limit1 int zero-based start offset of the current page
 * @param limit2 int page size used for the current query
 * @param lastPageOffset int offset for the previous page link (negative when on the first page)
 * @param nextPageOffset int offset for the next page link
 * @since 2027-01-01
 */
public record VaccineLotSearchModel(
        String keyword,
        String searchMode,
        List<Row> rows,
        int limit1,
        int limit2,
        int lastPageOffset,
        int nextPageOffset) {

    /**
     * One matching vaccine lot number row.
     *
     * @param preventionType String prevention type name
     * @param lotNumber String lot number identifier
     */
    public record Row(String preventionType, String lotNumber) {
    }
}
