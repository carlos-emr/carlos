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

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ManageLetters;
import io.github.carlos_emr.carlos.report.letter.PatientLetterPdfService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateAccess;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateDto;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Problem;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Reason;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateParser;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTokenLoader;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Validates, trial-prints, and stores an HTML patient letter template for the Generate Letters workflow.
 *
 * <p>Implements {@link UploadedFilesAware}: under Struts 7 the {@code actionFileUpload}
 * interceptor delivers multipart files only through {@link #withUploadedFiles(List)}; it does not
 * call {@code setReportFile}/{@code setReportFileFileName} setters by naming convention.</p>
 *
 * <p>Requires {@code _admin} write or {@code _admin.reporting} write via
 * {@link PatientLetterTemplateAccess}, and POST (the upload persists a template).</p>
 *
 * @since 2026-02-03
 */
@PageController
public class ManagePatientLettersController extends PageSupport implements UploadReceiver {
    private static Logger log = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;

    /** Stored when the upload carried no usable original file name. */
    static final String FALLBACK_FILE_NAME = "letter-template.html";

    private static final String HTML_EXTENSION = ".html";

    /** Width of {@code report_letters.file_name}. */
    private static final int MAX_FILE_NAME_LENGTH = 255;

    private File reportFile;
    private String reportFileFileName;
    private final PatientLetterTokenLoader patientLetterTokenLoader;
    private final PatientLetterPdfService patientLetterPdfService;

    /**
     * Creates a new instance of ManagePatientLettersController.
     */
    public ManagePatientLettersController(SecurityInfoManager securityInfoManager,
            PatientLetterTokenLoader patientLetterTokenLoader, PatientLetterPdfService patientLetterPdfService) {
        this.securityInfoManager = securityInfoManager;
        this.patientLetterTokenLoader = patientLetterTokenLoader;
        this.patientLetterPdfService = patientLetterPdfService;
    }

    /**
     * Validates access, HTTP method, template HTML vocabulary, and trial PDF rendering before storing
     * the canonical template UTF-8 bytes.
     *
     * @return String Struts result name ({@code INPUT}, {@code SUCCESS}, {@code NONE}, or
     *         {@code "success_manage_from_prevention"})
     */
    @RequestMapping(path = "/report/ManageLetters", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/report/ManageLetters.jsp")
    @Outcome(view = "/WEB-INF/jsp/report/GenerateLetters.jsp")
    @Outcome(name = "success_manage_from_prevention", view = "/WEB-INF/jsp/prevention/PreventionReporting.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
        PatientLetterTemplateAccess.requireManage(securityInfoManager, info);

        // Saving a template is a mutation: refuse GET/HEAD before touching the upload or the DAO.
        if (!"POST".equals(request.getMethod())) {
            try {
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            } catch (IOException e) {
                log.warn("Unable to send 405 for non-POST letter template upload", e);
            }
            return NONE;
        }

        if (log.isTraceEnabled()) {
            log.trace("Start of ManagePatientLetters Action");
        }

        String reportName = request.getParameter("reportName");
        if (reportName == null || reportName.isBlank() || reportName.length() > 255 || reportFile == null) {
            return uploadFailure(request, response, HttpServletResponse.SC_BAD_REQUEST, null);
        }
        try (var input = PathValidationUtils.openValidatedUploadInputStream(reportFile)) {
            byte[] fileData = input.readNBytes(PatientLetterTemplateParser.MAX_TEMPLATE_BYTES + 1);
            PatientLetterTemplateParser parser = new PatientLetterTemplateParser(
                    patientLetterTokenLoader.knownTokens());
            PatientLetterTemplateDto dto = parser.parse(fileData);
            patientLetterPdfService.preview(dto);
            byte[] canonicalBytes = dto.canonicalHtml().getBytes(StandardCharsets.UTF_8);
            new ManageLetters().saveReport(
                    info.getLoggedInProviderNo(),
                    reportName.strip(),
                    resolveStoredFileName(),
                    canonicalBytes);
        } catch (PatientLetterTemplateException ex) {
            log.warn("Letter template upload refused ({})", ex.problems().get(0).reason().name());
            return uploadFailure(request, response, HttpServletResponse.SC_BAD_REQUEST, ex.problems());
        } catch (PatientLetterRenderException ex) {
            if (ex.reason() == PatientLetterRenderException.Reason.BUSY) {
                log.warn("Letter template upload refused (BUSY)");
                return uploadFailure(request, response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, null);
            }
            log.warn("Letter template upload refused (CANNOT_PRINT)");
            return uploadFailure(request, response,
                    HttpServletResponse.SC_BAD_REQUEST, List.of(new Problem(Reason.CANNOT_PRINT, "")));
        } catch (FileValidationException ex) {
            log.warn("Letter template upload rejected ({})", ex.getClass().getSimpleName());
            return uploadFailure(request, response, HttpServletResponse.SC_BAD_REQUEST, null);
        } catch (IOException ex) {
            if (ex.getCause() instanceof SecurityException) {
                log.warn("Letter template upload content rejected");
                return uploadFailure(request, response, HttpServletResponse.SC_BAD_REQUEST, null);
            }
            log.error("Letter template upload failed ({})", ex.getClass().getSimpleName());
            return uploadFailure(request, response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, null);
        } catch (RuntimeException ex) {
            log.error("Letter template upload failed ({})", ex.getClass().getSimpleName());
            return uploadFailure(request, response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, null);
        }

        if (log.isTraceEnabled()) {
            log.trace("End of ManagePatientLetters Action");
        }

        if ("success_manage_from_prevention".equals(request.getParameter("goto"))) {
            return "success_manage_from_prevention";
        }
        return SUCCESS;
    }

    private String uploadFailure(HttpServletRequest request, HttpServletResponse response,
            int status, List<Problem> problems) {
        response.setStatus(status);
        request.setAttribute("letterUploadFailed", Boolean.TRUE);
        if (problems != null && !problems.isEmpty()) {
            request.setAttribute("letterUploadProblems", problems);
        }
        request.setAttribute("letterTokens", patientLetterTokenLoader
                .knownTokens()
                .stream()
                .sorted()
                .toList());
        return INPUT;
    }

    /**
     * Returns the name to store for the uploaded template, normalizing any validated extension to
     * {@code .html}.
     *
     * <p>Struts hands the action the multipart temp file, whose name is a server-generated
     * {@code upload_*.tmp}; storing that was issue #3963. The name the user chose arrives with the
     * upload in {@link #withUploadedFiles(List)}. That value is reduced to a safe basename with
     * {@link PathValidationUtils#validateFileName(String)}, given a {@code .html} extension, and
     * capped at the {@code report_letters.file_name} column width.</p>
     *
     * @return String the sanitized original file name with {@code .html} extension, or
     *         {@link #FALLBACK_FILE_NAME} when the browser sent none or it cannot be made safe
     */
    String resolveStoredFileName() {
        if (reportFileFileName == null || reportFileFileName.trim().isEmpty()) {
            return FALLBACK_FILE_NAME;
        }
        try {
            String safeName = PathValidationUtils.validateFileName(reportFileFileName);
            int dot = safeName.lastIndexOf('.');
            String stem = dot > 0 ? safeName.substring(0, dot) : safeName;
            int maxStemLength = MAX_FILE_NAME_LENGTH - HTML_EXTENSION.length();
            if (stem.length() > maxStemLength) {
                stem = stem.substring(stem.length() - maxStemLength);
            }
            return stem + HTML_EXTENSION;
        } catch (FileValidationException e) {
            log.warn("Uploaded letter template name rejected; storing fallback name");
            return FALLBACK_FILE_NAME;
        }
    }

    public File getReportFile() {
        return reportFile;
    }

    /**
     * Sets the uploaded template file. Deliberately not a {@code @StrutsParameter}: the file comes
     * only from {@link #withUploadedFiles(List)}, never from a request parameter naming a path.
     *
     * @param reportFile File the multipart temp file
     */
    public void setReportFile(File reportFile) {
        this.reportFile = reportFile;
    }

    /**
     * Receives the multipart upload from Struts 7's {@code ActionFileUploadInterceptor}.
     * Only the {@code reportFile} input is accepted; its temp file is checked against the allowed
     * upload roots here and again in {@link #execute} before it is read.
     *
     * @param uploadedFiles List&lt;UploadedFile&gt; the files in the request; may be {@code null}
     */
    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles == null) {
            return;
        }
        for (UploadedFile uploaded : uploadedFiles) {
            if (uploaded != null && "reportFile".equals(uploaded.getInputName())) {
                try {
                    this.reportFile = PathValidationUtils.validateUploadContent(uploaded.getContent());
                } catch (SecurityException _) {
                    log.warn("Letter template upload content rejected");
                    this.reportFile = null;
                    this.reportFileFileName = null;
                    return;
                }
                this.reportFileFileName = uploaded.getOriginalName();
                return;
            }
        }
    }

    public String getReportFileFileName() {
        return reportFileFileName;
    }

    /**
     * Sets the browser-supplied original name of {@code reportFile}. Normally populated by
     * {@link #withUploadedFiles(List)}; not a {@code @StrutsParameter}, so a plain request
     * parameter cannot replace the name that arrived with the file.
     *
     * @param reportFileFileName String the untrusted client file name
     */
    public void setReportFileFileName(String reportFileFileName) {
        this.reportFileFileName = reportFileFileName;
    }
}
