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

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.service.FlowSheetLinkPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The left panel of a flowsheet offers the patient's drugs and diagnoses, and a click links one to the flowsheet. */
@Controller
@RequiresSignIn("checks _demographic for the patient")
public class FlowSheetDrugController {

    private final FlowSheetLinkPersister links;
    private final SecurityInfoManager securityInfoManager;

    public FlowSheetDrugController(FlowSheetLinkPersister links, SecurityInfoManager securityInfoManager) {
        this.links = links;
        this.securityInfoManager = securityInfoManager;
    }

    @PostMapping("/encounter/oscarMeasurements/FlowSheetLinkDrug")
    public String linkDrug(@RequestParam String flowsheet, @RequestParam int demographic, @RequestParam String atcCode,
                           LoggedInInfo user) {
        requireAccess(user, demographic);
        requireAll(flowsheet, atcCode);
        links.linkDrug(flowsheet, demographic, atcCode, user.getLoggedInProviderNo());
        return flowsheet(flowsheet, demographic);
    }

    @PostMapping("/encounter/oscarMeasurements/FlowSheetLinkDiagnosis")
    public String linkDiagnosis(@RequestParam String flowsheet, @RequestParam int demographic, @RequestParam String dxCode,
                                @RequestParam String dxCodeType, LoggedInInfo user) {
        requireAccess(user, demographic);
        requireAll(flowsheet, dxCode, dxCodeType);
        links.linkDiagnosis(flowsheet, demographic, dxCodeType, dxCode, user.getLoggedInProviderNo());
        return flowsheet(flowsheet, demographic);
    }

    private void requireAccess(LoggedInInfo user, int patient) {
        if (patient <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!securityInfoManager.hasPrivilege(user, "_demographic", SecurityInfoManager.WRITE, patient)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    private static void requireAll(String... values) {
        if (StringUtils.isAnyBlank(values)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static String flowsheet(String flowsheet, int patient) {
        return "redirect:" + LocalAddress.of("/encounter/oscarMeasurements/ViewTemplateFlowSheet")
                .with("demographic_no", patient).with("template", flowsheet);
    }
}
