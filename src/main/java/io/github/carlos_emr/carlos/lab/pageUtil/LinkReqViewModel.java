/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

/**
 * View model for {@code lab/LinkReq.jsp}, the window that links a laboratory report to a requisition.
 *
 * @param table String report table name
 * @param rptid String report identifier
 * @param requestDate String formatted requisition date for the current link, or empty string when absent
 * @param requisitionGone boolean {@code true} when the selected requisition disappeared before saving
 * @param requisitions List of selectable requisition options
 * @since 2027-01-01
 */
public record LinkReqViewModel(
        String table,
        String rptid,
        String requestDate,
        boolean requisitionGone,
        List<Option> requisitions) {

    /** Creates an immutable view model copy. */
    public LinkReqViewModel {
        requisitions = requisitions == null ? List.of() : List.copyOf(requisitions);
    }

    /**
     * One selectable requisition entry.
     *
     * @param reference String posted value identifying the requisition
     * @param label String display text shown in the dropdown
     * @param selected boolean {@code true} when currently linked to the report
     */
    public record Option(String reference, String label, boolean selected) {
    }
}
