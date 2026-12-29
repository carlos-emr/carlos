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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService;
import java.util.Map;
import java.util.Set;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Authorized metadata observation remains available when export admission is disabled. */
@PageController
public class CdsExportStatusController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final transient CdsExportWebService web;
    private final transient CdsExportService exports;

    public CdsExportStatusController(
            CdsExportWebService web,
            CdsExportService exports,
            SecurityInfoManager securityInfoManager) {
        this.web = web;
        this.exports = exports;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/form/cdsExportStatus", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", status = 400)
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute CdsExportStatusForm form, BindingResult problems, PageMessages messages) throws Exception {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return INPUT;
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        try {
            var actor = web.authorize(request, securityInfoManager);
            web.parameters(
                    request,
                    Set.of("runId", "submissionKey", "after", "limit", "autoRefresh"),
                    false);
            String background = request.getParameter("autoRefresh");
            if (background != null && !Set.of("true", "false").contains(background)) {
                throw new IllegalArgumentException("CDS_EXPORT_PARAMETERS_INVALID");
            }
            if (form.getRunId() != null || form.getSubmissionKey() != null) {
                if (form.getRunId() != null && form.getSubmissionKey() != null
                        || form.getAfter() != null
                        || request.getParameterMap().containsKey("limit")) {
                    throw new IllegalArgumentException("CDS_EXPORT_PARAMETERS_INVALID");
                }
                var job =
                        form.getRunId() != null
                                ? exports.observe(actor, form.getRunId())
                                : exports.submission(actor, form.getSubmissionKey());
                web.json(response, 200, Map.of("ok", true, "job", web.job(job)));
            } else {
                if (form.getLimit() < 1 || form.getLimit() > 100)
                    throw new IllegalArgumentException("CDS_EXPORT_PARAMETERS_INVALID");
                var jobs = exports.history(actor, form.getAfter(), form.getLimit());
                web.json(
                        response,
                        200,
                        Map.of(
                                "ok",
                                true,
                                "jobs",
                                jobs.stream().map(web::job).toList(),
                                "nextAfter",
                                jobs.isEmpty() ? "" : jobs.getLast().id(),
                                "mayHaveMore",
                                jobs.size() == form.getLimit()));
            }
        } catch (Exception failure) {
            web.failure(response, failure);
        }
        return NONE;
    }
}
