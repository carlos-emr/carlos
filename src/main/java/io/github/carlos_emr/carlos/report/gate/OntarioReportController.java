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

package io.github.carlos_emr.carlos.report.gate;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/** Reports on visits and billing in Ontario. In another province their addresses do not exist (#6912). */
@Controller
@RequiresPrivilege("_report")
public class OntarioReportController {

    private static final int MAX_CATCHMENT_LIMIT1 = 1_000_000;
    private static final int MAX_CATCHMENT_LIMIT2 = 500;

    private final OntarioReportViewModelAssembler viewModelAssembler;

    public OntarioReportController(OntarioReportViewModelAssembler viewModelAssembler) {
        this.viewModelAssembler = viewModelAssembler;
    }

    /** Rostered patients who live outside the catchment area. */
    @GetMapping("/oscarReport/ViewOscarReportCatchment")
    public String showCatchment(
            @RequestParam(required = false) String limit1,
            @RequestParam(required = false) String limit2,
            Model model) {
        requireOntario();
        int parsedLimit1 = 0;
        int parsedLimit2 = 30;
        try {
            if (limit1 != null) {
                parsedLimit1 = Integer.parseInt(limit1.trim());
            }
            if (limit2 != null) {
                parsedLimit2 = Integer.parseInt(limit2.trim());
            }
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid pagination parameters", e);
        }
        if (parsedLimit1 < 0 || parsedLimit1 > MAX_CATCHMENT_LIMIT1
                || parsedLimit2 < 1 || parsedLimit2 > MAX_CATCHMENT_LIMIT2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Pagination limit2 must be between 1 and " + MAX_CATCHMENT_LIMIT2);
        }
        model.addAttribute("page", viewModelAssembler.assembleCatchment(parsedLimit1, parsedLimit2));
        return "oscarReport/oscarReportCatchment";
    }

    @GetMapping("/oscarReport/ViewOscarReportVisitControl")
    public String showVisits(
            @RequestParam(defaultValue = "") String reportAction,
            @RequestParam(defaultValue = "all") String providerview,
            @RequestParam(defaultValue = "") String xml_vdate,
            @RequestParam(defaultValue = "") String xml_appointment_date,
            Model model) {
        requireOntario();
        model.addAttribute("page",
                viewModelAssembler.assembleVisitReport(reportAction, providerview, xml_vdate, xml_appointment_date));
        return "oscarReport/oscarReportVisitControl";
    }

    /** @param requestId the flu shots of one billing run; all if it is missing */
    @GetMapping("/oscarReport/FluBilling")
    public String showFluBilling(
            @RequestParam(required = false) String requestId,
            @RequestParam(required = false) String numMonth,
            @RequestParam(required = false) String proNo,
            Model model) {
        requireOntario();
        model.addAttribute("reqId", requestId);
        model.addAttribute("page", viewModelAssembler.assembleFluBilling(numMonth, proNo));
        return "oscarReport/oscarReportFluBilling";
    }

    private static void requireOntario() {
        if (!CarlosProperties.getInstance().isOntarioBillingRegion()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
