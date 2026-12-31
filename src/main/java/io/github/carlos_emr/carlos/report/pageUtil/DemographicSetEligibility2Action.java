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


package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.Set;
import java.util.LinkedHashSet;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.report.data.DemographicSets;

/**
 * @author Jay Gallagher
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

public class DemographicSetEligibility2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    @Override
    public String execute() throws java.io.IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(actor, "_report", "w", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }

        String[] selection = request.getParameterValues("demoNo");
        if (selection == null) return SUCCESS;
        Set<Integer> patients = new LinkedHashSet<>();
        for (String raw : selection) {
            String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(raw);
            if (patient == null || !securityInfoManager.hasPrivilege(actor, "_report", "w", patient)) {
                throw new SecurityException("Invalid or inaccessible patient");
            }
            patients.add(Integer.valueOf(patient));
        }
        // Check the entire selection, including chart locks and active site/team scope, before any write.
        // The set is changed (_report write, above), not the patient: reading the patient is enough.
        if (!ReportCohortAccessResolver.withSecurityManager(securityInfoManager)
                .filterAllowedDemographics(actor, patients, "_demographic", "r").containsAll(patients)) {
            throw new SecurityException("Patient outside reporting scope");
        }
        String setName = request.getParameter("setName");
        DemographicSets dsets = new DemographicSets();
        boolean delete = "Delete".equals(request.getParameter("delete"));
        for (Integer patient : patients) {
            if (delete) {
                dsets.setDemographicDelete(setName, patient.toString());
            } else {
                dsets.setDemographicIneligible(setName, patient.toString());
            }
        }
        return SUCCESS;
    }

    public DemographicSetEligibility2Action() {
    }

}
