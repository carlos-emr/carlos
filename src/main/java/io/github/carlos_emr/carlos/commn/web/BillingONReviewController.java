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

package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsDateSerializer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * @author mweston4
 */


@PageController
public class BillingONReviewController extends PageSupport {
    private final ClinicDAO clinicDao;
    private final DemographicDao demographicDao;
    private final SecurityInfoManager securityInfoManager;
    private static final ObjectMapper objectMapper = new ObjectMapper();

    static {
        SimpleModule module = new SimpleModule();
        module.addSerializer(java.sql.Date.class, new JsDateSerializer());
        objectMapper.registerModule(module);
    }

    public BillingONReviewController(ClinicDAO clinicDao, DemographicDao demographicDao,
            SecurityInfoManager securityInfoManager) {
        this.clinicDao = clinicDao;
        this.demographicDao = demographicDao;
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/BillingONReview")
    @RequiresSignIn("which right it needs depends on the request: _billing or _demographic")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if ("getClinic".equals(request.getParameter("method"))) {
            return getClinic(request, response);
        }
        return getDemographic(request, response);
    }

    public String getDemographic(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        final int patient;
        try {
            patient = PatientReadAccess.requestedPatient(request, true);
        } catch (IllegalArgumentException invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        PatientReadAccess.requirePatient(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request),
                patient, "_demographic", SecurityInfoManager.READ);
        Demographic demographic = demographicDao.getDemographic(Integer.toString(patient));

        String json = objectMapper.writeValueAsString(demographic);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8)); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- JSON API response with application/json content-type
        // The JSON is the whole answer: NONE stops Struts from resolving a result after it.
        return NONE;
    }

    public String getClinic(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // The clinic row is billing metadata (billing numbers, addresses): billing read, checked before the lookup.
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        Clinic clinic = clinicDao.getClinic();
        String json = objectMapper.writeValueAsString(clinic);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
        return NONE;
    }
}
