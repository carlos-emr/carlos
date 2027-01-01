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

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.format.SignStyle;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import java.util.Properties;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReport;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReportFactory;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;
import io.github.carlos_emr.carlos.report.service.DemographicReportFavouriteService;
import io.github.carlos_emr.carlos.report.service.DemographicReportLoader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** The prevention reports: who of a saved set of patients is due for a flu shot, a mammogram and the like. */
@Controller
public class PreventionReportController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String PAGE = "prevention/PreventionReporting";
    private static final DateTimeFormatter AS_OF_DATE_FORMAT = new DateTimeFormatterBuilder()
            .appendValue(ChronoField.YEAR, 4, 4, SignStyle.NEVER)
            .appendLiteral('-')
            .appendValue(ChronoField.MONTH_OF_YEAR, 2)
            .appendLiteral('-')
            .appendValue(ChronoField.DAY_OF_MONTH, 2)
            .toFormatter(Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private final DemographicReportFavouriteService patientSets;
    private final DemographicReportLoader patients;
    private final DemographicManager demographics;
    private final SecurityInfoManager securityInfoManager;
    private final PreventionReportViewModelAssembler viewModelAssembler;

    /**
     * Creates the prevention report controller with its required collaborators.
     *
     * @param patientSets         DemographicReportFavouriteService saved patient queries
     * @param patients            DemographicReportLoader query runner for patient sets
     * @param demographics        DemographicManager patient demographic lookup manager
     * @param securityInfoManager SecurityInfoManager authorization check for {@code _prevention} read
     * @param viewModelAssembler  PreventionReportViewModelAssembler view-model builder for the report page
     */
    public PreventionReportController(DemographicReportFavouriteService patientSets, DemographicReportLoader patients,
            DemographicManager demographics, SecurityInfoManager securityInfoManager,
            PreventionReportViewModelAssembler viewModelAssembler) {
        this.patientSets = patientSets;
        this.patients = patients;
        this.demographics = demographics;
        this.securityInfoManager = securityInfoManager;
        this.viewModelAssembler = viewModelAssembler;
    }

    /** The form, and with a set of patients and a kind of report the report below it. */
    @GetMapping("/prevention/PreventionReport")
    @RequiresPrivilege("_report")
    public String show(@ModelAttribute PreventionReportForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        if (!securityInfoManager.hasPrivilege(user, "_prevention", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_prevention)");
        }
        int patientSet = NumberUtils.toInt(form.patientSet());
        PreventionReport report = PreventionReportFactory.getPreventionReport(form.prevention());
        if (patientSet <= 0 || report == null) {
            model.addAttribute("page", viewModelAssembler.assembleForm(form.patientSet(), form.prevention(),
                    form.asofDate(), false));
            return PAGE;
        }
        LocalDate asOf = parseAsOfDate(form.asofDate());
        Date day = Date.from(asOf.atStartOfDay(ZoneId.systemDefault()).toInstant());
        String normalizedAsofDate = asOf.format(AS_OF_DATE_FORMAT);
        boolean childImmunizations = "ChildImmunizations".equals(form.prevention());
        Map<?, ?> found;
        try {
            found = report.runReport(user, rows(patientSet, normalizedAsofDate), day);
        } catch (PreventionDatePrecisionException _) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            model.addAttribute("page", viewModelAssembler.assembleForm(String.valueOf(patientSet), form.prevention(),
                    normalizedAsofDate, true));
            return PAGE;
        }
        boolean eligibilityReview = count(found, PreventionReport.ELIGIBILITY_REVIEW_COUNT) > 0;
        List<?> entries = found.get("returnReport") instanceof List<?> list ? list : List.of();
        Map<Integer, Demographic> records = new HashMap<>();
        int unreadable = collectRecords(entries, count(found, PreventionReport.UNREADABLE_COUNT), user, records);
        HttpSession session = request.getSession(false);
        Properties providerNames = session != null && session.getAttribute("providerBean") instanceof Properties props
                ? props : null;
        model.addAttribute("page", viewModelAssembler.assembleReport(
                user,
                String.valueOf(patientSet),
                form.prevention(),
                normalizedAsofDate,
                day,
                childImmunizations,
                eligibilityReview,
                valueAsString(found, "inEligible"),
                valueAsString(found, "up2date"),
                valueAsString(found, "percent"),
                unreadable,
                entries,
                records,
                providerNames));
        return PAGE;
    }

    /**
     * Parses a strict ISO calendar date with a positive 4-digit year, or returns today when blank or invalid.
     * Converting through {@link LocalDate} keeps the report cutoff at midnight and prevents raw or rolled-over dates
     * from reaching the demographic query.
     */
    private static LocalDate parseAsOfDate(String typed) {
        if (StringUtils.isNotBlank(typed)) {
            try {
                LocalDate parsed = LocalDate.parse(typed.strip(), AS_OF_DATE_FORMAT);
                if (parsed.getYear() >= 1) {
                    return parsed;
                }
            } catch (DateTimeParseException _) {
                // Fall back to today when the requested date is malformed or out of range.
            }
        }
        return LocalDate.now(ZoneId.systemDefault());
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
     * Looks up the demographic record of each patient in the list, and returns the count of patients who could not be
     * read so the page reports that it is incomplete. A patient without a record is included in that count.
     */
    private int collectRecords(List<?> rows, int unreadableCount, LoggedInInfo user,
            Map<Integer, Demographic> records) {
        int unreadable = unreadableCount;
        for (Object row : rows) {
            if (row instanceof PreventionReportDisplay display && display.demographicNo != null) {
                Demographic patient = demographics.getDemographic(user, display.demographicNo.toString());
                if (patient != null) {
                    records.put(display.demographicNo, patient);
                } else if (!display.isUnreadable()) {
                    // The report has counted unreadable rows itself.
                    LOGGER.warn("Prevention report: no patient record found for report entry");
                    unreadable += 1;
                }
            }
        }
        return unreadable;
    }

    private static String valueAsString(Map<?, ?> found, String name) {
        Object value = found.get(name);
        return value == null ? null : String.valueOf(value);
    }

    private static int count(Map<?, ?> found, String name) {
        return NumberUtils.toInt(String.valueOf(found.get(name)));
    }
}
