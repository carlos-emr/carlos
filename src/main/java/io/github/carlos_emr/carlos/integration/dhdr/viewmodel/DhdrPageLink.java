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

import java.util.Objects;

/**
 * One item of an audit page's pagination bar.
 *
 * @param kind     String {@link #PREVIOUS}, {@link #NEXT}, {@link #NUMBER} or {@link #GAP}
 * @param page     int the page it opens, counted from 0; for a gap, the page before it
 * @param label    String the page number as shown, counted from 1; empty for the other kinds
 * @param active   boolean whether it is the page shown
 * @param disabled boolean whether it cannot be followed: the current page, a gap, or previous
 *                 on the first page and next on the last
 * @param query    String the query string that opens the page with the same filters, starting
 *                 with {@code ?}; empty on a page whose filters are posted
 * @since 2026-12-08
 */
public record DhdrPageLink(String kind, int page, String label, boolean active, boolean disabled, String query) {

    /** The link to the page before. */
    public static final String PREVIOUS = "PREVIOUS";
    /** The link to the page after. */
    public static final String NEXT = "NEXT";
    /** A numbered page. */
    public static final String NUMBER = "NUMBER";
    /** Pages left out between two numbers. */
    public static final String GAP = "GAP";

    /** Requires the kind; turns missing text into empty text. */
    public DhdrPageLink {
        Objects.requireNonNull(kind, "kind");
        label = label == null ? "" : label;
        query = query == null ? "" : query;
    }
}
