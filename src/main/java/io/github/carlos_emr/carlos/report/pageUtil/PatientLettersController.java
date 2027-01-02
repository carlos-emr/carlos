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

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.PatientLetterBatchService;
import io.github.carlos_emr.carlos.report.gate.ReportCalendarLocale;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateAccess;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateService;
import io.github.carlos_emr.carlos.report.pageUtil.GenerateLettersViewModel.PatientRow;
import io.github.carlos_emr.carlos.report.service.PatientEnvelopePdfService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Letters and envelopes for the patients that are ticked on the page. Whatever goes wrong, the user comes back to that
 * page with the same patients, and reads there whether letters may have been filed.
 *
 * @since 2006-09-25
 */
@Controller
@RequiresPrivilege("_report")
public class PatientLettersController {

    private static final Logger log = MiscUtils.getLogger();
    private static final DateTimeFormatter MOMENT = DateTimeFormatter.ofPattern("yyyy-MM-dd.HH.mm.ss");

    private final PatientLetterTemplateService templates;
    private final PatientLetterBatchService letters;
    private final PatientEnvelopePdfService envelopes;
    private final SecurityInfoManager security;

    /**
     * Creates the patient letters controller.
     *
     * @param templates PatientLetterTemplateService template catalog service
     * @param letters   PatientLetterBatchService batch PDF generator
     * @param envelopes PatientEnvelopePdfService envelope PDF generator
     * @param security  SecurityInfoManager privilege service for template-management link visibility
     */
    public PatientLettersController(PatientLetterTemplateService templates, PatientLetterBatchService letters,
            PatientEnvelopePdfService envelopes, SecurityInfoManager security) {
        this.templates = templates;
        this.letters = letters;
        this.envelopes = envelopes;
        this.security = security;
    }

    /** The page takes the patients from {@code demo} or {@code demos}. */
    @GetMapping("/report/ViewGenerateLetters")
    public String open(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("letterTemplates", templates.listUsable());
        model.addAttribute("page", buildViewModel(user, request));
        return "report/GenerateLetters";
    }

    /** Files a letter in the chart of every patient and answers with all of them in one PDF. */
    @PostMapping("/report/GenerateLetters")
    public String generate(@ModelAttribute PatientLettersForm form, LoggedInInfo user, HttpServletRequest request,
            Model model, HttpServletResponse response) {
        if (form.demos().isEmpty()) {
            return open(user, request, model, "noPatientsSelected");
        }
        byte[] pdf;
        try {
            pdf = letters.generate(user, form.reportLetter(), form.demos().toArray(String[]::new),
                    form.isFollowUpWanted(), form.followupType(), form.followupValue(), form.message());
        } catch (SecurityException refused) {
            throw refused;
        } catch (PatientLetterBatchService.OutcomeUncertainException uncertain) {
            log.error("Patient letters may have been filed, their files are kept: {}", LogSafe.exceptionTrace(uncertain));
            return open(user, request, model, "letterGenerationUncertain", response,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        } catch (PatientLetterRenderException failure) {
            log.error("Patient letters could not be printed ({})", failure.reason().name());
            return open(user, request, model, "letterGenerationFailed", response,
                    failure.reason() == PatientLetterRenderException.Reason.BUSY
                            ? HttpServletResponse.SC_SERVICE_UNAVAILABLE : HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        } catch (IllegalArgumentException _) {
            return open(user, request, model, "letterGenerationFailed", response, HttpServletResponse.SC_BAD_REQUEST);
        } catch (IOException | RuntimeException failure) {
            log.error("Patient letters could not be made: {}", LogSafe.exceptionTrace(failure));
            return open(user, request, model, "letterGenerationFailed", response,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        // The letters are filed by now: a download that fails must not look as if they were not.
        return send(pdf, "inline; filename=GeneratedLetters.pdf", response) ? null
                : open(user, request, model, "letterGenerationUncertain", response,
                        HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
    }

    /** Reads only. An envelope for each of the patients, or none if one of them cannot get one. */
    @GetMapping("/report/GenerateEnvelopes")
    public String printEnvelopes(@ModelAttribute PatientLettersForm form, LoggedInInfo user,
            HttpServletRequest request, Model model, HttpServletResponse response) {
        List<Demographic> addressees = envelopes.find(user, form.demos());
        if (addressees.isEmpty()) {
            return open(user, request, model, "noPatientsSelected");
        }
        if (addressees.size() != form.demos().size()) {
            return open(user, request, model, "letterSelectionIncomplete", response,
                    HttpServletResponse.SC_BAD_REQUEST);
        }
        byte[] pdf;
        try {
            pdf = envelopes.print(user.getLoggedInProviderNo(), addressees);
        } catch (RuntimeException failure) {
            log.error("Envelopes could not be printed: {}", LogSafe.exceptionTrace(failure));
            return open(user, request, model, "envelopeGenerationFailed", response,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return send(pdf, "filename=\"envelopePDF-" + LocalDateTime.now().format(MOMENT) + ".pdf\"", response) ? null
                : open(user, request, model, "envelopeGenerationFailed", response,
                        HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
    }

    /** @param notice the sentence that the page shows above the patients */
    private String open(LoggedInInfo user, HttpServletRequest request, Model model, String notice) {
        model.addAttribute(notice, true);
        return open(user, request, model);
    }

    private String open(LoggedInInfo user, HttpServletRequest request, Model model, String notice,
            HttpServletResponse response, int status) {
        response.setStatus(status);
        return open(user, request, model, notice);
    }

    private GenerateLettersViewModel buildViewModel(LoggedInInfo user, HttpServletRequest request) {
        String[] demos = request.getParameterValues("demos");
        if (demos == null) {
            demos = request.getParameterValues("demo");
        }
        List<PatientRow> patients = new ArrayList<>();
        if (demos != null) {
            DemographicNameAgeString deName = DemographicNameAgeString.getInstance();
            for (int i = 0; i < demos.length; i++) {
                Map<String, String> details = deName.getNameAgeSexHashtable(user, demos[i]);
                if (details == null || details.isEmpty()) {
                    continue;
                }
                patients.add(new PatientRow(
                        i + 1,
                        demos[i],
                        details.get("lastName"),
                        details.get("firstName"),
                        details.get("sex"),
                        details.get("age")));
            }
        }
        String followUpType = request.getParameter("followupType");
        String followUpValue = request.getParameter("followupValue");
        return new GenerateLettersViewModel(
                PatientLetterTemplateAccess.canManage(security, user),
                ReportCalendarLocale.calendarScript(request.getLocale()),
                followUpType != null && followUpValue != null,
                followUpType,
                followUpValue,
                patients);
    }

    /** @return {@code false} if nothing was sent, so that the page can still take the place of the PDF */
    private static boolean send(byte[] pdf, String disposition, HttpServletResponse response) {
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", disposition);
        response.setHeader("Cache-Control", "no-store");
        response.setDateHeader("Expires", 0);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLength(pdf.length);
        try {
            // A PDF that this program has drawn, with a type of its own: no HTML is written.
            response.getOutputStream().write(pdf); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
        } catch (IOException failure) {
            log.warn("The PDF of letters or envelopes could not be sent ({})", failure.getClass().getSimpleName());
            if (!response.isCommitted()) {
                response.reset();
                response.setHeader("Cache-Control", "no-store");
                response.setHeader("X-Content-Type-Options", "nosniff");
                return false;
            }
        }
        return true;
    }
}
