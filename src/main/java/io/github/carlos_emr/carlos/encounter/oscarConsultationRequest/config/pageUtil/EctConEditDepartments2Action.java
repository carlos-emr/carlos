/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.ScreenInput;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

public class EctConEditDepartments2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    @Override
    public String execute() throws ServletException, IOException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_admin,_admin.consult", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.consult)");
        }

        String id = this.getId();
        String delete = this.getDelete();
        String specialists[] = this.getSpecialists();

        if ((!delete.isEmpty() || request.getParameter("delete") != null) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // The button posts this word in every language; only its label is translated.
        boolean deleteRequested = "Delete".equals(delete);

        DepartmentDao DepartmentDao = SpringUtils.getBean(DepartmentDao.class);

        if (deleteRequested) {
            if (specialists.length > 0) {
                for (int i = 0; i < specialists.length; i++) {
                    DepartmentDao.remove(Integer.parseInt(specialists[i]));
                }
            }
            return "delete";
        }

        // not delete request, just update one entry
        Department Department;
        try {
            Department = DepartmentDao.find(Integer.parseInt(id));
        } catch (NumberFormatException invalid) {
            ScreenInput.badRequest(response, "A numeric department id is required.");
            return NONE;
        }
        if (Department == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        int updater = 0;
        request.setAttribute("name", Department.getName());

        request.setAttribute("id", id);

        request.setAttribute("annotation", Department.getAnnotation());


        request.setAttribute("upd", Integer.valueOf(updater));
        return SUCCESS;
    }

    public String getId() {
        return id;
    }

    @StrutsParameter
    public void setId(String id) {
        this.id = id;
    }

    public String getDelete() {
        MiscUtils.getLogger().debug("getter delete");
        if (delete == null)
            delete = new String();
        return delete;
    }

    @StrutsParameter
    public void setDelete(String str) {
        MiscUtils.getLogger().debug("setter delete");
        delete = str;
    }

    public String[] getSpecialists() {
        MiscUtils.getLogger().debug("getter specialists");
        if (specialists == null)
            specialists = new String[0];
        return specialists;
    }

    @StrutsParameter
    public void setSpecialists(String str[]) {
        MiscUtils.getLogger().debug("setter specialists");
        specialists = str;
    }

    String id;
    String delete;
    String specialists[];
}
