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
import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.QuestionnaireResponseComposer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** An authorized saved record as a FHIR R4 QuestionnaireResponse. */
@Controller
public class NativeFormExportController {
    private final FormLifecycle forms;
    private final FormAudit audit;

    public NativeFormExportController(FormLifecycle forms, FormAudit audit) {
        this.forms = forms;
        this.audit = audit;
    }

    @GetMapping("/form/nativeExport")
    @RequiresSignIn("checks the right of the form for the patient and answers refusals with JSON")
    public void nativeExport(HttpServletRequest request, HttpServletResponse response) throws IOException {
        NativeFormResponse.send(request, response, audit,
                (user, session, address) -> export(user, address.requirePatientAndForm(), response));
    }

    private void export(LoggedInInfo user, FormAddress address, HttpServletResponse response)
            throws FormRefusal, RequestRefused, IOException {
        if (!address.namesRecord()) throw new RequestRefused("The address does not name a saved record.");
        ExportedForm exported = forms.export(user, address.form(), address.patient(), Integer.parseInt(address.record()), address.source());
        byte[] document = QuestionnaireResponseComposer.json(exported).getBytes(StandardCharsets.UTF_8);
        audit.write(user, FormAudit.Event.EXPORTED, address, null);
        JsonReply.noStore(response);
        response.setContentType("application/fhir+json;charset=UTF-8");
        response.setContentLength(document.length);
        // The number of the record, never of the patient: file names end up in download lists and mail.
        response.setHeader("Content-Disposition", "attachment; filename=\"" + address.form() + "-" + address.record() + ".json\"");
        response.getOutputStream().write(document);
    }
}
