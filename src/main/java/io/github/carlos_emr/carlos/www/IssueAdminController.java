/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

package io.github.carlos_emr.carlos.www;

import java.util.Date;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.services.IssueAdminManager;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dto.IssueAdminFormDto;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

// use your IDE to handle imports

@PageController
public class IssueAdminController extends PageSupport {
    private static Logger log = MiscUtils.getLogger();

    private final IssueAdminManager mgr;

    private final SecRoleDao secRoleDao;
    private final SecurityInfoManager securityInfoManager;

    public IssueAdminController(IssueAdminManager mgr, SecRoleDao secRoleDao, SecurityInfoManager securityInfoManager) {
        this.mgr = mgr;
        this.secRoleDao = secRoleDao;
        this.securityInfoManager = securityInfoManager;
    }

    private void requireIssuePrivilege(LoggedInInfo loggedInInfo, String right) {
        if (loggedInInfo == null
                || (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", right, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.issueEditor", right, null))) {
            throw new SecurityException("missing required sec object (_admin or _admin.issueEditor)");
        }
    }

    @GetOrPostMapping("/issueAdmin")
    @RequiresPrivilege({"_admin", "_admin.issueEditor"})
    @Outcome(name = "list", view = "/WEB-INF/jsp/admin/issues/issueAdminList.jsp")
    @Outcome(name = "edit", view = "/WEB-INF/jsp/admin/issues/issueAdminForm.jsp")
    @Outcome(name = "input", status = 400)
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        String mtd = request.getParameter("method");
        if ("cancel".equals(mtd)) {
            return cancel(request);
        } else if ("delete".equals(mtd)) {
            return delete(request, response, messages);
        } else if ("edit".equals(mtd)) {
            return edit(request, response, messages);
        } else if ("save".equals(mtd)) {
            return save(request, response, messages);
        }
        return list(request);
    }

    public String cancel(HttpServletRequest request) {
        return list(request);
    }

    public String delete(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        if (log.isDebugEnabled()) {
            log.debug("entering 'delete' method...");
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requireIssuePrivilege(loggedInInfo, "w");
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        String rawId = StringUtils.trimToNull(request.getParameter("issueAdmin.id"));
        if (rawId == null) {
            rawId = StringUtils.trimToNull(request.getParameter("id"));
        }
        if (rawId == null) {
            messages.addError("issueAdmin.missing");
            return list(request);
        }
        Long targetId = parsePositiveLong(rawId);
        if (targetId == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Issue existing = mgr.getIssueAdmin(String.valueOf(targetId));
        if (existing == null) {
            messages.addError("issueAdmin.missing");
            return list(request);
        }
        if (!isEditableCustomIssue(existing)) {
            messages.addErrorText("System coding issues cannot be deleted.");
            return list(request);
        }
        mgr.removeIssueAdmin(String.valueOf(targetId));
        LogAction.addLogSynchronous(loggedInInfo, "IssueAdmin.delete", "issueId=" + targetId);
        messages.addNote("issueAdmin.deleted");

        return list(request);
    }

    public String edit(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        if (log.isDebugEnabled()) {
            log.debug("entering 'edit' method...");
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requireIssuePrivilege(loggedInInfo, "w");

        String issueAdminId = StringUtils.trimToNull(request.getParameter("id"));
        // null issueAdminId indicates an add
        if (issueAdminId != null) {
            Long parsedId = parsePositiveLong(issueAdminId);
            if (parsedId == null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            Issue issueEntity = mgr.getIssueAdmin(String.valueOf(parsedId));
            if (issueEntity == null) {
                messages.addError("issueAdmin.missing");
                return list(request);
            }
            if (!isEditableCustomIssue(issueEntity)) {
                messages.addErrorText("System coding issues cannot be modified.");
                return list(request);
            }
            request.setAttribute("issueRole", issueEntity.getRole());
            this.setIssueAdmin(IssueAdminFormDto.from(issueEntity));
        }

        request.setAttribute("caisiRoles", secRoleDao.findAll());
        return "edit";
    }

    public String list(HttpServletRequest request) {
        if (log.isDebugEnabled()) {
            log.debug("entering 'list' method...");
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requireIssuePrivilege(loggedInInfo, "r");

        request.setAttribute("issueAdmins", mgr.getIssueAdmins());
        return "list";
    }

    public String save(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        if (log.isDebugEnabled()) {
            log.debug("entering 'save' method...");
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        requireIssuePrivilege(loggedInInfo, "w");
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        IssueAdminFormDto dto = this.getIssueAdmin();
        if (dto == null) {
            dto = new IssueAdminFormDto();
        }

        Long targetId = dto.getId();
        if (targetId == null) {
            String rawId = StringUtils.trimToNull(request.getParameter("id"));
            if (rawId != null) {
                targetId = parsePositiveLong(rawId);
                if (targetId == null) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
            }
        } else if (targetId <= 0) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Issue entity;
        boolean isUpdate = targetId != null && targetId > 0;
        if (isUpdate) {
            entity = mgr.getIssueAdmin(String.valueOf(targetId));
            if (entity == null) {
                messages.addError("issueAdmin.missing");
                return list(request);
            }
            if (!isEditableCustomIssue(entity)) {
                messages.addErrorText("System coding issues cannot be modified.");
                return list(request);
            }
            if (StringUtils.isBlank(entity.getType())) {
                entity.setType(Issue.CUSTOM_ISSUE);
            }
        } else {
            entity = new Issue();
            entity.setType(Issue.CUSTOM_ISSUE);
        }

        String newCode = StringUtils.trimToNull(dto.getCode());
        String newDescription = StringUtils.trimToNull(dto.getDescription());
        if (newCode == null || newDescription == null) {
            messages.addErrorText("Code and description are required.");
            request.setAttribute("caisiRoles", secRoleDao.findAll());
            return "edit";
        }
        if (newCode.length() > 20) {
            messages.addErrorText("Issue code must be 20 characters or fewer.");
            request.setAttribute("caisiRoles", secRoleDao.findAll());
            return "edit";
        }
        if (newDescription.length() > 255) {
            messages.addErrorText("Issue description must be 255 characters or fewer.");
            request.setAttribute("caisiRoles", secRoleDao.findAll());
            return "edit";
        }

        String normalizedRole = StringUtils.trimToEmpty(dto.getRole());
        if (normalizedRole.isEmpty()) {
            messages.addErrorText("Issue role is required.");
            request.setAttribute("caisiRoles", secRoleDao.findAll());
            return "edit";
        }
        if (normalizedRole.length() > 100) {
            messages.addErrorText("Issue role must be 100 characters or fewer.");
            request.setAttribute("caisiRoles", secRoleDao.findAll());
            return "edit";
        }
        List<io.github.carlos_emr.carlos.commn.model.SecRole> allRoles = secRoleDao.findAll();
        if (allRoles != null && !allRoles.isEmpty()) {
            boolean roleValid = false;
            for (io.github.carlos_emr.carlos.commn.model.SecRole secRole : allRoles) {
                if (secRole != null && normalizedRole.equals(secRole.getName())) {
                    roleValid = true;
                    break;
                }
            }
            if (!roleValid) {
                messages.addErrorText("Selected role is not valid.");
                request.setAttribute("caisiRoles", allRoles);
                return "edit";
            }
        }

        // issue code cannot be duplicated (case-insensitive to match MySQL utf8mb4_general_ci)
        Long currentId = entity.getId();
        List<Issue> candidates = mgr.findCandidatesByCode(newCode);
        if (candidates != null) {
            for (Issue existing : candidates) {
                if (existing != null
                        && newCode.equalsIgnoreCase(existing.getCode())
                        && !Objects.equals(existing.getId(), currentId)) {
                    messages.addError("issueAdmin.code.exist");
                    request.setAttribute("caisiRoles", allRoles);
                    return "edit";
                }
            }
        }

        entity.setCode(newCode);
        entity.setDescription(newDescription);
        entity.setRole(normalizedRole);
        entity.setUpdate_date(new Date());

        mgr.saveIssueAdmin(entity);
        LogAction.addLogSynchronous(loggedInInfo, isUpdate ? "IssueAdmin.update" : "IssueAdmin.create",
                "issueId=" + entity.getId());
        messages.addNote("issueAdmin.saved");

        return list(request);
    }

    private static boolean isEditableCustomIssue(Issue issue) {
        if (issue == null) {
            return false;
        }
        String type = issue.getType();
        return Issue.CUSTOM_ISSUE.equals(type) || StringUtils.isBlank(type);
    }

    private static Long parsePositiveLong(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        try {
            long val = Long.parseLong(raw.trim());
            return val > 0 ? val : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    @FormField
    private IssueAdminFormDto issueAdmin = new IssueAdminFormDto();

    @PageAttribute
    public IssueAdminFormDto getIssueAdmin() {
        return issueAdmin;
    }

    public void setIssueAdmin(IssueAdminFormDto issueAdmin) {
        this.issueAdmin = issueAdmin;
    }
}
