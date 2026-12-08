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

import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.services.IssueAdminManager;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dto.IssueAdminFormDto;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

// use your IDE to handle imports
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

public class IssueAdmin2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private static Logger log = MiscUtils.getLogger();

    private IssueAdminManager mgr = SpringUtils.getBean(IssueAdminManager.class);

    private SecRoleDao secRoleDao = SpringUtils.getBean(SecRoleDao.class);
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    public String execute() {
        String mtd = request.getParameter("method");
        if ("cancel".equals(mtd)) {
            return cancel();
        } else if ("delete".equals(mtd)) {
            return delete();
        } else if ("edit".equals(mtd)) {
            return edit();
        } else if ("save".equals(mtd)) {
            return save();
        }
        return list();
    }

    public String cancel() {
        return list();
    }

    public String delete() {
        if (log.isDebugEnabled()) {
            log.debug("entering 'delete' method...");
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        mgr.removeIssueAdmin(request.getParameter("issueAdmin.id"));
        addActionMessage(getText("issueAdmin.deleted"));

        return list();
    }

    public String edit() {
        if (log.isDebugEnabled()) {
            log.debug("entering 'edit' method...");
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        String issueAdminId = request.getParameter("id");
        // null issueAdminId indicates an add
        if (issueAdminId != null) {
            Issue issueEntity = mgr.getIssueAdmin(issueAdminId);
            if (issueEntity == null) {
                addActionError(getText("issueAdmin.missing"));
                return "list";
            }
            request.setAttribute("issueRole", issueEntity.getRole());
            this.setIssueAdmin(IssueAdminFormDto.from(issueEntity));
        }

        request.setAttribute("caisiRoles", secRoleDao.findAll());
        return "edit";
    }

    public String list() {
        if (log.isDebugEnabled()) {
            log.debug("entering 'list' method...");
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        request.setAttribute("issueAdmins", mgr.getIssueAdmins());
        return "list";
    }

    public String save() {
        if (log.isDebugEnabled()) {
            log.debug("entering 'save' method...");
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        if (!"POST".equals(request.getMethod())) {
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
                try {
                    targetId = Long.valueOf(rawId);
                } catch (NumberFormatException e) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
            }
        }

        Issue entity;
        if (targetId != null && targetId > 0) {
            entity = mgr.getIssueAdmin(String.valueOf(targetId));
            if (entity == null) {
                addActionError(getText("issueAdmin.missing"));
                return list();
            }
        } else {
            entity = new Issue();
        }

        // issue code cannot be duplicated
        String newCode = dto.getCode();
        Long currentId = entity.getId();
        List<Issue> issueAdmins = mgr.getIssueAdmins();
        if (issueAdmins != null && newCode != null) {
            for (Iterator<Issue> it = issueAdmins.iterator(); it.hasNext(); ) {
                Issue existing = it.next();
                if (newCode.equals(existing.getCode()) && !Objects.equals(existing.getId(), currentId)) {
                    addActionError(getText("issueAdmin.code.exist"));
                    request.setAttribute("caisiRoles", secRoleDao.findAll());
                    return "edit";
                }
            }
        }

        entity.setCode(dto.getCode());
        entity.setDescription(dto.getDescription());
        entity.setRole(dto.getRole());
        entity.setUpdate_date(new Date());

        mgr.saveIssueAdmin(entity);
        addActionMessage(getText("issueAdmin.saved"));

        return list();
    }

    private IssueAdminFormDto issueAdmin = new IssueAdminFormDto();

    @StrutsParameter(depth = 1)
    public IssueAdminFormDto getIssueAdmin() {
        return issueAdmin;
    }

    @StrutsParameter
    public void setIssueAdmin(IssueAdminFormDto issueAdmin) {
        this.issueAdmin = issueAdmin;
    }
}
