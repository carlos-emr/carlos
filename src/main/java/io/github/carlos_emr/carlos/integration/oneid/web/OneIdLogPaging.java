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
package io.github.carlos_emr.carlos.integration.oneid.web;

/** Pages of the two ONE ID logs. A page number that cannot be read is the first page. */
final class OneIdLogPaging {

    static final int PAGE_SIZE = 50;
    private static final int MAX_PAGE = 10_000;

    private OneIdLogPaging() {
    }

    static int pageNumber(String typed) {
        return Math.clamp(wholeNumber(typed, 1), 1, MAX_PAGE);
    }

    static int offset(int page) {
        return (page - 1) * PAGE_SIZE;
    }

    static int pages(long rows) {
        return Math.clamp((rows + PAGE_SIZE - 1) / PAGE_SIZE, 1, MAX_PAGE);
    }

    static int wholeNumber(String typed, int otherwise) {
        try {
            return typed == null ? otherwise : Integer.parseInt(typed.trim());
        } catch (NumberFormatException _) {
            return otherwise;
        }
    }
}
