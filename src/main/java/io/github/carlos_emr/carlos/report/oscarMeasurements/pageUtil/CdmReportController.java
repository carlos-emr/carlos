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
package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportCalculator;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportDefinitionLoader;

/**
 * The three chronic disease reports: how many patients met a guideline, are in an abnormal range, or had a test how
 * often. The user chooses a group of measurements and the report, fills in the form of the report and gets one
 * page with sentences. A form belongs to the group that it was opened for ({@link CdmReportContexts}), also if
 * another window has chosen a different one since.
 */
@Controller
@RequiresPrivilege("_report")
public class CdmReportController {

    private static final String PAGES = "oscarReport/oscarMeasurements/";
    private static final String MET_GUIDELINE = PAGES + "InitializePatientsMetGuidelineCDMReport";
    private static final String ABNORMAL_RANGE = PAGES + "InitializePatientsInAbnormalRangeCDMReport";
    private static final String FREQUENCY = PAGES + "InitializeFrequencyOfRelevantTestsCDMReport";
    private static final String GROUP = "value(CDMgroup)";
    private static final int LONGEST_GROUP = 100;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-M-d");

    private final CdmReportDefinitionLoader definitions;
    private final CdmReportFormParser forms;
    private final CdmReportCalculator reports;

    public CdmReportController(CdmReportDefinitionLoader definitions, CdmReportFormParser forms,
                               CdmReportCalculator reports) {
        this.definitions = definitions;
        this.forms = forms;
        this.reports = reports;
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/SetupSelectCDMReport")
    public String choose(Model model) {
        model.addAttribute("CDMGroups", definitions.groupNames());
        return PAGES + "SelectCDMReport";
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/PatientsMetGuidelineCDMReport")
    public String openMetGuideline(@RequestParam(name = GROUP, required = false) String group,
                                   HttpServletRequest request, Model model) {
        return open(group, request, model, MET_GUIDELINE);
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/PatientsInAbnormalRangeCDMReport")
    public String openAbnormalRange(@RequestParam(name = GROUP, required = false) String group,
                                    HttpServletRequest request, Model model) {
        return open(group, request, model, ABNORMAL_RANGE);
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/FrequencyOfRelevantTestsCDMReport")
    public String openFrequency(@RequestParam(name = GROUP, required = false) String group,
                                HttpServletRequest request, Model model) {
        return open(group, request, model, FREQUENCY);
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/InitializePatientsMetGuidelineCDMReport")
    public String metGuideline(@ModelAttribute PatientsMetGuidelineForm form, PageMessages messages,
                               HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        if (!CdmReportContexts.bind(request)) {
            return refuseOldForm(response, messages);
        }
        var rows = forms.rows(form, request, messages);
        if (messages.hasErrors()) {
            populateFormModel(request, model, true);
            return MET_GUIDELINE;
        }
        List<String> lines = patientsSeen(form.patientSeenCheckbox(), form.startDateA(), form.endDateA(), messages);
        rows.forEach(row -> lines.addAll(CdmReportTextComposer.metGuideline(row, reports.metGuideline(row), messages)));
        return show(messages.text("oscarReport.CDMReport.msgPercentageOfPatientWhoMetGuideline"), lines, model);
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/InitializePatientsInAbnormalRangeCDMReport")
    public String abnormalRange(@ModelAttribute PatientsInAbnormalRangeForm form, PageMessages messages,
                                HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        if (!CdmReportContexts.bind(request)) {
            return refuseOldForm(response, messages);
        }
        var rows = forms.rows(form, request, messages);
        if (messages.hasErrors()) {
            populateFormModel(request, model, true);
            return ABNORMAL_RANGE;
        }
        List<String> lines = patientsSeen(form.patientSeenCheckbox(), form.startDateA(), form.endDateA(), messages);
        rows.forEach(row -> lines.addAll(CdmReportTextComposer.inRange(row, reports.inRange(row), messages)));
        return show(messages.text("oscarReport.CDMReport.msgPercentageOfPatientInAbnormalRange"), lines, model);
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/InitializeFrequencyOfRelevantTestsCDMReport")
    public String frequency(@ModelAttribute FrequencyOfRelevantTestsForm form, BindingResult problems,
                            PageMessages messages, HttpServletRequest request, HttpServletResponse response,
                            Model model) throws IOException {
        if (!CdmReportContexts.bind(request)) {
            return refuseOldForm(response, messages);
        }
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            populateFormModel(request, model, true);
            return FREQUENCY;
        }
        var rows = forms.rows(form, request, messages);
        if (messages.hasErrors()) {
            populateFormModel(request, model, true);
            return FREQUENCY;
        }
        List<String> lines = patientsSeen(form.patientSeenCheckbox(), form.startDateA(), form.endDateA(), messages);
        rows.forEach(row -> lines.addAll(CdmReportTextComposer.frequency(row, reports.frequency(row), messages)));
        return show(messages.text("oscarReport.CDMReport.msgFrequencyOfRelevantTestsBeingPerformed"), lines, model);
    }

    private String open(String group, HttpServletRequest request, Model model, String page) {
        // The name is kept in the session.
        if (group != null && (group.length() > LONGEST_GROUP || !group.matches("[^\\p{Cntrl}]+"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        LocalDate today = LocalDate.now();
        CdmReportContexts.issue(request, Map.of(CdmReportContexts.MEASUREMENT_TYPES, definitions.load(group),
                CdmReportContexts.GROUP, group == null ? "" : group, CdmReportContexts.TODAY, DAY.format(today),
                CdmReportContexts.LAST_YEAR, aYearBefore(today)));
        populateFormModel(request, model, today, false);
        return page;
    }

    private static void populateFormModel(HttpServletRequest request, Model model, boolean submitted) {
        populateFormModel(request, model, LocalDate.now(), submitted);
    }

    private static void populateFormModel(HttpServletRequest request, Model model, LocalDate today, boolean submitted) {
        model.addAttribute("calendarYear", today.getYear());
        model.addAttribute("calendarMonth", today.getMonthValue());
        model.addAttribute("cdmForm", new CdmReportFormState(request, submitted));
    }

    static String aYearBefore(LocalDate today) {
        return DAY.format(today.minusYears(1));
    }

    private static String refuseOldForm(HttpServletResponse response, PageMessages messages) throws IOException {
        CdmReportContexts.refuse(response, messages);
        return null;
    }

    private List<String> patientsSeen(String ticked, String startDate, String endDate, PageMessages messages) {
        List<String> lines = new ArrayList<>();
        if (ticked != null) {
            lines.add(messages.text("oscarReport.CDMReport.msgPatientSeen",
                    Integer.toString(reports.patientsSeen(startDate, endDate)), startDate, endDate));
            lines.add("");
        }
        return lines;
    }

    private static String show(String title, List<String> lines, Model model) {
        model.addAttribute("title", title);
        model.addAttribute("messages", lines);
        return PAGES + "CDMReport";
    }
}
