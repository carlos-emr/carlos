/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.lab.service.Hl7LabLabelService;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The label that a provider gives to a laboratory report, so that everybody finds it in the lists. */
@Controller
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public class LabLabelController {

    private final SecurityInfoManager securityInfoManager;
    private final PatientLabRoutingDao patientRoutings;
    private final Hl7LabLabelService labels;

    public LabLabelController(SecurityInfoManager securityInfoManager, PatientLabRoutingDao patientRoutings,
            Hl7LabLabelService labels) {
        this.securityInfoManager = securityInfoManager;
        this.patientRoutings = patientRoutings;
        this.labels = labels;
    }

    /** The box of the page starts empty. An empty label is therefore a slip, and the stored one stays. */
    @PostMapping(path = "/lab/CA/ALL/createLabLabel", params = "!removeLabel")
    public void storeLabel(@RequestParam("lab_no") Integer labNo, @RequestParam(defaultValue = "") String label,
            LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        requireReport(labNo, user);
        if (label.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        labels.updateLabLabel(labNo, label);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    @PostMapping("/lab/CA/ALL/RemoveLabLabel")
    public void removeLabel(@RequestParam("lab_no") Integer labNo, LoggedInInfo user, HttpServletResponse response) {
        requireReport(labNo, user);
        labels.removeLabLabel(labNo);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private void requireReport(Integer labNo, LoggedInInfo user) {
        LabPatientAccess.requireLab(securityInfoManager, patientRoutings, user, labNo, LabResultData.HL7TEXT);
    }
}
