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
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.RehabAdapter;
import io.github.carlos_emr.carlos.form.structured.service.RehabSnapshot;
import io.github.carlos_emr.carlos.form.structured.viewmodel.NativeFormPage;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;

/** Project only fields authorized by the typed adapter. Never expose storage or package inventories. */
public final class NativeFormPageAssembler {
    private static final String OBSERVATIONS = "observations";
    private static final String INITIAL_FOCUS = "initialFocus";
    private static final String CURRENCY_FIELDS = "currencyFields";

    private static final ObjectMapper JSON = new ObjectMapper();

    static Map<String, Object> projectContext(Opening source, Map<String, Object> links, String editor) {
        var context = new HashMap<String, Object>(source.context());
        context.putAll(links);
        if (editor.isEmpty() || source.readOnly()) {
            // Read-only chart or historical views display only the recorded answers.
            context.remove("labSuggestions");
            context.remove("labWarning");
            context.remove("initialAnswers");
            context.remove("consultationUrl");
        }
        return context;
    }

    public NativeFormPage assemble(Definition definition, RehabSnapshot source, String editor, Locale locale)
            throws IOException {
        return assemble(definition, RehabAdapter.opening(source), source.patient(), source.source(),
                editor, locale, Map.of());
    }

    public NativeFormPage assemble(Definition d, Opening source, int patient, int version, String editor,
                                   Locale locale, Map<String, Object> links) throws IOException {
        var readable = new HashSet<String>();
        d.bindings().fields().forEach(field -> readable.add(field.key()));
        var model = new StructuredFormViewModelAssembler().assemble(d.bindings(), source.values(), readable,
                source.extensionKeys());
        var issues = new HashMap<String, String>();
        if (version > 0) issues.putAll(model.issues());
        issues.putAll(source.issues());
        var labels = new NativeFormLabels(locale);
        var display = (ObjectNode) JSON.readTree(d.json());
        var presentation = d.asset("assets/presentation.json");
        labels.localize(display, presentation);
        var context = projectContext(source, links, editor);
        includeWorkflow(d, source, editor, context);
        context.putAll(NativeScreenSpecification.project(d.asset("assets/screen.json"), display));
        context.put("studyID", source.studyId());
        context.put("labels", labels.buttons(presentation));
        context.put("layout", NativeFormLabels.layout(presentation));
        var scoring = d.asset("assets/scoring.json");
        if (scoring != null) context.put("scoring", scoring);
        var rules = d.asset("assets/rules.json");
        if (rules == null) context.put("completionActions", d.completionActions());
        else context.put("rules", rules);
        context.put("sparse", d.adapter().sparse());
        var images = images(d, context);
        var payload = Map.of("definition", display, "context", context, "images", images,
                "banner", d.assets().getOrDefault("assets/banner.png", ""), "record", model.record(),
                "readOnly", editor.isEmpty(), "issues", issues);
        String data = JSON.writeValueAsString(payload).replace("<", "\\u003c").replace(">", "\\u003e")
                .replace("&", "\\u0026").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
        return new NativeFormPage(display.required("title").textValue(), labels.language(),
                d.formClass(), d.view() + ".jsp", patient, version, source.created(), source.studyId(), editor, data);
    }

    private static void includeWorkflow(Definition d, Opening source, String editor, Map<String, Object> context) {
        var workflow = d.asset("assets/workflow.json");
        if (workflow != null && workflow.has(OBSERVATIONS) && "native-row".equals(d.family())) {
            context.put(OBSERVATIONS, workflow.path(OBSERVATIONS));
        }
        if (workflow != null && "native-row".equals(d.family()) && !editor.isEmpty() && !source.readOnly()) {
            if (workflow.has(INITIAL_FOCUS)) context.put(INITIAL_FOCUS, workflow.path(INITIAL_FOCUS).textValue());
            if (workflow.has(CURRENCY_FIELDS)) {
                context.put(CURRENCY_FIELDS, workflow.path(CURRENCY_FIELDS).valueStream().map(n -> n.textValue()).toList());
            }
        }
        // The measurement API interprets date-only values in the clinic server's zone.
        if (context.containsKey("today") || context.containsKey("measurementsUrl")) {
            context.put("clinicTimeZone", java.time.ZoneId.systemDefault().getId());
        }
    }

    private static Map<String, String> images(Definition d, Map<String, Object> context) throws IOException {
        var images = new HashMap<String, String>();
        for (String key : d.bindings().imageKeys()) images.put(key, d.assets().get(key));
        var geometry = d.asset("assets/geometry.json");
        if (geometry != null) {
            context.put("geometry", geometry);
            for (var image : geometry.findValues("asset")) {
                String asset = image.textValue();
                if (!d.assets().containsKey(asset)) throw new IOException("Missing approved clinical image");
                images.put(asset, d.assets().get(asset));
            }
        }
        return images;
    }
}
