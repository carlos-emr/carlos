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
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * {@code form/nativeWindow}: tells whether the page of an editor is still open. An open page says so from time to time, and
 * a page that is left says it with a beacon. It changes nothing in the chart. A refusal tells an open page that its editor
 * is gone, before more is typed into it.
 */
@Controller
public class NativeFormWindowController {
    private static final Set<String> FIELDS = Set.of("token", "open");

    private final FormLifecycle forms;
    private final FormAudit audit;

    public NativeFormWindowController(FormLifecycle forms, FormAudit audit) {
        this.forms = forms;
        this.audit = audit;
    }

    @PostMapping("/form/nativeWindow")
    @RequiresSignIn("checks the right of the form for the patient; a refusal is answered with JSON")
    public void nativeWindow(HttpServletRequest request, HttpServletResponse response) throws IOException {
        NativeFormResponse.send(request, response, audit, this::window);
    }

    private void window(NativeFormResponse.Call call) throws FormRefusal, RequestRefused, IOException {
        JsonBody body = JsonBody.read(call.request(), FIELDS);
        boolean open = body.requiredFlag("open");
        String token = body.token();
        call.requireEditor(forms, token);
        forms.window(call.user(), call.session(), token, open);
        JsonReply.send(call.response(), JsonNodeFactory.instance.objectNode().put("open", open));
    }
}
