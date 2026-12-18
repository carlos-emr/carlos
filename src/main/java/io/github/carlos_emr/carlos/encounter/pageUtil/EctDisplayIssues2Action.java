/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */


package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.utility.CppUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;

public class EctDisplayIssues2Action extends EctDisplayAction {
    private String cmd = "unresolvedIssues";

    private CaseManagementManager caseManagementMgr;

    public void setCaseManagementManager(CaseManagementManager caseManagementMgr) {
        this.caseManagementMgr = caseManagementMgr;
    }

    @Override
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO navBarDisplayDAO) {

        LoggedInInfo loggedInInfo = getLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        // Left heading is a static label, not a click action (issue #3444):
        // clicking it used to only clear the legacy check_issue field and
        // resubmit the form, which is a no-op under the normal unfiltered
        // state. Individual issue items below remain the real filter controls.
        navBarDisplayDAO.setLeftHeading(getText("encounter.NavBar.unresolvedIssues"));

        // Right heading keeps the "+" affordance other panels use for visual
        // consistency, but it's a deliberate no-op here: there is no quick-add
        // action for issues from this navbar (the left heading above is now
        // static too, per issue #3444).
        String url = "return false;";
        navBarDisplayDAO.setRightURL(url);
        navBarDisplayDAO.setRightHeadingID(cmd); // no menu so set div id to unique id for this action

        // grab all of the diseases associated with patient and add a list item for each
        List<CaseManagementIssue> issues = null;
        int demographicId = Integer.parseInt(bean.getDemographicNo());
        issues = caseManagementMgr.getIssues(demographicId);
        String programId = ChartProgramContext.resolve(request);
        issues = caseManagementMgr.filterIssues(loggedInInfo, providerNo, issues, programId);

        List<CaseManagementIssue> issues_unr = new ArrayList<CaseManagementIssue>();
        //only list unresolved issues
        for (CaseManagementIssue issue : issues) {
            if (containsIssue(CppUtils.cppCodes, issue.getIssue().getCode())) {
                continue;
            }
            if (!issue.isResolved()) {
                boolean dup = false;
                for (CaseManagementIssue tmp : issues_unr) {
                    if (issue.getIssue_id() == tmp.getIssue_id()) {
                        dup = true;
                        break;
                    }
                }
                if (!dup)
                    issues_unr.add(issue);
            }
        }


        for (int idx = 0; idx < issues_unr.size(); ++idx) {
            NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();

            CaseManagementIssue issue = issues_unr.get(idx);
            String tmp = issue.getIssue().getDescription();

            String strTitle = StringUtils.maxLenString(tmp, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);

            item.setTitle(SafeEncode.forHtmlContent(strTitle));
            item.setLinkTitle(tmp);
            url = "setIssueCheckbox('" + issue.getId() + "');return filter(false);";
            item.setURL(url);
            navBarDisplayDAO.addItem(item);
        }


        return true;
    }

    public String getCmd() {
        return cmd;
    }

    public boolean containsIssue(String[] issues, String issueCode) {
        for (String caseManagementIssue : issues) {
            if (caseManagementIssue.equals(issueCode)) {
                return (true);
            }
        }
        return false;
    }
}
