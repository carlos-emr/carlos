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
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportJobDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The runs of the CDS export: the state of one, the list of all, its diagnostic report, and the requests
 * to stop a run or to go on with it.
 *
 * <p>Each address names the parameters it accepts ({@link CdsExportWebService#answer}) and checks both
 * rights itself, so that the page can read a refusal as JSON.</p>
 *
 * @since 2026-11-10
 */
@Controller
@RequiresSignIn("answers a missing _demographic or _cds_export right with JSON")
public class CdsExportRunController {
    private final CdsExportWebService web;
    private final CdsExportService exports;
    private final SecurityInfoManager security;

    public CdsExportRunController(CdsExportWebService web, CdsExportService exports, SecurityInfoManager security) {
        this.web = web;
        this.exports = exports;
        this.security = security;
    }

    /** The run is named by its own number, or by the key of its submission when the answer to that was lost. */
    @GetMapping("/form/cdsExportStatus")
    public void showStatus(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String runId, @RequestParam(required = false) String submissionKey)
            throws IOException {
        web.answer(request, response, security, Set.of("runId", "submissionKey", CdsExportWebService.BACKGROUND), actor -> {
            if ((runId == null) == (submissionKey == null)) {
                throw new IllegalArgumentException("CDS_EXPORT_PARAMETERS_INVALID");
            }
            return job(runId != null ? exports.observe(actor, runId) : exports.submission(actor, submissionKey));
        });
    }

    @GetMapping("/form/cdsExportHistory")
    public void listHistory(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute CdsExportHistoryForm page, BindingResult problems) throws IOException {
        web.answer(request, response, security, Set.of("after", "limit"), problems, actor -> {
            page.requireBounds();
            var jobs = exports.history(actor, page.after(), page.limit());
            return Map.of("ok", true, "jobs", jobs.stream().map(web::job).toList(),
                    "nextAfter", jobs.isEmpty() ? "" : jobs.getLast().id(), "mayHaveMore", jobs.size() == page.limit());
        });
    }

    @PostMapping("/form/cdsExportCancel")
    public void cancel(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute CdsExportControlForm form, BindingResult problems) throws IOException {
        web.answer(request, response, security, Set.of("runId", "expectedRevision"), problems, actor ->
                job(exports.cancel(actor, form.runId(), form.observedRevision())));
    }

    @PostMapping("/form/cdsExportResume")
    public void resume(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute CdsExportControlForm form, BindingResult problems) throws IOException {
        web.answer(request, response, security, Set.of("runId", "expectedRevision"), problems, actor ->
                job(exports.resume(actor, form.runId(), form.observedRevision())));
    }

    /** The page opens the report in a window of its own, so a refusal is a page there. */
    @PostMapping("/form/cdsExportReport")
    public void downloadReport(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String runId) throws IOException {
        try {
            var actor = web.authorize(request, security);
            web.parameters(request, Set.of("runId"), false);
            var report = exports.report(actor, runId);
            response.setHeader("Content-Disposition", "attachment; filename=\"cds-export-diagnostic.json\"");
            web.json(response, 200, Map.of("ok", true, "report", report));
        } catch (Exception failed) {
            web.navigationFailure(request, response, failed);
        }
    }

    private Map<String, Object> job(CdsExportJobDto job) {
        return Map.of("ok", true, "job", web.job(job));
    }
}
