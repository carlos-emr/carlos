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
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

/** {@code form/nativeInvoke}: runs one operation that the behaviour file of the open form names. */
@Controller
public class NativeFormInvokeController {
    private static final String OPERATION = "operation";
    private static final Set<String> FIELDS = Set.of("token", "receipt", OPERATION, "input");

    private final FormLifecycle forms;
    private final FormAudit audit;

    public NativeFormInvokeController(FormLifecycle forms, FormAudit audit) {
        this.forms = forms;
        this.audit = audit;
    }

    @PostMapping("/form/nativeInvoke")
    @RequiresSignIn("checks the right of the form for the patient; a refusal is answered with JSON")
    public void nativeInvoke(HttpServletRequest request, HttpServletResponse response) throws IOException {
        NativeFormResponse.send(request, response, audit, this::invoke);
    }

    private void invoke(NativeFormResponse.Call call) throws FormRefusal, RequestRefused, IOException {
        JsonBody body = JsonBody.read(call.request(), FIELDS);
        String token = body.token();
        String operation = body.requiredText(OPERATION, 128);
        Map<String, Object> input = AnswerCodec.arguments(body.object("input"));
        String receipt = body.receipt();
        call.requireEditor(forms, token);
        FormLifecycle.Invoked invoked = forms.invoke(call.user(), call.session(), token, operation, input, receipt);
        OperationResult result = invoked.result();
        if (result.state() == OperationResult.State.DENIED) audit.write(call.user(), FormAudit.Event.REFUSED, call.address(), OPERATION);
        JsonReply.send(call.response(), FormPageAssembler.result(result).put("renewed", invoked.isRenewed()));
    }
}
