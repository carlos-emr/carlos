/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * <p>
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/mcedt/update.jsp.
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import java.math.BigInteger;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import ca.ontario.health.edt.DetailData;

/**
 * Immutable view model for the MCEDT update list page ({@code WEB-INF/jsp/mcedt/update.jsp}).
 *
 * @param items List&lt;Item&gt; resources eligible for replacement content
 * @since 2026-12-31
 */
public record McedtUpdateViewModel(List<Item> items) {

    public McedtUpdateViewModel {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * Builds the view model from listed resource details and the set of resource IDs already staged for update.
     *
     * @param details    List&lt;DetailData&gt; listed Ministry resources, or {@code null}
     * @param waitingIds Set&lt;BigInteger&gt; resource IDs with staged replacement content, or {@code null}
     * @return McedtUpdateViewModel prepared immutable view model
     */
    public static McedtUpdateViewModel of(List<DetailData> details, Set<BigInteger> waitingIds) {
        if (details == null || details.isEmpty()) {
            return new McedtUpdateViewModel(List.of());
        }
        Set<BigInteger> waiting = waitingIds == null ? Set.of() : waitingIds;
        List<Item> rows = details.stream()
                .filter(Objects::nonNull)
                .map(data -> new Item(
                        Objects.toString(data.getResourceID(), null),
                        data.getResourceType(),
                        data.getDescription(),
                        data.getResourceID() != null && waiting.contains(data.getResourceID())))
                .toList();
        return new McedtUpdateViewModel(rows);
    }

    /**
     * One resource row on the update page.
     *
     * @param resourceId   String decimal resource identifier
     * @param resourceType String resource type code
     * @param description  String resource description
     * @param waiting      boolean {@code true} when replacement content is already staged
     */
    public record Item(String resourceId, String resourceType, String description, boolean waiting) { }
}
