/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from quickCodeList.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.gate;

import java.util.List;

/**
 * View model for the disease registry quick code list fragment ({@code quickCodeList.jsp}).
 *
 * @param quickLists List<QuickList> non-empty quick lists sorted case-insensitively by name
 * @since 2026-12-31
 */
public record QuickCodeListViewModel(List<QuickList> quickLists) {

    /**
     * Returns an empty quick code list view model.
     *
     * @return QuickCodeListViewModel empty model
     */
    public static QuickCodeListViewModel empty() {
        return new QuickCodeListViewModel(List.of());
    }

    /**
     * One quick list column rendered on the fragment.
     *
     * @param name           String quick list name
     * @param allInPatientDx boolean true when every item in the list is already in the patient's Dx
     * @param items          List<CodeItem> remaining items sorted case-insensitively by description
     */
    public record QuickList(String name, boolean allInPatientDx, List<CodeItem> items) {
    }

    /**
     * Single diagnosis code checkbox entry.
     *
     * @param type         String coding system name
     * @param dxSearchCode String diagnosis code
     * @param description  String diagnosis description
     */
    public record CodeItem(String type, String dxSearchCode, String description) {
    }
}
