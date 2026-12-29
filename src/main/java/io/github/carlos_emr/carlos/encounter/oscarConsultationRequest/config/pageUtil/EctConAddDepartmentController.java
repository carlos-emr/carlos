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
import java.util.ResourceBundle;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctConAddDepartmentController extends PageSupport {
    private final DepartmentDao DepartmentDao;
    private final SecurityInfoManager securityInfoManager;

    public EctConAddDepartmentController(DepartmentDao DepartmentDao, SecurityInfoManager securityInfoManager) {
        this.DepartmentDao = DepartmentDao;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/encounter/AddDepartment", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddDepartment.jsp")
    @Outcome(name = "edited", view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditDepartments.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute EctConAddDepartmentForm form,
            Model model, PageMessages messages)
            throws ServletException, IOException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_admin,_admin.consult", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.consult)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        int whichType = form.getWhichType();
        if (whichType != 1 && whichType != 2) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        boolean editing = whichType == 2;
        if (editing) request.setAttribute("upd", true);
        Department Department = editing ? DepartmentDao.find(Integer.valueOf(form.getId())) : new Department();
        if (Department == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        // The lists show the name as the link to edit an entry, so one without a name cannot be opened again.
        if (form.getName() == null || form.getName().isBlank()) {
            messages.addErrorText(ResourceBundle.getBundle("oscarResources", request.getLocale())
                    .getString("encounter.oscarConsultationRequest.config.msgNameRequired"));
            showForm(form, model);
            return SUCCESS;
        }
        populateFields(form, Department);
        if (editing) DepartmentDao.merge(Department);
        else DepartmentDao.persist(Department);

        form.resetForm();
        // An emptied form that still names this entry would store its empty boxes on the next Update.
        if (editing) return "edited";

        String added = "" + Department.getName();
        request.setAttribute("Added", added);
        showForm(form, model);
        return SUCCESS;
    }

    /** What the form of the page shows. */
    private void showForm(EctConAddDepartmentForm form, Model model) {
        model.addAttribute("name", form.getName());
        model.addAttribute("id", form.getId());
        model.addAttribute("annotation", form.getAnnotation());
    }

    private void populateFields(EctConAddDepartmentForm form, Department Department) {
        Department.setName(form.getName());
        Department.setAnnotation(form.getAnnotation());
    }
}
