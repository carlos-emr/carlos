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
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.owasp.encoder.Encode;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctConEditSpecialistsController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final ProfessionalSpecialistDao professionalSpecialistDao;

    public EctConEditSpecialistsController(SecurityInfoManager securityInfoManager,
            ProfessionalSpecialistDao professionalSpecialistDao) {
        this.securityInfoManager = securityInfoManager;
        this.professionalSpecialistDao = professionalSpecialistDao;
    }

    @RequestMapping(path = "/encounter/EditSpecialists", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp")
    @Outcome(name = "delete", view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditSpecialists.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String execute() throws ServletException, IOException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_admin,_admin.consult", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.consult)");
        }

        String specId = this.getSpecId();
        String delete = this.getDelete();
        String specialists[] = this.getSpecialists();

        if ((!delete.isEmpty() || request.getParameter("delete") != null) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // The button posts this word in every language; only its label is translated.
        boolean deleteRequested = "Delete".equals(delete);

        if (deleteRequested) {
            if (specialists.length > 0) {
                for (int i = 0; i < specialists.length; i++) {
                    try {
                        ProfessionalSpecialist specialist = professionalSpecialistDao.find(Integer.parseInt(specialists[i]));
                        if (specialist != null) {
                            specialist.setDeleted(true);
                            professionalSpecialistDao.merge(specialist);
                            LogAction.addLogSynchronous(LoggedInInfo.getLoggedInInfoFromSession(request),
                                    LogConst.DELETE, "specialist id=" + specialist.getId());
                        }
                    } catch (NumberFormatException e) {
                        MiscUtils.getLogger().warn("Invalid specialist ID: {}", Encode.forJava(specialists[i]), e);
                    }
                }
            }
            return "delete";
        }

        // not delete request, just update one entry
        ProfessionalSpecialist professionalSpecialist;
        try {
            professionalSpecialist = professionalSpecialistDao.find(Integer.parseInt(specId));
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().warn("Invalid specialist ID for update: {}", Encode.forJava(specId), e);
            return ERROR;
        }
        if (professionalSpecialist == null) {
            MiscUtils.getLogger().warn("Specialist not found for ID: {}", Encode.forJava(specId));
            return ERROR;
        }

        int updater = 0;
        request.setAttribute("fName", professionalSpecialist.getFirstName());
        request.setAttribute("lName", professionalSpecialist.getLastName());
        request.setAttribute("proLetters", professionalSpecialist.getProfessionalLetters());

        request.setAttribute("address", professionalSpecialist.getStreetAddress());

        request.setAttribute("phone", professionalSpecialist.getPhoneNumber());
        request.setAttribute("fax", professionalSpecialist.getFaxNumber());
        request.setAttribute("website", professionalSpecialist.getWebSite());
        request.setAttribute("email", professionalSpecialist.getEmailAddress());
        request.setAttribute("specType", professionalSpecialist.getSpecialtyType());
        request.setAttribute("specId", specId);
        request.setAttribute("annotation", professionalSpecialist.getAnnotation());
        request.setAttribute("referralNo", professionalSpecialist.getReferralNo());
        request.setAttribute("institution", professionalSpecialist.getInstitutionId() != null
                ? professionalSpecialist.getInstitutionId().toString() : "");
        request.setAttribute("department", professionalSpecialist.getDepartmentId() != null
                ? professionalSpecialist.getDepartmentId().toString() : "");
        request.setAttribute("privatePhoneNumber", professionalSpecialist.getPrivatePhoneNumber());
        request.setAttribute("cellPhoneNumber", professionalSpecialist.getCellPhoneNumber());
        request.setAttribute("pagerNumber", professionalSpecialist.getPagerNumber());
        request.setAttribute("salutation", professionalSpecialist.getSalutation());
        request.setAttribute("hideFromView", professionalSpecialist.getHideFromView());
        request.setAttribute("eformId", professionalSpecialist.getEformId());

        request.setAttribute("upd", Integer.valueOf(updater));
        return SUCCESS;
    }

    public String getSpecId() {
        MiscUtils.getLogger().debug("getter Specid");
        if (specId == null)
            specId = new String();
        return specId;
    }

    public void setSpecId(String str) {
        MiscUtils.getLogger().debug("setter specId");
        specId = str;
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

    public String[] getSpecialists() {
        MiscUtils.getLogger().debug("getter specialists");
        if (specialists == null)
            specialists = new String[0];
        return specialists;
    }

    public void setSpecialists(String str[]) {
        MiscUtils.getLogger().debug("setter specialists");
        specialists = str;
    }

    @FormField
    String specId;
    @FormField
    String delete;
    @FormField
    String specialists[];
}
