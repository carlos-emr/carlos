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
 */

package io.github.carlos_emr.carlos.report.gate;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/** The list of the reports, and the reports that read the parameters of their form in the page itself. */
@Controller
@RequiresPrivilege("_report")
public class ReportPageController {

    @GetMapping("/report/ViewReportindex")
    public String showReports() {
        return "report/reportindex";
    }

    /** Appointments without a bill. */
    @GetMapping("/report/ViewReportedblist")
    public String showUnbilled() {
        return "report/reportedblist";
    }

    /** What was billed, by provider (PHCP). Its form sends itself with POST. */
    @GetOrPostMapping("/report/ViewReportonbilledphcp")
    public String showBilled() {
        return "report/reportonbilledphcp";
    }

    /** The form for a list of patients by their appointments. */
    @GetMapping("/oscarReport/ViewPatientlist")
    public String askForPatientList() {
        return "oscarReport/patientlist";
    }

    @GetMapping("/oscarReport/ViewProviderServiceReportForm")
    public String askForProviderServices() {
        return "oscarReport/provider_service_report_form";
    }

    /** The services of the providers as a file; the page writes the file itself. */
    @GetMapping("/oscarReport/ViewProviderServiceReportExport")
    public String exportProviderServices() {
        return "oscarReport/provider_service_report_export";
    }

    @GetMapping("/oscarReport/ViewOscarReportDxReg")
    public String askForDiseaseRegistry() {
        return "oscarReport/oscarReportDxReg";
    }

    /** The window that changes the text of a diagnosis code. */
    @GetMapping("/oscarReport/ViewEditCodeDesc")
    public String editCodeDescription() {
        return "oscarReport/editCodeDesc";
    }

    /** The calendar of the reports on measurements. */
    @GetMapping("/oscarReport/ViewOscarReportCalendarPopup")
    public String showCalendar() {
        return "oscarReport/oscarReportCalendarPopup";
    }
}
