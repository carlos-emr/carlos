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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingONReview2Action.java.
 */

package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsDateSerializer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Gives the master record of a patient as JSON. No page of CARLOS asks for it; the address is kept (issue #5332). */
@Controller
public class BillingPatientLookupController {

    private static final ObjectMapper JSON = new ObjectMapper().registerModule(
            new SimpleModule().addSerializer(java.sql.Date.class, new JsDateSerializer()));

    private final DemographicDao patients;
    private final SecurityInfoManager rights;

    public BillingPatientLookupController(DemographicDao patients, SecurityInfoManager rights) {
        this.patients = patients;
        this.rights = rights;
    }

    @GetMapping("/BillingONReview")
    @RequiresPrivilege("_demographic")
    public void patient(HttpServletRequest request, LoggedInInfo user, HttpServletResponse response) throws IOException {
        int patient;
        try {
            patient = PatientReadAccess.requestedPatient(request, true);
        } catch (IllegalArgumentException _) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        PatientReadAccess.requirePatient(rights, user, patient, "_demographic", SecurityInfoManager.READ);
        byte[] json = JSON.writeValueAsString(patients.getDemographic(Integer.toString(patient))).getBytes(StandardCharsets.UTF_8);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(json); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- JSON API response with application/json content-type
    }
}
