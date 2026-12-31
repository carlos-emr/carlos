/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
import io.github.carlos_emr.carlos.report.service.ReportListService;

/** The list of the configured reports. */
@Controller
public class ReportFormController {

    private final ReportListService reports;

    public ReportFormController(ReportListService reports) {
        this.reports = reports;
    }

    /** Shows the reports, or the deleted ones with {@code undelete=true}. */
    @GetMapping(path = "/report/ViewReportFormRecord", params = "!submit")
    @RequiresPrivilege({"_report", "_admin.reporting"})
    public String show(@RequestParam(defaultValue = "false") boolean undelete, Model model) {
        model.addAttribute("deletedReports", undelete);
        model.addAttribute("reports", undelete ? reports.deleted() : reports.active());
        return "report/reportFormRecord";
    }

    @PostMapping("/report/ReportFormRecordAdd")
    @RequiresPrivilege(value = {"_report", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String add(@RequestParam String name, Model model) {
        reports.add(name);
        return show(false, model);
    }

    @PostMapping("/report/ReportFormRecordDelete")
    @RequiresPrivilege(value = {"_report", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam int id, Model model) {
        reports.delete(id);
        return show(false, model);
    }

    @PostMapping("/report/ReportFormRecordRestore")
    @RequiresPrivilege(value = {"_report", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String restore(@RequestParam int id, Model model) {
        reports.restore(id);
        return show(false, model);
    }
}
