/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.admin.gate;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ClinicNbr;

/**
 * Immutable view model for {@code /WEB-INF/jsp/admin/clinicNbrManage.jsp}.
 *
 * @param nbrList active clinic NBR records ordered for selection
 * @param startTime server start time string for the administration page header
 * @param roleName session role/user composite string for defense-in-depth tags
 * @since 2026-12-18
 */
public record ClinicNbrManageViewModel(
        List<ClinicNbr> nbrList,
        String startTime,
        String roleName) {

    public ClinicNbrManageViewModel {
        nbrList = nbrList == null ? List.of() : List.copyOf(nbrList);
        startTime = startTime == null ? "" : startTime;
        roleName = roleName == null ? "," : roleName;
    }

    public List<ClinicNbr> getNbrList() {
        return nbrList;
    }

    public String getStartTime() {
        return startTime;
    }

    public String getRoleName() {
        return roleName;
    }
}
