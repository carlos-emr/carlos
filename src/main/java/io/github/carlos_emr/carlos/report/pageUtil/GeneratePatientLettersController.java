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
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.PatientLetterBatchService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** Generates a complete letter batch before filing documents and follow-ups. */
@PageController
public class GeneratePatientLettersController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();
    private static final Logger log = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final PatientLetterBatchService patientLetterBatchService;

    public GeneratePatientLettersController(SecurityInfoManager securityInfoManager,
            PatientLetterBatchService patientLetterBatchService) {
        this.securityInfoManager = securityInfoManager;
        this.patientLetterBatchService = patientLetterBatchService;
    }

    @RequestMapping(path = "/report/GenerateLetters", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/report/GenerateLetters.jsp")
    public String execute() {
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(info, "_report", "r", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String[] demos = request.getParameterValues("demos");
        if (demos == null || demos.length == 0) {
            request.setAttribute(GenerateEnvelopesController.NO_PATIENTS_SELECTED_ATTRIBUTE, Boolean.TRUE);
            return INPUT;
        }
        byte[] pdf;
        try {
            pdf = patientLetterBatchService.generate(info,
                    request.getParameter("reportLetter"), demos, "ON".equals(request.getParameter("addFollowUp")),
                    request.getParameter("followupType"), request.getParameter("followupValue"),
                    request.getParameter("message"));
        } catch (SecurityException denied) {
            throw denied;
        } catch (PatientLetterBatchService.OutcomeUncertainException _) {
            log.error("Patient letter commit outcome is unknown; generated files retained for reconciliation");
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            request.setAttribute("letterGenerationUncertain", Boolean.TRUE);
            return INPUT;
        } catch (PatientLetterRenderException failure) {
            log.error("Patient letter batch could not be rendered ({})", failure.reason().name());
            int status = failure.reason() == PatientLetterRenderException.Reason.BUSY
                    ? HttpServletResponse.SC_SERVICE_UNAVAILABLE
                    : HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
            return generationFailure(status);
        } catch (IllegalArgumentException _) {
            return generationFailure(HttpServletResponse.SC_BAD_REQUEST);
        } catch (Exception failure) {
            log.error("Patient letter batch failed ({})", failure.getClass().getSimpleName());
            return generationFailure(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        response.setHeader("Content-Disposition", "inline; filename=GeneratedLetters.pdf");
        response.setHeader("Cache-Control", "no-store");
        response.setDateHeader("Expires", 0);
        response.setContentType("application/pdf");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLength(pdf.length);
        try {
            // The batch renderer/strict merger returns binary PDF; no HTML is written and sniffing is disabled.
            response.getOutputStream().write(pdf); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
        } catch (IOException failure) {
            // Clinical records are already committed; do not claim they were rolled back.
            log.warn("Saved patient letters could not be downloaded ({})", failure.getClass().getSimpleName());
            if (!response.isCommitted()) {
                response.reset();
                response.setHeader("Cache-Control", "no-store");
                response.setHeader("X-Content-Type-Options", "nosniff");
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                request.setAttribute("letterGenerationUncertain", Boolean.TRUE);
                return INPUT;
            }
        }
        return NONE;
    }

    private String generationFailure(int status) {
        response.setStatus(status);
        request.setAttribute("letterGenerationFailed", Boolean.TRUE);
        return INPUT;
    }
}
