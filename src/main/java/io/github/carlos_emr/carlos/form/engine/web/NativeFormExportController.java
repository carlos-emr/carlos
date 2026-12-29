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
import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.web.bind.annotation.GetMapping;

/** {@code form/nativeExport}: one saved record as a FHIR R4 QuestionnaireResponse. It only reads. */
@PageController
public class NativeFormExportController extends FormRouteController {
    private final transient FormLifecycle forms;

    public NativeFormExportController(FormLifecycle forms, FormAudit audit) {
        super(audit);
        this.forms = forms;
    }

    @Override
    void answer(Call call, HttpServletResponse response) throws FormRefusal, RequestRefused, IOException {
        FormAddress address = call.address().requirePatientAndForm();
        if (!address.namesRecord()) throw new RequestRefused("The address does not name a saved record.");
        ExportedForm exported = forms.export(call.user(), address.form(), address.patient(), Integer.parseInt(address.record()), address.source());
        byte[] document = QuestionnaireResponseComposer.json(exported).getBytes(StandardCharsets.UTF_8);
        audit.write(call.user(), FormAudit.Event.EXPORTED, address, null);
        JsonReply.noStore(response);
        response.setContentType("application/fhir+json;charset=UTF-8");
        response.setContentLength(document.length);
        // The number of the record, never of the patient: file names end up in download lists and mail.
        response.setHeader("Content-Disposition", "attachment; filename=\"" + address.form() + "-" + address.record() + ".json\"");
        response.getOutputStream().write(document);
    }

    @GetMapping("/form/nativeExport")
    @RequiresSignIn("checks the right of the form for the patient; a refusal is answered with JSON")
    public String nativeExport(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return execute(request, response);
    }
}
