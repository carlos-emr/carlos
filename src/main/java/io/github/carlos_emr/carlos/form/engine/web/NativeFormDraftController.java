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

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

/** {@code form/nativeDraft}: keeps or discards the unsaved work of this user. A draft is not a save and is not audited as one. */
@Controller
public class NativeFormDraftController {
    private static final Set<String> FIELDS = Set.of("token", "action", "automatic", "page", "set", "rows");

    private final FormLifecycle forms;
    private final FormAudit audit;

    public NativeFormDraftController(FormLifecycle forms, FormAudit audit) {
        this.forms = forms;
        this.audit = audit;
    }

    @PostMapping("/form/nativeDraft")
    @RequiresSignIn("checks the right of the form for the patient; a refusal is answered with JSON")
    public void nativeDraft(HttpServletRequest request, HttpServletResponse response) throws IOException {
        NativeFormResponse.send(request, response, audit, this::draft);
    }

    private void draft(NativeFormResponse.Call call) throws FormRefusal, RequestRefused, IOException {
        JsonBody body = JsonBody.read(call.request(), FIELDS);
        String token = body.token();
        AnswerPatch patch = switch (body.requiredText("action", 16)) {
            case "keep" -> AnswerCodec.patch(body.object("set"), body.object("rows"));
            case "discard" -> body.flag("automatic") ? AnswerPatch.NONE : null;
            default -> throw new RequestRefused("The field action is not valid.");
        };
        call.requireEditor(forms, token);
        boolean hasDraft = forms.draft(call.user(), call.session(), token, patch);
        ObjectNode reply = JsonNodeFactory.instance.objectNode();
        reply.put("hasDraft", hasDraft);
        reply.put("saved", patch == null || patch.isEmpty() ? null : LocalDateTime.now(ZoneId.systemDefault()).truncatedTo(ChronoUnit.SECONDS).toString());
        JsonReply.send(call.response(), reply);
    }
}
