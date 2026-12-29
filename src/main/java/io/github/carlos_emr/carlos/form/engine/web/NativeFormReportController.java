/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ReportCommand;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * {@code form/nativeReport}: the PDF of a saved record or, where the report allows it, of the unsaved answers of an open
 * editor. It never saves. The document is complete before the first byte is sent, so a failed print is an error message
 * and not half a page.
 */
@PageController
public class NativeFormReportController extends FormRouteController {
    private static final Set<String> FIELDS = Set.of("token", "record", "report", "selection", "set", "rows", "refresh", "printCorrection");
    /** Several selections stand in one text, separated by commas. A report has at most 64, with names of at most 128 characters. */
    private static final int SELECTION = 64 * 129;
    private static final byte[] PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final transient FormLifecycle forms;
    private final transient FormCatalog catalog;

    public NativeFormReportController(FormLifecycle forms, FormAudit audit, FormCatalog catalog) {
        super(audit);
        this.forms = forms;
        this.catalog = catalog;
    }

    @Override
    void answer(Call call, HttpServletResponse response) throws FormRefusal, RequestRefused, IOException {
        JsonBody body = JsonBody.read(call.request(), FIELDS);
        FormAddress address = call.address().requirePatientAndForm();
        String token = body.text("token", 200);
        String record = body.text("record", 10);
        if ((token == null) == (record == null)) throw new RequestRefused("Name either a saved record or an open editor.");
        if (record != null && !record.matches("[1-9][0-9]{0,9}")) throw new RequestRefused("The field record is not valid.");
        AnswerPatch patch = token == null ? null : AnswerCodec.patch(body.object("set"), body.object("rows"));
        List<String> refresh = List.copyOf(body.names("refresh", 200));
        if (token == null && !(body.object("set").isEmpty() && body.object("rows").isEmpty() && refresh.isEmpty())) {
            throw new RequestRefused("A saved record is printed as it is stored.");
        }
        String correction = body.text("printCorrection", 64);
        if (correction != null && (token != null || !correction.matches("[0-9a-f]{64}"))) {
            throw new RequestRefused("A corrected copy needs a saved record and an approved report manifest.");
        }
        String report = body.requiredText("report", 128);
        if (token != null) requireSame(forms, call, token);
        byte[] document = forms.report(call.user(), call.session(), new ReportCommand(address.form(), address.patient(), record, address.source(),
                token, patch, refresh, report, body.text("selection", SELECTION), correction));
        if (document == null || document.length < PDF.length || !Arrays.equals(document, 0, PDF.length, PDF, 0, PDF.length)) {
            throw new IllegalStateException("The report is not a PDF document");
        }
        FormAudit.Event event = token == null ? FormAudit.Event.PRINTED : FormAudit.Event.PRINTED_UNSAVED;
        audit.write(call.user(), correction == null ? event : FormAudit.Event.PRINTED_CORRECTION, address.form(), address.source(), record,
                address.patient(), correction == null ? report : report + " manifest=" + correction);
        JsonReply.noStore(response);
        response.setContentType("application/pdf");
        response.setContentLength(document.length);
        response.setHeader("Content-Disposition", "inline; filename=\"" + file(address.form(), report) + (correction == null ? "" : "-corrected") + ".pdf\"");
        response.getOutputStream().write(document);
    }

    /** File name that the package gives the report. The specification allows only letters, digits, {@code _} and {@code -} in it. */
    private String file(String form, String report) {
        return catalog.active(form).map(FormPlan::reports).map(reports -> reports.reports().get(report)).map(Reports.Report::file)
                .filter(name -> name != null && name.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,80}")).orElse("form");
    }

    @PostMapping("/form/nativeReport")
    @RequiresSignIn("checks the right of the form for the patient; a refusal is answered with JSON")
    public String nativeReport(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return execute(request, response);
    }
}
