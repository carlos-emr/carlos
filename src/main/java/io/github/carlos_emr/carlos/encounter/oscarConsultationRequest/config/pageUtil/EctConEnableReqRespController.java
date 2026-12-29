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
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.ConsultationManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctConEnableReqRespController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final PropertyDao propertyDao;
    private final ConsultationServiceDao serviceDao;

    public EctConEnableReqRespController(SecurityInfoManager securityInfoManager, PropertyDao propertyDao,
            ConsultationServiceDao serviceDao) {
        this.securityInfoManager = securityInfoManager;
        this.propertyDao = propertyDao;
        this.serviceDao = serviceDao;
    }

    @RequestMapping(path = "/encounter/EnableConRequestResponse", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EnableRequestResponse.jsp")
    public String execute()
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


        ConsultationManager manager = new ConsultationManagerImpl();

        Property consultRequestEnabled = new Property(manager.CON_REQUEST_ENABLED);
        Property consultResponseEnabled = new Property(manager.CON_RESPONSE_ENABLED);

        List<Property> results = propertyDao.findByName(manager.CON_REQUEST_ENABLED);
        if (results.size() > 0) consultRequestEnabled = results.get(0);
        results = propertyDao.findByName(manager.CON_RESPONSE_ENABLED);
        if (results.size() > 0) consultResponseEnabled = results.get(0);

        consultRequestEnabled.setValue(this.isConsultRequestEnabled() ? manager.ENABLED_YES : null);
        consultResponseEnabled.setValue(this.isConsultResponseEnabled() ? manager.ENABLED_YES : null);

        propertyDao.merge(consultRequestEnabled);
        propertyDao.merge(consultResponseEnabled);

        ConsultationServices referringDocService = serviceDao.findReferringDoctorService(serviceDao.WITH_INACTIVE);
        if (referringDocService == null) referringDocService = new ConsultationServices(serviceDao.REFERRING_DOCTOR);
        if (this.isConsultResponseEnabled()) referringDocService.setActive(serviceDao.ACTIVE);
        else referringDocService.setActive(serviceDao.INACTIVE);

        serviceDao.merge(referringDocService);

        request.setAttribute("ENABLE_REQUEST_RESPONSE_UPDATED", "updated");
        return SUCCESS;
    }

    @FormField
    boolean consultRequestEnabled = false;
    @FormField
    boolean consultResponseEnabled = false;

    public boolean isConsultRequestEnabled() {
        return consultRequestEnabled;
    }

    public void setConsultRequestEnabled(boolean consultRequestEnabled) {
        this.consultRequestEnabled = consultRequestEnabled;
    }

    public boolean isConsultResponseEnabled() {
        return consultResponseEnabled;
    }

    public void setConsultResponseEnabled(boolean consultResponseEnabled) {
        this.consultResponseEnabled = consultResponseEnabled;
    }
}
