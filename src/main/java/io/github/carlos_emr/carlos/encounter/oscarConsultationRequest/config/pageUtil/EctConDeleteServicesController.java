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
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctConDeleteServicesController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final ConsultationServiceDao consultationServiceDao;
    private final SecurityInfoManager securityInfoManager;

    public EctConDeleteServicesController(ConsultationServiceDao consultationServiceDao,
            SecurityInfoManager securityInfoManager) {
        this.consultationServiceDao = consultationServiceDao;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/encounter/DelService", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/DeleteServices.jsp")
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

        String servs[] = this.getService();
        if (servs.length > 0) {

            for (String serv : this.getService()) {
                ConsultationServices cs = consultationServiceDao.find(Integer.valueOf(serv));
                if (cs != null) {
                    cs.setActive(consultationServiceDao.INACTIVE);
                    consultationServiceDao.merge(cs);
                }
            }
        }
        return SUCCESS;
    }
    public String[] getService() {
        if (service == null)
            service = new String[0];
        return service;
    }

    public void setService(String str[]) {
        service = str;
    }

    @FormField
    String service[];
}
