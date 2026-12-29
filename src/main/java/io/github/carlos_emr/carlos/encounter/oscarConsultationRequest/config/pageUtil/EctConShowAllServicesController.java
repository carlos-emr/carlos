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
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctConShowAllServicesController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationServiceDao consultationServiceDao;

    public EctConShowAllServicesController(SecurityInfoManager securityInfoManager,
            ConsultationServiceDao consultationServiceDao) {
        this.securityInfoManager = securityInfoManager;
        this.consultationServiceDao = consultationServiceDao;
    }

    @RequestMapping(path = "/encounter/ShowAllServices", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "list", view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/ShowAllServices.jsp")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/DisplayService.jsp")
    public String execute()
            throws ServletException, IOException {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_con", "r", null)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        String serviceId = this.getServiceId();
        if (serviceId.isBlank()) {
            return "list";
        }
        if (!serviceId.matches("[0-9]{1,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid consultation service");
            return NONE;
        }

        if (consultationServiceDao.find(Integer.parseInt(serviceId)) == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Consultation service not found");
            return NONE;
        }
        request.setAttribute("serviceId", serviceId);
        request.setAttribute("serviceDesc", serviceDesc);
        return SUCCESS;
    }

    public String getServiceId() {
        MiscUtils.getLogger().debug("getter showall.Service");
        if (service == null)
            service = new String();
        return service;
    }

    public void setServiceId(@FormField String str) {
        MiscUtils.getLogger().debug("setter showall.Service");
        service = str;
    }

    public String getServiceDesc() {
        if (serviceDesc == null)
            serviceDesc = new String();
        return serviceDesc;
    }

    public void setServiceDesc(String str) {
        serviceDesc = str;
    }

    String service;
    @FormField
    String serviceDesc;
}
