/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementSearchBean;

/** What the Search tab of the chart sends. A field without a value does not narrow the search. */
public record ChartNoteSearchForm(String searchStartDate, String searchEndDate, Integer searchRoleId, String searchProviderNo,
        Integer searchProgramId, String searchText, String searchEncounterType) {

    /** @param byRole whether notes are chosen by role, which they are only while programs are on */
    CaseManagementSearchBean criteria(String patient, boolean byRole) {
        CaseManagementSearchBean criteria = new CaseManagementSearchBean(patient);
        criteria.setSearchStartDate(StringUtils.defaultString(searchStartDate));
        criteria.setSearchEndDate(StringUtils.defaultString(searchEndDate));
        criteria.setSearchProviderNo(searchProviderNo);
        criteria.setSearchText(searchText);
        criteria.setSearchEncounterType(searchEncounterType);
        if (searchProgramId != null) {
            criteria.setSearchProgramId(searchProgramId);
        }
        if (byRole && searchRoleId != null) {
            criteria.setSearchRoleId(searchRoleId);
        }
        return criteria;
    }
}
