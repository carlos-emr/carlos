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
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportWebService;
import io.github.carlos_emr.carlos.demographic.cdsimport.assembler.CdsImportViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsUploadSubmissionService;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsUploadException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The page of the CDS import and the runs it starts: their state, patients, diagnostics and reports, and
 * the requests to stop a run, to go on with it or to decide about a diagnostic. A click alone never
 * clears a clinical blocker.
 *
 * <p>Except for the page and the report, each address answers JSON of the import contract and names the
 * parameters it accepts ({@link CdsWebService#answer}). No answer tells where a report or a detail is
 * stored.</p>
 *
 * @since 2026-10-30
 */
@Controller
@RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
public class CdsImportRunController {
    private static final String RUN_ID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    private final CdsWebService web;
    private final CdsImportService imports;
    private final CdsUploadSubmissionService submissions;
    private final CdsImportViewModelAssembler assembler;
    private final SecurityInfoManager security;

    public CdsImportRunController(CdsWebService web, CdsImportService imports,
            CdsUploadSubmissionService submissions, CdsImportViewModelAssembler assembler,
            SecurityInfoManager security) {
        this.web = web;
        this.imports = imports;
        this.submissions = submissions;
        this.assembler = assembler;
        this.security = security;
    }

    @GetMapping("/form/importUpload")
    public String show(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        CdsWebService.requireImportRight(user, security);
        var actor = web.authorize(request);
        response.setHeader("Cache-Control", "no-store");
        model.addAttribute("model", assembler.assemble(actor));
        model.addAttribute("mayOpenExport", CdsExportWebService.mayOpen(user, security));
        return "demographic/demographicImport";
    }

    /** A page that still sends the whole file at once is told to load again. */
    @PostMapping("/form/importUpload")
    public void refuseWholeFile(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.authorize(request);
        web.json(response, 409, Map.of("ok", false, "code", "IMPORT_CLIENT_REFRESH_REQUIRED", "message",
                "Reload Demographic Import before uploading. The previous synchronous upload protocol is no longer accepted."));
    }

    @PostMapping("/form/cdsImportSubmit")
    public void submit(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute CdsImportSubmitForm form, BindingResult problems) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, 202,
                Set.of("uploadId", "providerNo", "programId", "facilityId", "sourceNamespace", "sourceProfile",
                        "mergeExisting", "dryRun", "matchProviderNames", "timeshiftInDays", "courseId", "synthetic"),
                problems, actor -> Map.of("ok", true, "accepted", true,
                        "job", web.job(submissions.submit(actor, form.command()))));
    }

    /** The run and its summary from one read, so that they always belong together. */
    @GetMapping("/form/cdsImportStatus")
    public void showStatus(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam(required = false) String runId) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("runId", CdsWebService.BACKGROUND), actor -> {
            var observed = imports.observe(actor, runId);
            return Map.of("ok", true, "job", web.job(observed.job()), "summary", web.summary(observed.summary()));
        });
    }

    @GetMapping("/form/cdsImportListPatients")
    public void listPatients(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute CdsImportPageForm page, BindingResult problems) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("runId", "afterKey", "limit", CdsWebService.BACKGROUND), problems, actor -> {
            page.requireBounds();
            var rows = imports.patients(actor, page.runId(), page.afterKey(), page.limit());
            return rows(rows.stream().map(web::patient).toList(), rows.isEmpty() ? null : rows.getLast().patientKey(), page);
        });
    }

    @GetMapping("/form/cdsImportListDiagnostics")
    public void listDiagnostics(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute CdsImportPageForm page, BindingResult problems) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("runId", "afterId", "limit", CdsWebService.BACKGROUND), problems, actor -> {
            page.requireBounds();
            var rows = imports.diagnostics(actor, page.runId(), page.afterId(), page.limit());
            return rows(rows.stream().map(web::diagnostic).toList(), rows.isEmpty() ? null : rows.getLast().id(), page);
        });
    }

    /** The evidence of one diagnostic, without anything of a patient. */
    @GetMapping("/form/cdsImportDiagnostic")
    public void showDiagnostic(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam(required = false) String runId, @RequestParam(required = false) String diagnosticId)
            throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("runId", "diagnosticId"), actor -> {
            if (runId == null || !runId.matches(RUN_ID) || diagnosticId == null
                    || !diagnosticId.matches("[1-9][0-9]{0,17}")) {
                throw new CdsUploadException("IMPORT_DIAGNOSTIC_INVALID", 400);
            }
            return Map.of("ok", true, "evidence",
                    web.summary(imports.diagnosticEvidence(actor, runId, Long.parseLong(diagnosticId))));
        });
    }

    /** Links to a report are kept, so this address also answers without the number of the contract. */
    @GetMapping("/form/cdsImportReport")
    public void downloadReport(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam(required = false) String runId, @RequestParam(required = false) String type)
            throws IOException {
        CdsWebService.requireImportRight(user, security);
        try {
            var actor = web.authorize(request);
            web.readOnlyParameters(request, Set.of("runId", "type"));
            if (runId == null || !runId.matches("[0-9a-f-]{36}")
                    || type == null || !Set.of("event", "error", "receipt", "units").contains(type)) {
                throw new CdsUploadException("IMPORT_REPORT_INVALID", 400);
            }
            var path = imports.report(actor, runId, type);
            response.setContentType("application/octet-stream");
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Content-Security-Policy", "sandbox");
            response.setHeader("Content-Disposition",
                    "attachment; filename=\"cds-import-" + runId + "-" + type + ".log\"");
            response.setContentLengthLong(Files.size(path));
            if (!"HEAD".equals(request.getMethod())) {
                try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                    input.transferTo(response.getOutputStream());
                }
            }
        } catch (Exception failure) {
            web.failure(response, failure);
        }
    }

    /** The links to the logs that lay in the session of the operator; the reports of the run replace them. */
    @GetOrPostMapping("/form/importLogDownload")
    public void refuseSessionLog(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.authorize(request);
        web.json(response, 410, Map.of("ok", false, "code", "IMPORT_LEGACY_LOG_LINK_EXPIRED", "message",
                "This temporary import-log link has expired. Open the durable run and download its protected reports."));
    }

    @PostMapping("/form/cdsImportCancel")
    public void cancel(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam(required = false) String runId) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("runId"), actor -> {
            imports.cancel(actor, runId);
            return job(actor, runId);
        });
    }

    @PostMapping("/form/cdsImportResume")
    public void resume(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam(required = false) String runId) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response, Set.of("runId"), actor -> {
            imports.resume(actor, runId);
            return job(actor, runId);
        });
    }

    @PostMapping("/form/cdsImportReview")
    public void review(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute CdsImportReviewForm form, BindingResult problems) throws IOException {
        CdsWebService.requireImportRight(user, security);
        web.answer(request, response,
                Set.of("runId", "kind", "diagnosticId", "patientKey", "unitKey", "expectedVersion", "sourceXPath",
                        "replacementValue", "reason"),
                problems, actor -> {
                    imports.resolveReview(actor, form.runId(), form.command());
                    return job(actor, form.runId());
                });
    }

    private Map<String, Object> job(LoggedInInfo actor, String runId) {
        return Map.of("ok", true, "job", web.job(imports.status(actor, runId)));
    }

    /** {@code nextCursor} is null after the last page, which a map of {@code Map.of} cannot say. */
    private static Map<String, Object> rows(Object rows, Object nextCursor, CdsImportPageForm page) {
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("ok", true);
        answer.put("rows", rows);
        answer.put("nextCursor", nextCursor);
        answer.put("pageLimit", page.limit());
        return answer;
    }
}
