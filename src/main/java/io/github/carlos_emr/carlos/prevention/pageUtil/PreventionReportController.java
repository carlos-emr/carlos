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


/*
 * PreventionReportController.java
 *
 * Created on May 30, 2005, 7:52 PM
 */

package io.github.carlos_emr.carlos.prevention.pageUtil;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReport;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReportFactory;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;
import io.github.carlos_emr.carlos.report.service.DemographicReportFavouriteService;
import io.github.carlos_emr.carlos.report.service.DemographicReportLoader;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** The prevention reports: who of a saved set of patients is due for a flu shot, a mammogram and the like. */
@Controller
public class PreventionReportController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String PAGE = "prevention/PreventionReporting";

    private final DemographicReportFavouriteService patientSets;
    private final DemographicReportLoader patients;
    private final DemographicManager demographics;

    public PreventionReportController(DemographicReportFavouriteService patientSets, DemographicReportLoader patients,
            DemographicManager demographics) {
        this.patientSets = patientSets;
        this.patients = patients;
        this.demographics = demographics;
    }

    /** The form, and with a set of patients and a kind of report the report below it. */
    @GetMapping("/prevention/PreventionReport")
    @RequiresPrivilege("_report")
    public String show(@ModelAttribute PreventionReportForm form, LoggedInInfo user, HttpServletResponse response,
            Model model) {
        int patientSet = NumberUtils.toInt(form.patientSet());
        PreventionReport report = PreventionReportFactory.getPreventionReport(form.prevention());
        if (patientSet <= 0 || report == null) {
            return PAGE;
        }
        Date day = day(form.asofDate());
        model.addAttribute("asDate", day);
        if ("ChildImmunizations".equals(form.prevention())) {
            model.addAttribute("ReportType", form.prevention());
        }
        Map<?, ?> found;
        try {
            found = report.runReport(user, rows(patientSet, form.asofDate()), day);
        } catch (PreventionDatePrecisionException _) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            model.addAttribute("preventionDateReview", true);
            return PAGE;
        }
        for (String part : List.of("up2date", "percent", "percentWithGrace", "returnReport", "inEligible",
                "eformSearch", "followUpType", "BillCode")) {
            model.addAttribute(part, found.get(part));
        }
        model.addAttribute("preventionEligibilityReview", count(found, PreventionReport.ELIGIBILITY_REVIEW_COUNT) > 0);
        showRecords(found, user, model);
        model.addAttribute("prevType", form.prevention());
        model.addAttribute("patientSet", form.patientSet());
        model.addAttribute("prevention", form.prevention());
        return PAGE;
    }

    /**
     * No day means today, as a day like a typed one. The reports derive their due and cutoff days from it and
     * compare them with prevention dates of midnight, so the time of this moment would turn a test on the cutoff day
     * into "Overdue".
     */
    private static Date day(String typed) {
        Date day = UtilDateUtilities.getDateFromString(StringUtils.defaultString(typed), "yyyy-MM-dd");
        return day == null ? DateUtils.truncate(new Date(), Calendar.DAY_OF_MONTH) : day;
    }

    /** The patients of the saved set now, whoever was their provider on the day of the report. */
    private ArrayList<ArrayList<String>> rows(int patientSet, String day) {
        RptDemographicReport2Form query = patientSets.load(patientSet)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        query.addDemoIfNotPresent();
        query.setAsofDate(day);
        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        patients.rows(query).forEach(row -> rows.add(new ArrayList<>(row)));
        return rows;
    }

    /**
     * Hands the page the record of each patient of the list, and the number of the patients who could not be read: the
     * page then says above the totals that the report is incomplete. A patient without a record is one of them.
     */
    private void showRecords(Map<?, ?> found, LoggedInInfo user, Model model) {
        Map<Integer, Demographic> records = new HashMap<>();
        int unreadable = count(found, PreventionReport.UNREADABLE_COUNT);
        List<?> rows = found.get("returnReport") instanceof List<?> list ? list : List.of();
        for (Object row : rows) {
            if (row instanceof PreventionReportDisplay display && display.demographicNo != null) {
                Demographic patient = demographics.getDemographic(user, display.demographicNo.toString());
                if (patient != null) {
                    records.put(display.demographicNo, patient);
                } else {
                    LOGGER.warn("Prevention report: no patient record for demographicNo={}",
                            LogSafe.sanitize(display.demographicNo.toString()));
                    // The report has counted the others itself.
                    unreadable += display.isUnreadable() ? 0 : 1;
                }
            }
        }
        model.addAttribute("reportDemographics", records);
        model.addAttribute("unreadablePatients", String.valueOf(unreadable));
    }

    private static int count(Map<?, ?> found, String name) {
        return NumberUtils.toInt(String.valueOf(found.get(name)));
    }
}
