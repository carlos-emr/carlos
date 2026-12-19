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
package io.github.carlos_emr.carlos.form.structured.controller;

import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.RehabStudyForm;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.structured.assembler.NativeFormPageAssembler;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Action;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/** Adapter for the existing authenticated view and CSRF-protected formname actions. */
public final class NativeFormController {
    public static final String VIEW = "/WEB-INF/jsp/form/structured/native.jsp";
    private static final Set<String> HEADERS = Set.of("form_class", "form_link", "demographic_no", "formId",
            "formCreated", "studyID", "structuredEditor", "confirmedIncomplete", "submit");

    private NativeFormController() {}

    /** Return false only when this host route has no installed native package. */
    public static boolean open(HttpServletRequest request, HttpServletResponse response, LoggedInInfo actor,
            String view, String patient) throws IOException {
        var installed = NativeFormRegistry.resolve(view);
        if (installed.isEmpty()) return false;
        for (String key : Set.of("demographic_no", "demographicNo", "formId", "view")) {
            String[] values = request.getParameterValues(key);
            if (values != null && values.length != 1) throw new IllegalArgumentException("Ambiguous form request");
        }
        String mode = request.getParameter("view");
        if (mode != null && !Set.of("", "0", "1").contains(mode)) throw new IllegalArgumentException("Invalid view");
        String id = request.getParameter("formId");
        if (id == null || request.getParameter("ID") != null) throw new IllegalArgumentException("Missing version");
        int source = Integer.parseInt(id);
        if (source < -1) throw new IllegalArgumentException("Invalid version");
        var definition = installed.get();
        var snapshot = SpringUtils.getBean(RehabStudyFormService.class)
                .openStructured(actor, definition, Integer.parseInt(patient.trim()), Math.max(0, source));
        String editor = "1".equals(mode) ? ""
                : NativeEditors.forSession(request.getSession(false)).issue(actor, definition, snapshot);
        request.setAttribute("structuredForm", new NativeFormPageAssembler().assemble(
                definition, snapshot, editor, actor.getLocale()));
        // Both direct chart opens and post-save redisplays add this policy to the application
        // baseline. The shared head loads same-origin /csrfguard, a session-specific response.
        response.addHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                "script-src 'self'; script-src-attr 'none'");
        response.setHeader("Cache-Control", "no-store");
        return true;
    }

    /** Intercept a reviewed route before any of the legacy graph, update or print branches. */
    public static OptionalInt submit(HttpServletRequest request, LoggedInInfo actor, FrmRecord record)
            throws IOException {
        var installed = record instanceof RehabStudyForm rehab
                ? NativeFormRegistry.resolve(rehab.getType().view()) : Optional.<Definition>empty();
        if (installed.isEmpty()) {
            if (request.getParameter("structuredEditor") != null) throw new RehabSubmission.Stale();
            return OptionalInt.empty();
        }
        var definition = installed.get();
        var values = parameters(request, definition);
        int patient = Integer.parseInt(values.get("demographic_no"));
        int source = Integer.parseInt(values.get("formId"));
        if (patient <= 0 || source < 0) throw new IllegalArgumentException("Invalid identifiers");
        var editors = NativeEditors.forSession(request.getSession(false));
        String fingerprint = editors.claim(values.get("structuredEditor"), actor, definition, patient, source);
        return OptionalInt.of(SpringUtils.getBean(RehabStudyFormService.class).saveStructured(
                actor, definition, patient, source, new RehabSubmission(fingerprint, values)));
    }

    static Map<String, String> parameters(HttpServletRequest request, Definition definition) {
        if (!"POST".equals(request.getMethod())) throw new IllegalArgumentException("POST required");
        var allowed = new HashSet<>(HEADERS);
        definition.bindings().fields().forEach(field -> allowed.add(field.key()));
        var values = new HashMap<String, String>();
        request.getParameterMap().forEach((key, supplied) -> {
            // The global CSRFGuard filter verifies the token before Struts dispatch.
            if ("CSRF-TOKEN".equals(key)) return;
            if (!allowed.contains(key) || supplied.length != 1 || supplied[0] == null) {
                throw new IllegalArgumentException("Unknown or ambiguous form field");
            }
            values.put(key, supplied[0]);
        });
        if (!values.keySet().containsAll(HEADERS)
                || !definition.type().formClass().equals(values.get("form_class"))
                || !(definition.type().view() + ".jsp").equals(values.get("form_link"))) {
            throw new IllegalArgumentException("Invalid native form route");
        }
        Action action = switch (values.get("submit")) {
            case "save" -> Action.SAVE;
            case "exit" -> Action.SAVE_EXIT;
            default -> throw new IllegalArgumentException("Unsupported native form operation");
        };
        if (!definition.bindings().actions().contains(action)) throw new IllegalArgumentException("Unavailable action");
        return values;
    }

    /** Never log submitted values, exception messages, identifiers or potentially sensitive paths. */
    public static void reject(HttpServletResponse response, Exception failure) {
        int status = switch (failure) {
            case RehabSubmission.Stale _ -> HttpServletResponse.SC_CONFLICT;
            case IllegalArgumentException _ -> HttpServletResponse.SC_BAD_REQUEST;
            case IOException _ -> HttpServletResponse.SC_SERVICE_UNAVAILABLE;
            default -> HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        };
        MiscUtils.getLogger().warn("Native form request refused (HTTP {}, {})", status,
                failure.getClass().getSimpleName());
        try {
            response.sendError(status);
        } catch (IOException _) {
            MiscUtils.getLogger().error("Could not send native form error response");
        }
    }
}
