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
package io.github.carlos_emr.carlos.report.pageUtil;

import java.io.IOException;
import java.util.regex.Pattern;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.letter.PatientLetterPdfService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateAccess;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateDto;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateParser;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTokenLoader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Renders an inline PDF preview of a stored HTML patient letter template with {@code [token]}
 * placeholders in place of patient values.
 *
 * <p>Requires {@code _admin} write or {@code _admin.reporting} write via
 * {@link PatientLetterTemplateAccess}, reads no patient data, and writes nothing to disk or the
 * database.</p>
 *
 * @since 2026-12-04
 */
@PageController
public class PreviewPatientLetterController extends PageSupport {

    private static final Pattern TEMPLATE_ID = Pattern.compile("[1-9][0-9]{0,8}");
    private static final Logger log = MiscUtils.getLogger();

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final ReportLettersDao reportLettersDao;
    private final PatientLetterTokenLoader patientLetterTokenLoader;
    private final PatientLetterPdfService patientLetterPdfService;

    public PreviewPatientLetterController(SecurityInfoManager securityInfoManager, ReportLettersDao reportLettersDao,
            PatientLetterTokenLoader patientLetterTokenLoader, PatientLetterPdfService patientLetterPdfService) {
        this.securityInfoManager = securityInfoManager;
        this.reportLettersDao = reportLettersDao;
        this.patientLetterTokenLoader = patientLetterTokenLoader;
        this.patientLetterPdfService = patientLetterPdfService;
    }

    /**
     * Validates template management privilege, HTTP method, and {@code reportID}, re-parses the
     * stored template, and streams an inline preview PDF.
     *
     * @return String {@link ActionSupport#NONE} on every code path
     */
    @RequestMapping(path = "/report/PreviewLetter", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() {
        PatientLetterTemplateAccess.requireManage(
                securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request));

        String method = request.getMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            response.setHeader("Allow", "GET, HEAD");
            sendErrorSafely(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        String reportId = request.getParameter("reportID");
        if (reportId == null || !TEMPLATE_ID.matcher(reportId).matches()) {
            sendErrorSafely(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        int id;
        try {
            id = Integer.parseInt(reportId);
        } catch (NumberFormatException _) {
            sendErrorSafely(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        ReportLetters letter = reportLettersDao.find(id);
        if (letter == null || "1".equals(letter.getArchive()) || letter.getReportFile() == null) {
            sendErrorSafely(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        PatientLetterTemplateDto dto;
        try {
            dto = new PatientLetterTemplateParser(
                    patientLetterTokenLoader.knownTokens())
                    .parse(letter.getReportFile());
        } catch (PatientLetterTemplateException _) {
            sendErrorSafely(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        byte[] pdf;
        try {
            pdf = patientLetterPdfService.preview(dto);
        } catch (PatientLetterRenderException ex) {
            log.warn("Letter template preview refused ({})", ex.reason().name());
            int status = ex.reason() == PatientLetterRenderException.Reason.BUSY
                    ? HttpServletResponse.SC_SERVICE_UNAVAILABLE
                    : HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
            sendErrorSafely(status);
            return NONE;
        }

        if (pdf == null || pdf.length < 4
                || pdf[0] != '%' || pdf[1] != 'P' || pdf[2] != 'D' || pdf[3] != 'F') {
            sendErrorSafely(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }

        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "inline; filename=\"letter-preview.pdf\"");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLength(pdf.length);

        try {
            ServletOutputStream output = response.getOutputStream();
            // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- inline PDF bytes rendered from validated HTML template with nosniff
            output.write(pdf);
            output.flush();
        } catch (IOException ex) {
            log.error("Failed to stream patient letter preview ({})", ex.getClass().getSimpleName());
            if (!response.isCommitted()) {
                sendErrorSafely(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
        return NONE;
    }

    private void sendErrorSafely(int status) {
        try {
            response.sendError(status);
        } catch (IOException ex) {
            log.warn("Unable to send HTTP {} for letter template preview ({})",
                    status, ex.getClass().getSimpleName());
        }
    }
}
