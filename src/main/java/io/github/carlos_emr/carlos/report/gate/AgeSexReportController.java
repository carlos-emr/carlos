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

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.AgeSexReportService;

/**
 * The report on the ages and the sexes of the patients. It reads a copy of the charts, which its menu entry makes again.
 *
 * @since 2026-04-05
 */
@Controller
public class AgeSexReportController {

    private static final String REPORT = "oscarReport/oscarReportAgeSex";

    private final AgeSexReportService copies;
    private final AgeSexReportViewModelAssembler viewModelAssembler;

    public AgeSexReportController(AgeSexReportService copies, AgeSexReportViewModelAssembler viewModelAssembler) {
        this.copies = copies;
        this.viewModelAssembler = viewModelAssembler;
    }

    /** The report about the last copy, with other limits or another page of its list. */
    @GetMapping("/oscarReport/ViewOscarReportAgeSex")
    @RequiresPrivilege("_report")
    public String show(
            @RequestParam(defaultValue = "") String reportAction,
            @RequestParam(defaultValue = "all") String providerview,
            @RequestParam(defaultValue = "") String xml_vdate,
            @RequestParam(defaultValue = "") String xml_appointment_date,
            Model model) {
        model.addAttribute("page",
                viewModelAssembler.assemble(reportAction, providerview, xml_vdate, xml_appointment_date));
        return REPORT;
    }

    /** Copies the charts and shows the report. Who may do this need not have the right to open the page above. */
    @PostMapping("/oscarReport/DbReportAgeSex")
    @RequiresPrivilege(value = {"_report", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String rebuild(Model model) {
        copies.rebuild();
        model.addAttribute("page", viewModelAssembler.assemble("", "all", "", ""));
        return REPORT;
    }
}
