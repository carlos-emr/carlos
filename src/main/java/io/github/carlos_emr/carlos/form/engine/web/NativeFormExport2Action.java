/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenRequest;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** {@code form/nativeExport}: one saved record as a FHIR R4 QuestionnaireResponse. It only reads. */
public class NativeFormExport2Action extends FormRouteAction {
    private final transient FormLifecycle forms;
    private final transient FormCatalog catalog;

    public NativeFormExport2Action(FormLifecycle forms, FormAudit audit, FormCatalog catalog) {
        super(audit, false);
        this.forms = forms;
        this.catalog = catalog;
    }

    @Override
    protected void answer(Call call, HttpServletResponse response) throws FormRefusal, RequestRefused, IOException {
        FormAddress address = call.address().requirePatientAndForm();
        if (!address.namesRecord()) throw new RequestRefused("The address does not name a saved record.");
        OpenedForm opened = forms.open(call.user(), call.session(), new OpenRequest(address.form(), address.patient(), address.record(),
                address.source(), null, null, null, Map.of(), true));
        byte[] document = QuestionnaireResponseComposer.json(opened.plan(), alternate(opened.plan()), opened.record(), opened.zone())
                .getBytes(StandardCharsets.UTF_8);
        audit.write(call.user(), FormAudit.Event.EXPORTED, address, null);
        JsonReply.noStore(response);
        response.setContentType("application/fhir+json;charset=UTF-8");
        response.setContentLength(document.length);
        // The number of the record, never of the patient: file names end up in download lists and mail.
        response.setHeader("Content-Disposition", "attachment; filename=\"" + address.form() + "-" + address.record() + ".json\"");
        response.getOutputStream().write(document);
    }

    /**
     * An alternate has the id of its form, so its own name is found in the primary definition of the same release. A
     * document that names the wrong Questionnaire would be worse than none.
     */
    private String alternate(FormPlan plan) {
        FormPlan primary = catalog.release(plan.manifest()).orElseThrow(() -> new IllegalStateException("The release is no longer installed"));
        if (primary == plan) return null;
        return primary.alternates().entrySet().stream().filter(entry -> entry.getValue() == plan).map(Map.Entry::getKey).findFirst()
                .orElseThrow(() -> new IllegalStateException("The release was replaced during the export"));
    }
}
