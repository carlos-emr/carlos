/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.io.IOException;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Objects;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService.Failure;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService.Reason;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService.Result;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.PatientEndYearStatementSummary;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * What a patient paid privately in a year.
 *
 * @since 2026-04-26
 */
@Controller
@RequiresPrivilege("_billing")
public class EndYearStatementController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String PAGE = "billing/CA/ON/endYearStatement";

    private final PatientEndYearStatementService statements;

    public EndYearStatementController(PatientEndYearStatementService statements) {
        this.statements = statements;
    }

    @GetMapping("/billing/CA/ON/endYearStatement")
    public String show(@ModelAttribute EndYearStatementForm form, Model model) {
        fillIn(form, model);
        return PAGE;
    }

    /** The search for patients leads here with the one who was chosen. */
    @GetOrPostMapping("/billing/CA/ON/endYearStatement/demosearch")
    public String findPatient(@ModelAttribute EndYearStatementForm form, LoggedInInfo user, PageMessages messages,
                              Model model) {
        fillIn(form, model);
        try {
            Demographic patient = statements.findUniquePatient(user, form.demographic_no(), form.firstNameParam(),
                    form.lastNameParam());
            model.addAttribute("summary", PatientEndYearStatementSummary.builder()
                    .patientNo(patient.getChartNo())
                    .patientName(patient.getFormattedName())
                    .hin(patient.getHin())
                    .address(patient.getAddress() + " " + patient.getCity() + " "
                            + ISO36612.forAddress(patient.getProvince()))
                    .phone(patient.getPhone() + " " + patient.getPhone2())
                    .build());
        } catch (Failure failure) {
            log(failure, form.demographic_no());
            messages.addError(failure.reason().i18nKey());
        }
        return PAGE;
    }

    /** The form posts. A GET shows the same statement and writes nothing. */
    @GetOrPostMapping("/billing/CA/ON/endYearStatement/search")
    public String search(@ModelAttribute EndYearStatementForm form, LoggedInInfo user, PageMessages messages,
                         Model model) {
        fillIn(form, model);
        model.addAttribute("fromDateParam", form.fromDateParam());
        model.addAttribute("toDateParam", form.toDateParam());
        try {
            Result statement = statement(user, form.demographicNoParam(), form.firstNameParam(), form.lastNameParam(),
                    form.fromDateParam(), form.toDateParam());
            model.addAttribute("summary", statement.summary());
            model.addAttribute("result", statement.invoices());
            // For Print PDF, which prints this statement even if the dates of the form have changed since.
            model.addAttribute("statementDemographicNo", statement.summary().getPatientNo());
            model.addAttribute("statementFromDate", StringUtils.defaultIfBlank(form.fromDateParam(), ""));
            model.addAttribute("statementToDate", StringUtils.defaultIfBlank(form.toDateParam(), ""));
        } catch (InvalidDateException invalid) {
            messages.addErrorText(invalid.getMessage());
        } catch (Failure failure) {
            log(failure, form.demographicNoParam());
            messages.addError(failure.reason().i18nKey());
        }
        return PAGE;
    }

    /**
     * Prints the statement that the page shows, or the one that the form asks for if the page shows none. The form posts;
     * a GET gives the same file and writes nothing.
     */
    @GetOrPostMapping("/billing/CA/ON/endYearStatement/pdf")
    public void print(@ModelAttribute EndYearStatementForm form, LoggedInInfo user, PageMessages messages,
                      HttpServletResponse response) throws IOException {
        boolean shown = StringUtils.isNotEmpty(form.statementDemographicNo());
        if (shown && !form.statementDemographicNo().matches("\\d{1,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        String patientNo = shown ? form.statementDemographicNo() : form.demographicNoParam();
        String from = shown ? form.statementFromDate() : form.fromDateParam();
        String to = shown ? form.statementToDate() : form.toDateParam();
        Result statement;
        try {
            statement = statement(user, patientNo, shown ? null : form.firstNameParam(),
                    shown ? null : form.lastNameParam(), from, to);
        } catch (InvalidDateException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalid.getMessage());
            return;
        } catch (Failure failure) {
            log(failure, patientNo);
            response.sendError(isAboutThePatient(failure) ? HttpServletResponse.SC_BAD_REQUEST
                    : HttpServletResponse.SC_INTERNAL_SERVER_ERROR, messages.text(failure.reason().i18nKey()));
            return;
        }
        try {
            statements.writePdfResponse(response, "end_year_statement_report", statement, from, to);
        } catch (Failure failure) {
            log(failure, patientNo);
            if (!response.isCommitted()) {
                response.reset();
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                        messages.text(failure.reason().i18nKey()));
            }
        }
    }

    /** Fills in the patient again. */
    private static void fillIn(EndYearStatementForm form, Model model) {
        String firstName = Objects.toString(form.firstNameParam(), "");
        String lastName = Objects.toString(form.lastNameParam(), "");
        model.addAttribute("firstNameParamEcho", firstName);
        model.addAttribute("lastNameParamEcho", lastName);
        model.addAttribute("patientNameDisplay",
                firstName.isEmpty() || lastName.isEmpty() ? "" : firstName + " " + lastName);
        model.addAttribute("demographicNoParamEcho",
                Objects.toString(StringUtils.defaultIfEmpty(form.demographicNoParam(), form.demographic_no()), ""));
    }

    private Result statement(LoggedInInfo user, String patientNo, String firstName, String lastName, String from,
                             String to) {
        Date fromDate = date(from, "from date");
        Date toDate = date(to, "to date");
        return statements.aggregateInvoices(statements.findUniquePatient(user, patientNo, firstName, lastName),
                fromDate, toDate);
    }

    /** @return {@code null}, which is no limit, if the field is blank */
    private static Date date(String text, String field) {
        if (StringUtils.isBlank(text)) {
            return null;
        }
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd");
        format.setLenient(false);
        ParsePosition position = new ParsePosition(0);
        Date date = format.parse(text, position);
        // The format stops at the first character that it cannot read, and a typing error must not widen the statement.
        if (date == null || position.getIndex() != text.length()) {
            throw new InvalidDateException(field);
        }
        return date;
    }

    /** @return whether the request names no patient, or more than one, and nothing went wrong here */
    private static boolean isAboutThePatient(Failure failure) {
        return failure.reason() == Reason.PATIENT_NOT_FOUND || failure.reason() == Reason.PATIENT_NOT_UNIQUE;
    }

    private static void log(Failure failure, String patientNo) {
        String patient = LogSafe.sanitize(patientNo);
        if (isAboutThePatient(failure)) {
            logger.info("End-of-year statement for demographicNo={}: {}", patient, failure.reason());
        } else {
            // The trace without its messages: that of a database failure can contain the values of the query.
            logger.error("End-of-year statement for demographicNo={} failed: {}, trace={}", patient, failure.reason(),
                    LogSafe.exceptionTrace(failure.getCause()));
        }
    }

    private static final class InvalidDateException extends RuntimeException {
        InvalidDateException(String field) {
            super("Invalid " + field + ". Use yyyy-MM-dd.");
        }
    }
}
