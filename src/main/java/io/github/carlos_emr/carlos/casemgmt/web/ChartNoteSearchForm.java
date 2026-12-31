/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
