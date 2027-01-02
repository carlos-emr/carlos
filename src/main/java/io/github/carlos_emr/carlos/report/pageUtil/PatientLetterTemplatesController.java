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
import java.util.List;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.gate.ReportCalendarLocale;
import io.github.carlos_emr.carlos.report.letter.PatientLetterPdfService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateDto;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Problem;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Reason;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateParser;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateService;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The library of letter templates. A template is offered to every user of the clinic, so all of it needs the right to
 * manage them. A file that was uploaded leaves this class only as a download that no browser shows, or as a PDF.
 *
 * @since 2006-11-06
 */
@Controller
@RequiresPrivilege(value = {"_admin.reporting", "_admin"}, level = SecurityInfoManager.WRITE)
public class PatientLetterTemplatesController {

    /** Stored when the browser sent no name, or one that cannot be made safe. */
    static final String FALLBACK_FILE_NAME = "letter-template.html";

    private static final Logger log = MiscUtils.getLogger();
    private static final String STARTER = "patient-letter-templates/starter-letter.html";
    private static final String HTML_EXTENSION = ".html";
    /** The width of the columns for the name of a template and for that of its file. */
    private static final int MAX_NAME_LENGTH = 255;

    private final PatientLetterTemplateService templates;
    private final PatientLetterPdfService pdfs;

    public PatientLetterTemplatesController(PatientLetterTemplateService templates, PatientLetterPdfService pdfs) {
        this.templates = templates;
        this.pdfs = pdfs;
    }

    @GetMapping("/report/ViewManageLetters")
    public String list(Model model) {
        model.addAttribute("letterTokens", templates.placeholders());
        model.addAttribute("letterTemplates", templates.list());
        return "report/ManageLetters";
    }

    /** Stores a template that holds only what a letter may hold, and that a trial shows to be printable. */
    @PostMapping("/report/ManageLetters")
    public String upload(@RequestParam(required = false) String reportName,
            @RequestParam(required = false) MultipartFile reportFile, LoggedInInfo user,
            HttpServletRequest request, Model model, HttpServletResponse response) {
        if (StringUtils.isBlank(reportName) || reportName.length() > MAX_NAME_LENGTH || reportFile == null) {
            return refuse(reportName, List.of(), HttpServletResponse.SC_BAD_REQUEST, model, response);
        }
        PatientLetterTemplateDto template;
        try {
            template = templates.read(beginningOf(reportFile));
            pdfs.preview(template);
        } catch (PatientLetterTemplateException refused) {
            log.warn("Letter template upload refused ({})", refused.problems().getFirst().reason().name());
            return refuse(reportName, refused.problems(), HttpServletResponse.SC_BAD_REQUEST, model, response);
        } catch (IOException failure) {
            log.error("The file of a letter template could not be read ({})", failure.getClass().getSimpleName());
            return refuse(reportName, List.of(), HttpServletResponse.SC_INTERNAL_SERVER_ERROR, model, response);
        } catch (PatientLetterRenderException failure) {
            log.warn("Letter template upload refused, the trial print failed ({})", failure.reason().name());
            return failure.reason() == PatientLetterRenderException.Reason.BUSY
                    ? refuse(reportName, List.of(), HttpServletResponse.SC_SERVICE_UNAVAILABLE, model, response)
                    : refuse(reportName, List.of(new Problem(Reason.CANNOT_PRINT, "")),
                            HttpServletResponse.SC_BAD_REQUEST, model, response);
        }
        try {
            templates.add(user.getLoggedInProviderNo(), reportName.strip(),
                    storedFileName(reportFile.getOriginalFilename()), template);
        } catch (RuntimeException failure) {
            log.error("A letter template was not stored: {}", LogSafe.exceptionTrace(failure));
            return refuse(reportName, List.of(), HttpServletResponse.SC_INTERNAL_SERVER_ERROR, model, response);
        }
        model.addAttribute("letterTemplates", templates.listUsable());
        // The caller already passed class-level template-management privilege checks.
        model.addAttribute("page", new GenerateLettersViewModel(
                true,
                ReportCalendarLocale.calendarScript(request.getLocale()),
                false,
                "",
                "",
                List.of()));
        return "report/GenerateLetters";
    }

    /** For example an empty file. */
    @ExceptionHandler
    public String uploadRefused(UploadRefusedException refused, PageMessages messages, HttpServletRequest request,
            Model model, HttpServletResponse response) {
        messages.addErrors(refused);
        return refuse(request.getParameter("reportName"), List.of(), HttpServletResponse.SC_BAD_REQUEST,
                model, response);
    }

    /** The stored file, also one of the older format, so that its wording can be used in a new one. */
    @GetMapping(value = "/report/DownloadLetter", params = "!starter")
    public void download(@RequestParam(required = false) String reportID, HttpServletResponse response)
            throws IOException {
        Optional<ReportLetters> template = findOrRefuse(reportID, response);
        if (template.isPresent()) {
            byte[] file = template.get().getReportFile();
            sendAttachment("letter-template-" + template.get().getId()
                    + (PatientLetterTemplateParser.looksLikeHtml(file) ? HTML_EXTENSION : ".jrxml"), file, response);
        }
    }

    /** The example that comes with CARLOS. */
    @GetMapping("/report/DownloadStarterLetter")
    public void downloadStarter(HttpServletResponse response) throws IOException {
        sendAttachment("letter-template-starter.html", new ClassPathResource(STARTER).getContentAsByteArray(), response);
    }

    /** A stored template in print, with its placeholders in the place of patient data. */
    @GetMapping("/report/PreviewLetter")
    public void preview(@RequestParam(required = false) String reportID, HttpServletResponse response)
            throws IOException {
        Optional<ReportLetters> template = findOrRefuse(reportID, response);
        if (template.isEmpty()) {
            return;
        }
        byte[] pdf;
        try {
            pdf = pdfs.preview(templates.read(template.get().getReportFile()));
        } catch (PatientLetterTemplateException _) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return;
        } catch (PatientLetterRenderException failure) {
            log.warn("Letter template preview refused ({})", failure.reason().name());
            response.sendError(failure.reason() == PatientLetterRenderException.Reason.BUSY
                    ? HttpServletResponse.SC_SERVICE_UNAVAILABLE : HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return;
        }
        response.setHeader("Cache-Control", "no-store");
        send(pdf, "application/pdf", "inline; filename=\"letter-preview.pdf\"", response);
    }

    @PostMapping("/report/DeleteLetter")
    public String delete(@RequestParam(required = false) String reportID, Model model, HttpServletResponse response) {
        int id = numberOf(reportID);
        int status;
        if (id == 0) {
            status = HttpServletResponse.SC_BAD_REQUEST;
        } else {
            try {
                status = templates.archive(id) ? HttpServletResponse.SC_OK : HttpServletResponse.SC_NOT_FOUND;
            } catch (RuntimeException failure) {
                log.error("A letter template was not archived: {}", LogSafe.exceptionTrace(failure));
                status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
            }
        }
        if (status != HttpServletResponse.SC_OK) {
            response.setStatus(status);
            model.addAttribute("letterDeleteFailed", true);
        }
        return list(model);
    }

    private String refuse(String reportName, List<Problem> problems, int status, Model model,
            HttpServletResponse response) {
        response.setStatus(status);
        model.addAttribute("reportName", StringUtils.defaultString(reportName));
        model.addAttribute("letterUploadFailed", true);
        model.addAttribute("letterUploadProblems", problems);
        return list(model);
    }

    /** No more than shows that the file is too large. */
    private static byte[] beginningOf(MultipartFile file) throws IOException {
        try (InputStream content = file.getInputStream()) {
            return content.readNBytes(PatientLetterTemplateParser.MAX_TEMPLATE_BYTES + 1);
        }
    }

    /** @return the name of the file of the user, without its folder and with the extension of a template */
    static String storedFileName(String sent) {
        if (StringUtils.isBlank(sent)) {
            return FALLBACK_FILE_NAME;
        }
        try {
            String safe = PathValidationUtils.validateFileName(sent);
            int dot = safe.lastIndexOf('.');
            String stem = dot > 0 ? safe.substring(0, dot) : safe;
            return StringUtils.right(stem, MAX_NAME_LENGTH - HTML_EXTENSION.length()) + HTML_EXTENSION;
        } catch (FileValidationException _) {
            log.warn("Uploaded letter template name rejected; storing fallback name");
            return FALLBACK_FILE_NAME;
        }
    }

    private Optional<ReportLetters> findOrRefuse(String reportID, HttpServletResponse response) throws IOException {
        int id = numberOf(reportID);
        if (id == 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return Optional.empty();
        }
        Optional<ReportLetters> template = templates.find(id);
        if (template.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
        return template;
    }

    /** @return 0, which no template has, if this is not the number of one */
    private static int numberOf(String reportID) {
        return reportID != null && reportID.matches("[1-9]\\d{0,8}") ? Integer.parseInt(reportID) : 0;
    }

    /** The browser saves the file under a name of ours and never shows it. */
    private static void sendAttachment(String name, byte[] file, HttpServletResponse response) throws IOException {
        response.setHeader("Content-Security-Policy", "sandbox; default-src 'none'");
        send(file, "application/octet-stream", "attachment; filename=\"" + name + "\"", response);
    }

    private static void send(byte[] file, String type, String disposition, HttpServletResponse response)
            throws IOException {
        response.setContentType(type);
        response.setHeader("Content-Disposition", disposition);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLength(file.length);
        // A PDF or an attachment, each with a type of its own that the browser may not guess again: no HTML is written.
        response.getOutputStream().write(file); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
    }
}
