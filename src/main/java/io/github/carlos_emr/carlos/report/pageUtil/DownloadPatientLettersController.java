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
import java.io.InputStream;
import java.util.regex.Pattern;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateAccess;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateParser;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;

/**
 * Streams a stored patient letter template or the bundled HTML starter template as a sandboxed
 * attachment download.
 *
 * <p>Requires {@code _admin} write or {@code _admin.reporting} write via
 * {@link PatientLetterTemplateAccess}. Never echoes client-supplied file names into
 * response headers.</p>
 *
 * @since 2006-11-06
 */
@PageController
public class DownloadPatientLettersController extends PageSupport {
    /** A report_letters id: a positive int, no sign or spaces. */
    private static final Pattern TEMPLATE_ID = Pattern.compile("[1-9][0-9]{0,8}");
    private static final String STARTER_RESOURCE = "/patient-letter-templates/starter-letter.html";

    private static final Logger log = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final ReportLettersDao reportLettersDao;

    /**
     * Creates a new DownloadPatientLettersController.
     */
    public DownloadPatientLettersController(SecurityInfoManager securityInfoManager, ReportLettersDao reportLettersDao) {
        this.securityInfoManager = securityInfoManager;
        this.reportLettersDao = reportLettersDao;
    }

    /**
     * Validates access and downloads either the starter HTML template (when {@code starter=true})
     * or the stored template identified by {@code reportID} as a sandboxed attachment.
     *
     * @return String {@link ActionSupport#NONE} on every code path
     */
    @GetOrPostMapping("/report/DownloadLetter")
    @RequiresPrivilege(value = {"_admin.reporting", "_admin"}, level = SecurityInfoManager.WRITE)
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        PatientLetterTemplateAccess.requireManage(
                securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request));

        if ("true".equals(request.getParameter("starter"))) {
            streamStarterTemplate(response);
            return NONE;
        }

        String reportId = request.getParameter("reportID");
        if (reportId == null || !TEMPLATE_ID.matcher(reportId).matches()) {
            sendErrorSafely(response, HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        int id;
        try {
            id = Integer.parseInt(reportId);
        } catch (NumberFormatException _) {
            sendErrorSafely(response, HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        ReportLetters letter = reportLettersDao.find(id);
        if (letter == null || "1".equals(letter.getArchive()) || letter.getReportFile() == null) {
            sendErrorSafely(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        byte[] content = letter.getReportFile();
        String extension = PatientLetterTemplateParser.looksLikeHtml(content) ? ".html" : ".jrxml";
        sendAttachment(response, "letter-template-" + id + extension, content);
        return NONE;
    }

    private void streamStarterTemplate(HttpServletResponse response) {
        byte[] content;
        try (InputStream stream = DownloadPatientLettersController.class.getResourceAsStream(STARTER_RESOURCE)) {
            if (stream == null) {
                log.error("Bundled starter letter template resource missing");
                sendErrorSafely(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                return;
            }
            content = stream.readAllBytes();
        } catch (IOException ex) {
            log.error("Failed to read starter patient letter template ({})", ex.getClass().getSimpleName());
            sendErrorSafely(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return;
        }
        sendAttachment(response, "letter-template-starter.html", content);
    }

    private void sendAttachment(HttpServletResponse response, String filename, byte[] content) {
        response.setContentType("application/octet-stream");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Security-Policy", "sandbox; default-src 'none'");
        response.setContentLength(content.length);

        try {
            ServletOutputStream output = response.getOutputStream();
            // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- attachment download of validated template bytes with nosniff and sandbox CSP
            output.write(content);
            output.flush();
        } catch (IOException ex) {
            log.error("Failed to stream patient letter template ({})", ex.getClass().getSimpleName());
            if (!response.isCommitted()) {
                sendErrorSafely(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
    }

    private void sendErrorSafely(HttpServletResponse response, int status) {
        try {
            response.sendError(status);
        } catch (IOException ex) {
            log.warn("Unable to send HTTP {} for letter template download ({})", status, ex.getClass().getSimpleName());
        }
    }
}
