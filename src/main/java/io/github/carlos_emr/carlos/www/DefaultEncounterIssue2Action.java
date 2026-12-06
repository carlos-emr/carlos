/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.www;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.daos.DefaultIssueDao;
import io.github.carlos_emr.carlos.model.DefaultIssue;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.log.LogAction;

/**
 * @author Administrator
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

public class DefaultEncounterIssue2Action extends ActionSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();



    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        String method = request.getParameter("method");
        if ("edit".equals(method)) {
            return edit();
        } else if ("editRemove".equals(method)) {
            return editRemove();
        }  else if ("save".equals(method)) {
            return save();
        }  else if ("remove".equals(method)) {
            return remove();
        } 
        return list();
    }

    public String list() {
        DefaultIssueDao issueDao = SpringUtils.getBean(DefaultIssueDao.class);
        if (issueDao == null) {
            return "list";
        }
        List<DefaultIssue> issueList = issueDao.findAll();
        if (issueList != null && issueList.size() > 0) {
            request.setAttribute("issueList", (issueList != null) ? issueList : new ArrayList<DefaultIssue>());
        }
        return "list";
    }

    private boolean saveDefaultIssuesToDb(String providerNo, String issueIds) {
        if (issueIds == null || issueIds.length() == 0) {
            return false;
        }
        DefaultIssueDao issueDao = SpringUtils.getBean(DefaultIssueDao.class);
        if (issueDao == null) {
            return false;
        }

        DefaultIssue defaultIssue = issueDao.getLastestDefaultIssue();
        if (defaultIssue == null) {
            defaultIssue = new DefaultIssue();
            defaultIssue.setAssignedtime(new Date());
        }
        defaultIssue.setUpdatetime(new Date());
        defaultIssue.setProviderNo(providerNo);
        defaultIssue.setIssueIds(issueIds);
        issueDao.saveDefaultIssue(defaultIssue);
        return true;
    }

    public String edit() {
        return "edit";
    }

    public String editRemove() {
        return "editRemove";
    }

    /**
     * The issues whose code is exactly the entered text (trimmed); none for blank text. The page
     * asks for issue codes; the earlier search matched the text anywhere in any code or
     * description, so "ICSW100" also assigned ICSW1000 (issue #4855). The code column is not
     * unique, so every issue with that exact code is returned, not just the first.
     */
    private static List<Issue> findIssuesByCode(IssueDAO issueDao, String enteredCode) {
        String code = enteredCode == null ? "" : enteredCode.trim();
        if (code.isEmpty()) {
            return new ArrayList<Issue>();
        }
        List<Issue> issues = issueDao.findIssueByCode(new String[]{code});
        return issues == null ? new ArrayList<Issue>() : issues;
    }

    public String save() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String issueNames = request.getParameter("issueNames");
        if (issueNames == null || issueNames.length() == 0) {
            return "list";
        }
        IssueDAO issueDao = (IssueDAO) SpringUtils.getBean(IssueDAO.class);
        if (issueDao == null) {
            return "list";
        }

        Set<Long> issueIdSet = new HashSet<Long>();
        String[] issueNamesArr = issueNames.split(",");
        for (String issueName : issueNamesArr) {
            for (Issue issue : findIssuesByCode(issueDao, issueName)) {
                issueIdSet.add(issue.getId());
            }
        }

        if (issueIdSet.size() == 0) {
            return "list";
        }

        StringBuilder strIds = new StringBuilder();
        for (Long issueId : issueIdSet) {
            strIds.append(issueId.toString() + ",");
        }
        strIds.deleteCharAt(strIds.length() - 1);

        LogAction.log("write", "assign default issues", strIds.toString(), request);

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        saveDefaultIssuesToDb(loggedInInfo.getLoggedInProviderNo(), strIds.toString());

        return list();
    }

    private void removeDefaultIssues(Set<Long> issueIdSet) {
        DefaultIssueDao issueDao = SpringUtils.getBean(DefaultIssueDao.class);
        if (issueDao == null) {
            return;
        }
        DefaultIssue issue = issueDao.getLastestDefaultIssue();
        if (issue == null) {
            return;
        }
        String issueIds = issue.getIssueIds();
        String[] issueIdArr = issueIds.split(",");
        StringBuilder strIds = new StringBuilder();
        for (String issueId : issueIdArr) {
            try {
                if (!issueIdSet.contains(Long.parseLong(issueId))) { // this issueId needn't to remove
                    strIds.append(issueId + ",");
                }
            } catch (NumberFormatException e) {
                MiscUtils.getLogger().info("Failed to parse the issue id!");
            }
        }

        if (strIds.length() == 0) { // delete the default issue's record
            issueDao.remove(issue.getId());
        } else {
            strIds.deleteCharAt(strIds.length() - 1);
            issue.setIssueIds(strIds.toString());
            issueDao.saveDefaultIssue(issue);
        }
    }

    public String remove() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String issueNames = request.getParameter("issueNames");
        if (issueNames == null || issueNames.length() == 0) {
            return "list";
        }
        IssueDAO issueDao = (IssueDAO) SpringUtils.getBean(IssueDAO.class);
        if (issueDao == null) {
            return "list";
        }

        Set<Long> issueIdSet = new HashSet<Long>();
        String[] issueNamesArr = issueNames.split(",");
        StringBuilder idSb = new StringBuilder();
        for (String issueName : issueNamesArr) {
            for (Issue issue : findIssuesByCode(issueDao, issueName)) {
                if (issueIdSet.add(issue.getId())) {
                    idSb.append(issue.getId().toString() + ",");
                }
            }
        }

        if (issueIdSet.size() == 0) {
            return list();
        }

        idSb.deleteCharAt(idSb.length() - 1);

        LogAction.log("remove", "remove default issues", idSb.toString(), request);

        removeDefaultIssues(issueIdSet);

        return list();
    }

}
