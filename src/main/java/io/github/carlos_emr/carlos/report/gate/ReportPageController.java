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

import java.io.IOException;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.web.DxRegistryReportViewModelAssembler;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.service.DiseaseRegistryReportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.gate.PatientListReportViewModel.DoctorOption;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The list of the reports and the reporting pages backed by server-side view models. */
@Controller
@RequiresPrivilege("_report")
public class ReportPageController {

    private final SecurityInfoManager securityInfoManager;
    private final ProviderDao providerDao;
    private final ReportIndexViewModelAssembler reportIndexAssembler;
    private final EdbListReportViewModelAssembler edbListAssembler;
    private final BilledPhcpReportViewModelAssembler billedPhcpAssembler;
    private final ProviderServiceReportExportService providerServiceExportService;
    private final DxRegistryReportViewModelAssembler dxRegistryAssembler;
    private final ReportCalendarPopupViewModelAssembler calendarAssembler;
    private final QuickListDao quickListDao;

    /**
     * Creates the controller with its injected reporting collaborators.
     *
     * @param securityInfoManager          SecurityInfoManager role-based access check for {@code editCodeDesc.jsp}
     * @param providerDao                  ProviderDao doctor lookup for {@code patientlist.jsp}
     * @param reportIndexAssembler         ReportIndexViewModelAssembler assembler for {@code reportindex.jsp}
     * @param edbListAssembler             EdbListReportViewModelAssembler assembler for {@code reportedblist.jsp}
     * @param billedPhcpAssembler          BilledPhcpReportViewModelAssembler assembler for {@code reportonbilledphcp.jsp}
     * @param providerServiceExportService ProviderServiceReportExportService CSV streamer for provider services
     * @param dxRegistryAssembler          DxRegistryReportViewModelAssembler assembler for {@code oscarReportDxReg.jsp}
     * @param calendarAssembler            ReportCalendarPopupViewModelAssembler assembler for {@code oscarReportCalendarPopup.jsp}
     * @param quickListDao                 QuickListDao lookup for quick lists on {@code oscarReportDxReg.jsp}
     */
    public ReportPageController(SecurityInfoManager securityInfoManager,
                                ProviderDao providerDao,
                                ReportIndexViewModelAssembler reportIndexAssembler,
                                EdbListReportViewModelAssembler edbListAssembler,
                                BilledPhcpReportViewModelAssembler billedPhcpAssembler,
                                ProviderServiceReportExportService providerServiceExportService,
                                DxRegistryReportViewModelAssembler dxRegistryAssembler,
                                ReportCalendarPopupViewModelAssembler calendarAssembler,
                                QuickListDao quickListDao) {
        this.securityInfoManager = securityInfoManager;
        this.providerDao = providerDao;
        this.reportIndexAssembler = reportIndexAssembler;
        this.edbListAssembler = edbListAssembler;
        this.billedPhcpAssembler = billedPhcpAssembler;
        this.providerServiceExportService = providerServiceExportService;
        this.dxRegistryAssembler = dxRegistryAssembler;
        this.calendarAssembler = calendarAssembler;
        this.quickListDao = quickListDao;
    }

    @GetMapping("/report/ViewReportindex")
    public String showReports(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", reportIndexAssembler.assemble(user, request));
        return "report/reportindex";
    }

    /** Estimated-date-of-birth report computed read-only in memory. */
    @GetMapping("/report/ViewReportedblist")
    public String showUnbilled(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", edbListAssembler.assemble(
                user,
                request.getParameter("startDate"),
                request.getParameter("endDate"),
                request.getParameter("limit1"),
                request.getParameter("limit2")));
        return "report/reportedblist";
    }

    /** What was billed, by provider (PHCP). Its form sends itself with POST. */
    @GetOrPostMapping("/report/ViewReportonbilledphcp")
    public String showBilled(HttpServletRequest request, Model model) {
        model.addAttribute("page", billedPhcpAssembler.assemble(request));
        return "report/reportonbilledphcp";
    }

    /** The form for a list of patients by their appointments. */
    @GetMapping("/oscarReport/ViewPatientlist")
    public String askForPatientList(Model model) {
        List<Provider> doctors = providerDao.getProvidersByType("doctor");
        List<DoctorOption> options = doctors == null ? List.of() : doctors.stream()
                .map(doc -> new DoctorOption(doc.getProviderNo(), doc.getFullName()))
                .toList();
        model.addAttribute("page", new PatientListReportViewModel(options));
        return "oscarReport/patientlist";
    }

    @GetMapping("/oscarReport/ViewProviderServiceReportForm")
    public String askForProviderServices() {
        return "oscarReport/provider_service_report_form";
    }

    /** Streams the provider service encounter summary CSV attachment. */
    @GetMapping("/oscarReport/ViewProviderServiceReportExport")
    public void exportProviderServices(HttpServletRequest request, HttpServletResponse response) throws IOException {
        providerServiceExportService.writeCsv(
                request.getParameter("startDate"),
                request.getParameter("endDate"),
                response);
    }

    @GetMapping("/oscarReport/ViewOscarReportDxReg")
    public String askForDiseaseRegistry(LoggedInInfo user, HttpServletRequest request, Model model) {
        HttpSession session = request.getSession(false);
        Object storedCodes = session == null ? null : session.getAttribute("codeSearch");
        Object storedStatus = session == null ? null : session.getAttribute("dxReportStatus");
        model.addAttribute("listview", List.of());
        model.addAttribute("codeSearch", storedCodes == null ? List.of() : storedCodes);
        model.addAttribute("radiostatus", Objects.requireNonNullElse(storedStatus,
                DiseaseRegistryReportService.Status.ALL));
        model.addAttribute("dxReportQuickLists", new dxQuickListBeanHandler(quickListDao));
        model.addAttribute("page", dxRegistryAssembler.assemble(user, request));
        return "oscarReport/oscarReportDxReg";
    }

    /** The window that changes the text of a diagnosis code. */
    @GetMapping("/oscarReport/ViewEditCodeDesc")
    public String editCodeDescription(LoggedInInfo user, HttpServletRequest request, Model model) {
        if (!securityInfoManager.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)) {
            return "redirect:/securityError?type=_admin";
        }
        HttpSession session = request.getSession(false);
        String codeType = session != null && session.getAttribute("editingCodeType") instanceof String v ? v : "";
        String code = session != null && session.getAttribute("editingCodeCode") instanceof String v ? v : "";
        String description = session != null && session.getAttribute("editingCodeDesc") instanceof String v ? v : "";
        model.addAttribute("page", new EditCodeDescViewModel(codeType, code, description));
        return "oscarReport/editCodeDesc";
    }

    /** The calendar of the reports on measurements. */
    @GetMapping("/oscarReport/ViewOscarReportCalendarPopup")
    public String showCalendar(HttpServletRequest request, Model model) {
        model.addAttribute("page", calendarAssembler.assemble(
                request.getParameter("year"),
                request.getParameter("month"),
                request.getParameter("delta"),
                request.getParameter("type"),
                request.getParameter("form")));
        return "oscarReport/oscarReportCalendarPopup";
    }
}
