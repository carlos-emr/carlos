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
 * Modifications made by CARLOS Contributors in 2026: render native medication precision.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The patient's issues as the check list that the chart and its note editor show. */
@Service
public class CaseManagementIssueListLoader {
    private final CaseManagementManager caseManagementMgr;
    private final IssueDAO issueDao;
    private final CaseManagementNoteDAO caseManagementNoteDao;

    public CaseManagementIssueListLoader(CaseManagementManager caseManagementMgr, IssueDAO issueDao,
            @Qualifier("caseManagementNoteDAO") CaseManagementNoteDAO caseManagementNoteDao) {
        this.caseManagementMgr = caseManagementMgr;
        this.issueDao = issueDao;
        this.caseManagementNoteDao = caseManagementNoteDao;
    }

    void addLocalIssues(LoggedInInfo actor, String providerNo, List<CheckBoxBean> checkBoxBeanList, Integer demographicNo,
            boolean hideInactiveIssues, Integer programId) {
        List<CaseManagementIssue> localIssues = caseManagementMgr.getIssues(demographicNo, hideInactiveIssues ? false : null);
        if (localIssues.isEmpty()) {
            return;
        }
        Set<Long> usedIssueIds = caseManagementNoteDao.findUsedIssueIds(demographicNo,
                localIssues.stream().map(CaseManagementIssue::getId).toList());

        Set<Long> writable = actor != null && providerNo.equals(actor.getLoggedInProviderNo())
                ? caseManagementMgr.writableIssueIdsForDisplay(actor, programId, localIssues) : Set.of();
        for (CaseManagementIssue cmi : localIssues) {
            CheckBoxBean checkBoxBean = new CheckBoxBean();

            checkBoxBean.setIssue(cmi);

            IssueDisplay issueDisplay = getIssueDisplay(cmi, writable.contains(cmi.getId()));
            checkBoxBean.setIssueDisplay(issueDisplay);

            checkBoxBean.setUsed(usedIssueIds.contains(cmi.getId()));

            checkBoxBeanList.add(checkBoxBean);
        }
    }

    /** @param actor the signed-in user, whose rights decide whether the issue may be changed; null grants nothing */
    IssueDisplay getIssueDisplay(LoggedInInfo actor, String providerNo, Integer programId, CaseManagementIssue cmi) {
        return getIssueDisplay(cmi, actor != null && providerNo.equals(actor.getLoggedInProviderNo())
                && caseManagementMgr.canWriteIssue(actor, cmi, programId));
    }

    private IssueDisplay getIssueDisplay(CaseManagementIssue cmi, boolean writable) {
        IssueDisplay issueDisplay = new IssueDisplay();
        issueDisplay.writeAccess = writable;

        issueDisplay.acute = cmi.isAcute() ? "acute" : "chronic";
        issueDisplay.certain = cmi.isCertain() ? "certain" : "uncertain";

        long issueId = cmi.getIssue_id();
        Issue issue = issueDao.getIssue(issueId);

        issueDisplay.code = issue.getCode();
        issueDisplay.codeType = CarlosProperties.getInstance().getProperty("COMMUNITY_ISSUE_CODETYPE").toUpperCase(Locale.ROOT);
        issueDisplay.description = issue.getDescription();
        issueDisplay.location = "local";
        issueDisplay.major = cmi.isMajor() ? "major" : "not major";
        issueDisplay.priority = issue.getPriority();
        issueDisplay.resolved = cmi.isResolved() ? "resolved" : "unresolved";
        issueDisplay.role = issue.getRole();
        issueDisplay.sortOrderId = issue.getSortOrderId();

        return issueDisplay;
    }

    static void sortIssuesByOrderId(List<CheckBoxBean> checkBoxBeanList) {
        Comparator<CheckBoxBean> cbbComparator = new Comparator<CheckBoxBean>() {
            public int compare(CheckBoxBean o1, CheckBoxBean o2) {
                if (o1.getIssueDisplay() != null && o2.getIssueDisplay() != null && o1.getIssueDisplay().sortOrderId != null && o2.getIssueDisplay().sortOrderId != null) {
                    return (o1.getIssueDisplay().sortOrderId.compareTo(o2.getIssueDisplay().sortOrderId));
                } else return (0);
            }
        };

        Collections.sort(checkBoxBeanList, cbbComparator);
    }
}
