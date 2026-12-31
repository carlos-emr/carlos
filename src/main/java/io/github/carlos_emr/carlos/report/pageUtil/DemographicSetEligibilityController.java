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

import java.util.LinkedHashSet;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * @author Jay Gallagher
 */

import org.springframework.web.bind.annotation.PostMapping;

@PageController
public class DemographicSetEligibilityController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public DemographicSetEligibilityController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @PostMapping("/report/SetEligibility")
    @RequiresPrivilege(value = "_report", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/oscarReport/demographicSetEdit.jsp")
    public String execute(HttpServletRequest request) throws java.io.IOException {
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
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
        if (!ReportCohortAccessResolver.withSecurityManager(securityInfoManager)
                .filterAllowedDemographics(actor, patients, "_demographic", "w").containsAll(patients)) {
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
}
