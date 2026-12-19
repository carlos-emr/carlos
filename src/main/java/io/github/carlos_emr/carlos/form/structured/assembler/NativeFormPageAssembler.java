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
package io.github.carlos_emr.carlos.form.structured.assembler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.RehabSnapshot;
import io.github.carlos_emr.carlos.form.structured.viewmodel.NativeFormPage;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel.Issue;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;

/** Project only reviewed fields and the study ID. Editor keys stay outside the renderer. */
public final class NativeFormPageAssembler {
    private static final ObjectMapper JSON = new ObjectMapper();

    public NativeFormPage assemble(Definition definition, RehabSnapshot source, String editor, Locale locale)
            throws IOException {
        var readable = new HashSet<>(source.values().columns().keySet());
        readable.addAll(source.values().flags().keySet());
        var model = new StructuredFormViewModelAssembler().assemble(definition.bindings(), source.values(), readable);
        // A blank required field in a new form is validated on submission. Only an
        // existing record can contain answers that need a historical-value warning.
        var issues = new HashMap<String, String>();
        if (source.source() > 0) issues.putAll(model.issues());
        source.nonstandard().keySet().forEach(key -> issues.put(key, Issue.UNRECOGNIZED.code()));
        var labels = new NativeFormLabels(locale);
        var display = (ObjectNode) JSON.readTree(definition.json());
        labels.localize(display);
        var payload = Map.of("definition", display,
                "context", Map.of("studyID", source.studyId(), "labels", labels.buttons(definition.bindings().id())),
                "record", model.record(),
                "readOnly", editor.isEmpty(), "issues", issues);
        // Keep JSON independent of its output context. The JSP also encodes the HTML attribute.
        String data = JSON.writeValueAsString(payload).replace("<", "\\u003c").replace(">", "\\u003e")
                .replace("&", "\\u0026").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
        return new NativeFormPage(display.required("title").textValue(), labels.language(),
                definition.type().formClass(), definition.type().view() + ".jsp",
                source.patient(), source.source(), source.created(), source.studyId(), editor, data);
    }
}
