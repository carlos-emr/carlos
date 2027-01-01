/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/admin/admindisplaymygroup.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

/**
 * View model for the administration schedule group list ({@code admin/admindisplaymygroup.jsp}).
 *
 * @param members List&lt;MemberRow&gt; group membership rows
 * @since 2026-12-31
 */
public record AdminGroupListViewModel(List<MemberRow> members) {

    public AdminGroupListViewModel {
        members = List.copyOf(members);
    }

    /**
     * One membership row rendered in the administration group table.
     *
     * @param groupNo      String group identifier
     * @param checkboxName String checkbox name ({@code <mygroup_no><provider_no>})
     * @param providerName String formatted {@code lastName,firstName}
     * @param shaded       boolean whether the row uses alternating {@code table-info} shading
     */
    public record MemberRow(String groupNo, String checkboxName, String providerName, boolean shaded) {
    }
}
