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

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;

/**
 * What the routes for the script of a form page have in common. A request with another method is refused before anything
 * is read. Every refusal is JSON, so a script never receives an HTML page from here and a failed request is never
 * mistaken for a finished one.
 */
public abstract class FormRouteController extends PageSupport {
    final transient FormAudit audit;

    FormRouteController(FormAudit audit) {
        this.audit = audit;
    }

    /** One accepted request. The address only names what the browser believes to be open. */
    record Call(HttpServletRequest request, LoggedInInfo user, HttpSession session, FormAddress address) { }

    /** Sends the complete answer, or throws before the first byte. */
    abstract void answer(Call call, HttpServletResponse response) throws FormRefusal, RequestRefused, IOException;

    public final String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        NativeFormResponse.send(request, response, audit,
                (user, session, address) -> answer(new Call(request, user, session, address), response));
        return NONE;
    }

    /** Token of the editor that a request is about. An action reads its whole request, then calls {@link #requireSame}, and only then changes something. */
    static String token(JsonBody body) throws RequestRefused {
        return body.requiredText("token", 200);
    }

    /** The log names the form and patient of the address, so they have to be those of the editor. */
    static void requireSame(FormLifecycle forms, Call call, String token) throws FormRefusal {
        forms.requireSame(call.user(), call.session(), token, call.address().form(), call.address().patient());
    }
}
