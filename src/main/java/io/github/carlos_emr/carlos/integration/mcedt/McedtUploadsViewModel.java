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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/mcedt/uploads.jsp.
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import java.util.ArrayList;
import java.util.List;

import ca.ontario.health.edt.UploadData;

/**
 * Immutable view model for the MCEDT staged upload list page ({@code WEB-INF/jsp/mcedt/uploads.jsp}).
 *
 * @param uploads List&lt;Item&gt; staged upload rows keyed by list position
 * @since 2026-12-31
 */
public record McedtUploadsViewModel(List<Item> uploads) {

    public McedtUploadsViewModel {
        uploads = uploads == null ? List.of() : List.copyOf(uploads);
    }

    /**
     * Converts the session upload list into immutable display rows with their 0-based positions.
     *
     * @param uploads List&lt;UploadData&gt; staged uploads, or {@code null}
     * @return McedtUploadsViewModel prepared immutable view model
     */
    public static McedtUploadsViewModel of(List<UploadData> uploads) {
        if (uploads == null || uploads.isEmpty()) {
            return new McedtUploadsViewModel(List.of());
        }
        List<Item> rows = new ArrayList<>(uploads.size());
        for (int index = 0; index < uploads.size(); index++) {
            UploadData item = uploads.get(index);
            if (item != null) {
                rows.add(new Item(index, item.getResourceType(), item.getDescription()));
            }
        }
        return new McedtUploadsViewModel(rows);
    }

    /**
     * One staged upload row.
     *
     * @param index        int 0-based position in the session upload list
     * @param resourceType String resource type code
     * @param description  String upload description
     */
    public record Item(int index, String resourceType, String description) { }
}
