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

package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.ArrayUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.RptDemographicColumnNames;
import io.github.carlos_emr.carlos.report.service.DemographicReportFavouriteService;
import io.github.carlos_emr.carlos.report.service.DemographicReportLoader;
import io.github.carlos_emr.carlos.report.service.PatientSetService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The demographic report: the user ticks columns, fills in conditions and gets the patients. The form can be saved
 * under a name and loaded again, and the patients can be put into a patient set.
 */
@Controller
@RequiresPrivilege("_report")
public class DemographicReportController {

    private static final String PATIENT_NUMBER = "demographic_no";
    /** The most patient numbers of the conditions that one entry of the audit log names. */
    private static final int MAX_AUDITED_IDS = 200;

    private final DemographicReportLoader reports;
    private final DemographicReportFavouriteService savedQueries;
    private final PatientSetService patientSets;

    public DemographicReportController(DemographicReportLoader reports, DemographicReportFavouriteService savedQueries,
                                       PatientSetService patientSets) {
        this.reports = reports;
        this.savedQueries = savedQueries;
        this.patientSets = patientSets;
    }

    @GetOrPostMapping("/oscarReport/ViewReportDemographicReport")
    public String open(HttpServletRequest request, Locale locale, Model model) {
        return show(new RptDemographicReport2Form(), request, locale, model);
    }

    @GetOrPostMapping("/report/DemographicReportRun")
    public String run(@ModelAttribute RptDemographicReport2Form form, LoggedInInfo user,
            HttpServletRequest request, Locale locale, Model model) {
        requireReadable(form);
        load("Run Query", form, user, model);
        return show(form, request, locale, model);
    }

    @PostMapping("/report/DemographicReportSavePatientSet")
    public String savePatientSet(@ModelAttribute RptDemographicReport2Form form, LoggedInInfo user,
            HttpServletRequest request, Locale locale, Model model) {
        requireReadable(form);
        int number = ArrayUtils.indexOf(form.getSelect(), PATIENT_NUMBER);
        if (number < 0 || !PatientSetService.isName(form.getSetName())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        List<List<String>> rows = load("Run Query And Save to Patient Set", form, user, model);
        patientSets.add(form.getSetName(), rows.stream().map(row -> Integer.valueOf(row.get(number))).toList());
        return show(form, request, locale, model);
    }

    @PostMapping("/report/DemographicReportSaveQuery")
    public String saveQuery(@ModelAttribute RptDemographicReport2Form form,
            HttpServletRequest request, Locale locale, Model model) {
        requireReadable(form);
        savedQueries.save(form);
        return show(form, request, locale, model);
    }

    /** Without a number, which is so if no query is saved, the form is empty. */
    @GetMapping("/report/DemographicReportLoadQuery")
    public String loadQuery(@RequestParam(required = false) Integer savedQuery,
            HttpServletRequest request, Locale locale, Model model) {
        RptDemographicReport2Form empty = new RptDemographicReport2Form();
        return show(savedQuery == null ? empty : savedQueries.load(savedQuery).orElse(empty),
                request, locale, model);
    }

    @GetOrPostMapping("/oscarReport/ViewManageDemographicQueryFavourites")
    public String manageQueries(Model model) {
        model.addAttribute("savedQueries", savedQueries.all());
        return "oscarReport/ManageDemographicQueryFavourites";
    }

    @PostMapping("/report/DeleteDemographicReport")
    @RequiresPrivilege(value = "_report", level = SecurityInfoManager.WRITE)
    public String deleteQueries(@RequestParam(required = false) List<Integer> queryFavourite) {
        if (queryFavourite != null) {
            savedQueries.delete(queryFavourite);
        }
        return "redirect:/oscarReport/ViewReportDemographicReport";
    }

    private static void requireReadable(RptDemographicReport2Form form) {
        try {
            DemographicReportLoader.requireReadable(form);
        } catch (IllegalArgumentException unreadable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The form cannot be used", unreadable);
        }
    }

    private String show(RptDemographicReport2Form form, HttpServletRequest request, Locale locale, Model model) {
        DemographicReportLoader.Choices choices = reports.choices();
        boolean showScheduleNav = "1".equals(request.getParameter("scheduleNav"));
        model.addAttribute("formBean", form);
        model.addAttribute("choices", choices);
        model.addAttribute("savedQueries", savedQueries.all());
        model.addAttribute("viewModel", DemographicReportViewModel.build(
                form, choices, showScheduleNav, request.getSession(false), locale));
        return "oscarReport/ReportDemographicReport";
    }

    private List<List<String>> load(String run, RptDemographicReport2Form form, LoggedInInfo user, Model model) {
        List<List<String>> rows = reports.rows(form);
        audit(run, form, rows.size(), user);
        if (form.getSelect() != null) {
            model.addAttribute("titles", Stream.of(form.getSelect()).map(RptDemographicColumnNames::getColumnTitle).toList());
            model.addAttribute("rows", rows);
        }
        return rows;
    }

    /**
     * One entry for each run, never one for each patient who is listed: the columns, the patient numbers of the
     * conditions and the number of rows. A name in the conditions is patient text and is not copied. The user gets the
     * list also if the entry cannot be stored.
     */
    private static void audit(String run, RptDemographicReport2Form form, int rows, LoggedInInfo user) {
        StringBuilder data = new StringBuilder("run=").append(run).append("; columns=");
        if (form.getSelect() != null) {
            data.append(String.join(",", form.getSelect()));
        }
        // The form reads an empty part between two numbers as 0.
        List<Integer> ids = form.getDemographicIds().stream().filter(id -> id > 0).toList();
        if (!ids.isEmpty()) {
            data.append("; demographicIds=")
                    .append(ids.stream().limit(MAX_AUDITED_IDS).map(String::valueOf).collect(Collectors.joining(",")));
            if (ids.size() > MAX_AUDITED_IDS) {
                data.append(",(+").append(ids.size() - MAX_AUDITED_IDS).append(" more)");
            }
        }
        data.append("; rows=").append(rows);
        LogAction.addLog(user, LogConst.READ, LogConst.CON_DEMOGRAPHIC_REPORT, null, null, data.toString());
    }
}
