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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.owasp.encoder.Encode;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctConEditInstitutionsController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final InstitutionDao institutionDao;

    public EctConEditInstitutionsController(SecurityInfoManager securityInfoManager, InstitutionDao institutionDao) {
        this.securityInfoManager = securityInfoManager;
        this.institutionDao = institutionDao;
    }

    @RequestMapping(path = "/encounter/EditInstitutions", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddInstitution.jsp")
    @Outcome(name = "delete", view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditInstitutions.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String execute() throws ServletException, IOException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_admin,_admin.consult", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.consult)");
        }

        String id = this.getId();
        String delete = this.getDelete();
        String institutions[] = this.getInstitutions();

        if ((!delete.isEmpty() || request.getParameter("delete") != null) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // The button posts this word in every language; only its label is translated.
        boolean deleteRequested = "Delete".equals(delete);

        if (deleteRequested) {
            if (institutions.length > 0) {
                for (int i = 0; i < institutions.length; i++) {
                    try {
                        int instId = Integer.parseInt(institutions[i]);
                        institutionDao.remove(instId);
                        LogAction.addLogSynchronous(LoggedInInfo.getLoggedInInfoFromSession(request),
                                LogConst.DELETE, "institution id=" + instId);
                    } catch (NumberFormatException e) {
                        MiscUtils.getLogger().warn("Invalid institution ID: {}", Encode.forJava(institutions[i]), e);
                    }
                }
            }
            return "delete";
        }

        // not delete request, just update one entry
        Institution institution;
        try {
            institution = institutionDao.find(Integer.parseInt(id));
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().warn("Invalid institution ID for update: {}", Encode.forJava(id), e);
            return ERROR;
        }
        if (institution == null) {
            MiscUtils.getLogger().warn("Institution not found for ID: {}", Encode.forJava(id));
            return ERROR;
        }

        int updater = 0;
        request.setAttribute("name", institution.getName());

        request.setAttribute("address", institution.getAddress());
        request.setAttribute("city", institution.getCity());
        request.setAttribute("province", institution.getProvince());
        request.setAttribute("postal", institution.getPostal());

        request.setAttribute("phone", institution.getPhone());
        request.setAttribute("fax", institution.getFax());
        request.setAttribute("website", institution.getWebsite());
        request.setAttribute("email", institution.getEmail());

        request.setAttribute("id", id);

        request.setAttribute("annotation", institution.getAnnotation());


        request.setAttribute("upd", Integer.valueOf(updater));
        return SUCCESS;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getDelete() {
        MiscUtils.getLogger().debug("getter delete");
        if (delete == null)
            delete = new String();
        return delete;
    }

    public void setDelete(String str) {
        MiscUtils.getLogger().debug("setter delete");
        delete = str;
    }

    public String[] getInstitutions() {
        MiscUtils.getLogger().debug("getter institutions");
        if (institutions == null)
            institutions = new String[0];
        return institutions;
    }

    public void setInstitutions(String str[]) {
        MiscUtils.getLogger().debug("setter institutions");
        institutions = str;
    }

    @FormField
    String id;
    @FormField
    String delete;
    @FormField
    String institutions[];
}
