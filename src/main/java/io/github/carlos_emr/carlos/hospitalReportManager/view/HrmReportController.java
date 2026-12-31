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
package io.github.carlos_emr.carlos.hospitalReportManager.view;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportPatientLink;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmAttachmentNotPrintableException;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportPrintService;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel.HrmDocumentListRow;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.HrmENotificationMetadata;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestParam;

/** Shows a hospital report, lists the reports of a patient and prints them. */
@Controller
public class HrmReportController {

    private static final String PAGE = "hospitalReportManager/displayHRMReport";
    private static final String MODEL = "hrmReportViewModel";

    private final SecurityInfoManager rights;
    private final HRMDocumentDao documents;
    private final HRMDocumentToDemographicDao patientLinks;
    private final HrmProviderRoutingService routing;
    private final HrmReportDisplayViewModelAssembler reports;
    private final HrmReportPrintService prints;

    public HrmReportController(SecurityInfoManager rights, HRMDocumentDao documents,
                               HRMDocumentToDemographicDao patientLinks, HrmProviderRoutingService routing,
                               HrmReportDisplayViewModelAssembler reports, HrmReportPrintService prints) {
        this.rights = rights;
        this.documents = documents;
        this.patientLinks = patientLinks;
        this.routing = routing;
        this.reports = reports;
        this.prints = prints;
    }

    /**
     * The page of one report. The inbox includes it into its own page, once for each report. An error would then
     * replace the whole inbox, so a refused report is one line of text there and a missing one is nothing.
     */
    @GetOrPostMapping("/hospitalReportManager/Display")
    @RequiresSignIn("checks _hrm itself: a 403 for one report must not replace the inbox that includes it")
    public String show(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model)
            throws IOException {
        // What the server itself has set, never a parameter: a sender must not choose how a refusal looks.
        boolean included = request.getAttribute(RequestDispatcher.INCLUDE_REQUEST_URI) != null;
        if (!rights.hasPrivilege(user, "_hrm", SecurityInfoManager.READ, null)) {
            if (included) {
                return null;
            }
            throw new SecurityException("missing required sec object (_hrm)");
        }

        HrmReportDisplayRequest asked = HrmReportDisplayRequest.from(request);
        if (asked.reportId() == null) {
            return notFound(included, response);
        }
        int reportId = asked.reportId();
        List<HRMDocumentToDemographic> patients = patientLinks.findByHrmDocumentId(reportId);
        if (!HRMReportAccess.mayReadReport(rights, user, patients)) {
            if (!included) {
                throw HRMReportAccess.denied();
            }
            model.addAttribute(MODEL,
                    HrmReportDisplayViewModel.refused(reportId, asked.inboxInline(), asked.inWindow()));
            return PAGE;
        }

        List<HRMDocument> rows = documents.findById(reportId);
        if (rows == null || rows.isEmpty()) {
            return notFound(included, response);
        }
        HRMDocument document = rows.get(0);
        HRMReport report = HRMReportParser.parseReport(user, document.getReportFile());
        if (report == null) {
            model.addAttribute(MODEL,
                    HrmReportDisplayViewModel.unparseable(reportId, asked.inboxInline(), asked.inWindow()));
            model.addAttribute("hrmReportTooLarge", HRMReportParser.isTooLarge(document.getReportFile()));
            return PAGE;
        }

        routing.markViewed(reportId, user.getLoggedInProviderNo());
        recordRead(user, reportId, patients, asked.requestedDemographicNo());
        HrmReportDisplayViewModel view =
                reports.assemble(user, asked, document, report, patients, request.getLocale());
        model.addAttribute(MODEL, view);
        model.addAttribute("hrmENotification",
                HrmENotificationClassifier.classify(document, report, view.patientLinked()));
        model.addAttribute("hrmStatusBanner", HrmReportStatusBanner.classify(view.reportStatus()));
        return PAGE;
    }

    private static String notFound(boolean included, HttpServletResponse response) throws IOException {
        if (!included) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
        return null;
    }

    private static void recordRead(LoggedInInfo user, int reportId, List<HRMDocumentToDemographic> patients,
                                   String askedPatient) {
        HRMDocumentToDemographic patient = HRMReportPatientLink.choose(patients, askedPatient);
        Integer patientNo = patient == null ? null : patient.getDemographicNo();
        LogAction.addLog(user, LogConst.READ, LogConst.CON_HRM, String.valueOf(reportId),
                patientNo == null || patientNo <= 0 ? null : String.valueOf(patientNo), null);
    }

    /** The reports of one patient, which the chart opens in a window. */
    @GetOrPostMapping("/hospitalReportManager/ViewDocList")
    @RequiresPrivilege("_hrm")
    public String showList(@RequestParam(name = "demographic_no", required = false) String demographicNo,
                           @RequestParam(required = false) String orderBy,
                           @RequestParam(required = false) boolean orderAsc, LoggedInInfo user, Model model) {
        Integer patient = HRMReportAccess.number(demographicNo);
        boolean named = patient != null && patient > 0;
        if (named && !HRMReportAccess.mayReadPatient(rights, user, patient)) {
            throw HRMReportAccess.denied();
        }
        String patientNo = named ? String.valueOf(patient) : "";
        String order = StringUtils.defaultIfBlank(orderBy, "report_date");
        List<Map<String, ?>> found = named
                ? HRMUtil.listHRMDocumentsWithUnreadable(user, order, orderAsc, patientNo).stream()
                        .filter(report -> report != null && report.get("id") != null)
                        .<Map<String, ?>>map(report -> report).toList()
                : List.of();

        List<HrmDocumentListRow> rows = found.stream().map(HrmReportController::row).toList();
        Map<String, HrmENotificationMetadata> notifications = new HashMap<>();
        for (HrmDocumentListRow row : rows) {
            HrmENotificationMetadata notification = HrmENotificationClassifier.classifyFields(
                    row.reportType(), row.classSubClass(), row.description(), "", List.of(), null, true);
            if (notification.eNotification()) {
                notifications.put(row.id(), notification);
            }
        }
        model.addAttribute("hrmDocListViewModel", new HrmDocumentListViewModel(patientNo, order, orderAsc, rows));
        model.addAttribute("hrmENotificationsById", notifications);
        model.addAttribute("hrmUnreadableIds", idsWith(found, "unreadable"));
        model.addAttribute("hrmTooLargeIds", idsWith(found, "tooLarge"));
        model.addAttribute("hrmVersionCancelledIds", idsWith(found, "versionCancelled"));
        return "hospitalReportManager/displayHRMDocList";
    }

    private static HrmDocumentListRow row(Map<String, ?> report) {
        return new HrmDocumentListRow(text(report, "id"), text(report, "report_type"), text(report, "description"),
                text(report, "report_status"), text(report, "report_date"), text(report, "time_received"),
                text(report, "category"), text(report, "class_subclass"), text(report, "duplicateLabIds"));
    }

    private static String text(Map<String, ?> report, String name) {
        return Objects.toString(report.get(name), "");
    }

    private static Set<String> idsWith(List<Map<String, ?>> reports, String mark) {
        return reports.stream().filter(report -> Boolean.TRUE.equals(report.get(mark)))
                .map(report -> text(report, "id")).collect(Collectors.toSet());
    }

    /** One PDF with all the named reports, or none at all: nobody would notice that a report is missing on paper. */
    @GetOrPostMapping("/hospitalReportManager/PrintHRMReport")
    @RequiresPrivilege("_hrm")
    public void print(@RequestParam List<Integer> hrmReportId, LoggedInInfo user, HttpServletRequest request,
                      HttpServletResponse response) throws IOException, PDFGenerationException {
        if (hrmReportId.stream().anyMatch(Objects::isNull)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid HRM report id");
            return;
        }
        for (Integer report : hrmReportId) {
            HRMReportAccess.requireReport(rights, patientLinks, user, report);
        }
        byte[] pdf;
        try {
            pdf = prints.print(user, hrmReportId);
        } catch (HrmAttachmentNotPrintableException _) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_UNPROCESSABLE_CONTENT,
                    "hrm.print.attachmentNotPrintable", "HRM attachment cannot be printed");
            return;
        }
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition",
                "attachment; filename=\"HRMReport_" + System.currentTimeMillis() + ".pdf\"");
        response.getOutputStream().write(pdf); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- binary PDF
    }
}
