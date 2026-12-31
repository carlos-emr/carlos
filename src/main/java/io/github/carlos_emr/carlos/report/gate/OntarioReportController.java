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

    /** Rostered patients who live outside the catchment area. */
    @GetMapping("/oscarReport/ViewOscarReportCatchment")
    public String showCatchment() {
        requireOntario();
        return "oscarReport/oscarReportCatchment";
    }

    @GetMapping("/oscarReport/ViewOscarReportVisitControl")
    public String showVisits() {
        requireOntario();
        return "oscarReport/oscarReportVisitControl";
    }

    /** @param requestId the flu shots of one billing run; all if it is missing */
    @GetMapping("/oscarReport/FluBilling")
    public String showFluBilling(@RequestParam(required = false) String requestId, Model model) {
        requireOntario();
        model.addAttribute("reqId", requestId);
        return "oscarReport/oscarReportFluBilling";
    }

    private static void requireOntario() {
        if (!CarlosProperties.getInstance().isOntarioBillingRegion()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
