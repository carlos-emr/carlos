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
package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import java.io.IOException;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.InvalidRuleDefinitionException;
import io.github.carlos_emr.carlos.report.ClinicalReports.ClinicalReportManager;
import io.github.carlos_emr.carlos.report.ClinicalReports.Denominator;
import io.github.carlos_emr.carlos.report.ClinicalReports.Numerator;
import io.github.carlos_emr.carlos.report.ClinicalReports.PatientSetDenominator;
import io.github.carlos_emr.carlos.report.ClinicalReports.ReportEvaluator;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Counts how many patients of a group (the denominator) meet one or more conditions (the numerators), and keeps the
 * reports of a session in a list beside the form.
 *
 * <p>Groups and conditions are entries of ClinicalReports.xml. Each entry names the values that it asks for.</p>
 */
@Controller
@RequiresPrivilege("_report")
public class ClinicalReportController {

    /** Measurements that a report can show beside each patient. */
    public static final int MAX_MEASUREMENT_FIELDS = 20;

    private static final Logger logger = MiscUtils.getLogger();

    private static final String PAGE = "report/ClinicalReports";

    private final ClinicalReportsViewModelAssembler viewModelAssembler;
    private final DemographicSets demographicSets;

    /**
     * Creates the clinical report controller.
     *
     * @param viewModelAssembler ClinicalReportsViewModelAssembler prepares view state and CSV draft
     * @param demographicSets    DemographicSets resolves patient sets for {@link PatientSetDenominator}
     */
    public ClinicalReportController(ClinicalReportsViewModelAssembler viewModelAssembler,
                                    DemographicSets demographicSets) {
        this.viewModelAssembler = viewModelAssembler;
        this.demographicSets = demographicSets;
    }

    @GetMapping("/RunClinicalReport")
    public String open(HttpServletRequest request, LoggedInInfo user, Model model) throws IOException {
        return render(request, user, model);
    }

    @PostMapping("/RunClinicalReport")
    public String evaluate(HttpServletRequest request, LoggedInInfo user, Model model) throws IOException {
        ClinicalReportForm form = ClinicalReportForm.read(request);
        if (!form.namesAReport()) {
            return render(request, user, model);
        }
        List<Map.Entry<String, String>> measurements = form.measurements();
        if (measurements.size() > MAX_MEASUREMENT_FIELDS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At most " + MAX_MEASUREMENT_FIELDS + " measurement fields may be requested");
        }
        ClinicalReportManager reports = ClinicalReportManager.getInstance();

        ClinicalReportForm.Choice group = form.denominator();
        Denominator denominator = reports.getDenominatorById(group.id());
        if (denominator instanceof PatientSetDenominator patientSetDenominator) {
            patientSetDenominator.setDemographicSets(demographicSets);
        }
        if (denominator == null) {
            return unknownReport(request, user, model, group);
        }
        if (denominator.hasReplaceableValues()) {
            denominator.setReplaceableValues(values(group, model, denominator.getReplaceableKeys()));
        }

        // The id only looks up an entry of ClinicalReports.xml that is loaded already. The file of rules that an entry
        // opens is named by the entry on the server, never by the id. // lgtm[java/ssrf]
        ClinicalReportForm.Choice condition = form.numerator();
        Numerator numerator = reports.getNumeratorById(condition.id()); // nosemgrep: java.lang.security.audit.ssrf.ssrf-java
        if (numerator == null) {
            return unknownReport(request, user, model, condition);
        }
        model.addAttribute("numeratorId", condition.id());
        model.addAttribute("denominatorId", group.id());
        if (!takesValues(condition, model, numerator)) {
            return render(request, user, model);
        }

        Numerator[] more = new Numerator[form.moreNumerators().size()];
        int last = -1;
        for (int i = 0; i < more.length; i++) {
            ClinicalReportForm.Choice further = form.moreNumerators().get(i);
            more[i] = reports.getNumeratorById(further.id());
            if (more[i] == null) {
                if (further.isMade()) {
                    return unknownReport(request, user, model, further);
                }
                continue;
            }
            last = i;
            model.addAttribute(further.field() + "Id", further.id());
            model.addAttribute("max_numerator", last);
            if (!takesValues(further, model, more[i])) {
                return render(request, user, model);
            }
        }
        model.addAttribute("max_numerator", last);
        measurements.forEach(measurement -> model.addAttribute(measurement.getKey(), measurement.getValue()));
        // Without a ticked box the browser sends none: the table then has no column of the patient.
        model.addAttribute("showfields", form.showfields().toArray(String[]::new));

        ReportEvaluator report = new ReportEvaluator();
        report.evaluate(user, denominator, numerator, more, measurements, form.includeNonPositiveResults());
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        ClinicalReportHistory.add(session, report);

        model.addAttribute("extraValues", measurements);
        model.addAttribute("name", report.getName());
        model.addAttribute("numerator", Integer.toString(report.getNumeratorCount()));
        model.addAttribute("denominator", Integer.toString(report.getDenominatorCount()));
        model.addAttribute("percentage", Integer.toString(report.getPercentageInt()));
        model.addAttribute("csv", report.getCSV());
        model.addAttribute("list", report.getReportResultList());
        model.addAttribute("outputfields", numerator.getOutputFields());
        model.addAttribute("includeNonPositiveResults", form.includeNonPositiveResults());
        return render(request, user, model);
    }

    @PostMapping(path = "/report/RemoveClinicalReport", params = "!clear")
    public String remove(@RequestParam(required = false) String key, HttpServletRequest request,
                         LoggedInInfo user, Model model) throws IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            ClinicalReportHistory.remove(session, key);
        }
        return render(request, user, model);
    }

    @PostMapping("/report/RemoveAllClinicalReports")
    public String removeAll(HttpServletRequest request, LoggedInInfo user, Model model) throws IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            ClinicalReportHistory.clear(session);
        }
        return render(request, user, model);
    }

    /**
     * A report that reaches a limit is no fault of the server: the user can narrow it, or ask for the limit to be raised.
     * The error page names the limit, its setting and the incident of the log entry.
     */
    @ExceptionHandler
    public String limitReached(ConfiguredReportQuery.LimitExceededException refusal, HttpServletRequest request,
            HttpServletResponse response) {
        String incident = RequestNumber.current();
        logger.warn("Clinical report refused by its {} limit of {} [incident {}]", refusal.limit().setting(),
                refusal.value(), incident);
        ReportLimitNotice.publish(request, refusal.limit(), refusal.value());
        request.setAttribute(IncidentLog.ATTRIBUTE, incident);
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        return "error/errorpage";
    }

    /** @return whether the numerator can be evaluated with the values that were sent for it */
    private static boolean takesValues(ClinicalReportForm.Choice choice, Model model, Numerator numerator) {
        if (numerator.hasReplaceableValues()) {
            numerator.setReplaceableValues(values(choice, model, numerator.getReplaceableKeys()));
        }
        try {
            numerator.validateReplaceableValues();
            return true;
        } catch (InvalidRuleDefinitionException e) {
            model.addAttribute("clinicalReportInvalidValue", true);
            logger.warn("Invalid value for clinical report numerator {}", LogSafe.sanitize(numerator.getId()));
            return false;
        }
    }

    /** The values that an entry asks for. Of several values with one name each gets a number: {@code patientSet0}. */
    private static Hashtable<String, String> values(ClinicalReportForm.Choice choice, Model model, String[] names) {
        Hashtable<String, String> values = new Hashtable<>();
        if (names == null) {
            return values;
        }
        for (String name : names) {
            List<String> sent = choice.values().getOrDefault(name, List.of());
            if (sent.size() == 1) {
                values.put(name, sent.getFirst());
                model.addAttribute(choice.field() + "_" + name, sent.getFirst());
            } else {
                for (int i = 0; i < sent.size(); i++) {
                    values.put(name + i, sent.get(i));
                }
            }
        }
        return values;
    }

    /**
     * An old page, or an entry that was removed from ClinicalReports.xml: the page says so, and the log names the entry for
     * an administrator. The id names a definition, not a patient.
     */
    private String unknownReport(HttpServletRequest request, LoggedInInfo user, Model model,
                                 ClinicalReportForm.Choice choice) throws IOException {
        logger.warn("Clinical report {} is not a usable entry of ClinicalReports.xml: {}", choice.field(),
                LogSafe.sanitize(choice.id()));
        model.addAttribute("clinicalReportUnknown", true);
        return render(request, user, model);
    }

    private String render(HttpServletRequest request, LoggedInInfo user, Model model) throws IOException {
        model.addAttribute("page", viewModelAssembler.assemble(request, model.asMap(), user));
        return PAGE;
    }
}
