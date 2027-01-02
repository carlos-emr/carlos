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
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * {@code form/nativeReport}: the PDF of a saved record or, where the report allows it, of the unsaved answers of an open
 * editor. It never saves. The document is complete before the first byte is sent, so a failed print is an error message
 * and not half a page.
 */
@Controller
public class NativeFormReportController {
    private static final Set<String> FIELDS = Set.of("token", "record", "report", "selection", "set", "rows", "refresh", "printCorrection");
    /** Several selections stand in one text, separated by commas. A report has at most 64, with names of at most 128 characters. */
    private static final int SELECTION = 64 * 129;
    private static final String PDF = "%PDF-";

    private final FormLifecycle forms;
    private final FormAudit audit;
    private final FormCatalog catalog;

    public NativeFormReportController(FormLifecycle forms, FormAudit audit, FormCatalog catalog) {
        this.forms = forms;
        this.audit = audit;
        this.catalog = catalog;
    }

    @PostMapping("/form/nativeReport")
    @RequiresSignIn("checks the right of the form for the patient; a refusal is answered with JSON")
    public void nativeReport(HttpServletRequest request, HttpServletResponse response) throws IOException {
        NativeFormResponse.send(request, response, audit, this::report);
    }

    private void report(NativeFormResponse.Call call) throws FormRefusal, RequestRefused, IOException {
        JsonBody body = JsonBody.read(call.request(), FIELDS);
        ReportCommand command = command(body, call.address().requirePatientAndForm());
        if (command.token() != null) call.requireEditor(forms, command.token());
        byte[] document = forms.report(call.user(), call.session(), command);
        if (document == null || !new String(document, 0, Math.min(document.length, PDF.length()), StandardCharsets.ISO_8859_1).equals(PDF)) {
            throw new IllegalStateException("The report is not a PDF document");
        }
        String correction = command.printCorrection();
        FormAudit.Event event = command.token() == null ? FormAudit.Event.PRINTED : FormAudit.Event.PRINTED_UNSAVED;
        audit.write(call.user(), correction == null ? event : FormAudit.Event.PRINTED_CORRECTION, command.formId(), command.source(), command.record(),
                command.demographicNo(), correction == null ? command.report() : command.report() + " manifest=" + correction);
        HttpServletResponse response = call.response();
        JsonReply.noStore(response);
        response.setContentType("application/pdf");
        response.setContentLength(document.length);
        response.setHeader("Content-Disposition", "inline; filename=\"" + file(command.formId(), command.report()) + (correction == null ? "" : "-corrected") + ".pdf\"");
        response.getOutputStream().write(document);
    }

    /** What is to be printed. A request that could mean two things is refused. */
    private static ReportCommand command(JsonBody body, FormAddress address) throws RequestRefused {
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
        return new ReportCommand(address.form(), address.patient(), record, address.source(), token, patch, refresh,
                body.requiredText("report", 128), body.text("selection", SELECTION), correction);
    }

    /** File name that the package gives the report. The specification allows only letters, digits, {@code _} and {@code -} in it. */
    private String file(String form, String report) {
        return catalog.active(form).map(FormPlan::reports).map(reports -> reports.reports().get(report)).map(Reports.Report::file)
                .filter(name -> name != null && name.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,80}")).orElse("form");
    }
}
