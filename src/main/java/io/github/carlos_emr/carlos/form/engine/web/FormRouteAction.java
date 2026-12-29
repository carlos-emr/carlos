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

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * What the routes for the script of a form page have in common. A request with another method is refused before anything
 * is read. Every refusal is JSON, so a script never receives an HTML page from here and a failed request is never
 * mistaken for a finished one. The class is public because Struts calls {@link #execute()} by reflection.
 */
public abstract class FormRouteAction extends ActionSupport {
    private static final Logger LOGGER = MiscUtils.getLogger();

    final transient FormAudit audit;
    private final boolean writes;

    /** @param writes the route takes POST only; otherwise GET and HEAD */
    FormRouteAction(FormAudit audit, boolean writes) {
        this.audit = audit;
        this.writes = writes;
    }

    /** One accepted request. The address only names what the browser believes to be open. */
    record Call(HttpServletRequest request, LoggedInInfo user, HttpSession session, FormAddress address) { }

    /** Sends the complete answer, or throws before the first byte. */
    abstract void answer(Call call, HttpServletResponse response) throws FormRefusal, RequestRefused, IOException;

    @Override
    public final String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        if (writes ? !"POST".equals(request.getMethod()) : !reads(request)) {
            JsonReply.allowOnly(response, writes ? "POST" : "GET, HEAD");
            return NONE;
        }
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        HttpSession session = request.getSession(false);
        if (user == null || session == null) {
            JsonReply.deny(response);
            return NONE;
        }
        FormAddress address = FormAddress.NONE;
        try {
            address = FormAddress.of(request);
            answer(new Call(request, user, session, address), response);
        } catch (RequestRefused refusal) {
            audit.write(user, FormAudit.Event.REFUSED, address, "invalid");
            JsonReply.refuse(response, refusal);
        } catch (FormRefusal refusal) {
            audit.write(user, FormAudit.Event.of(refusal), address, FormAudit.detail(refusal));
            JsonReply.refuse(response, refusal);
        } catch (SecurityException denied) {
            audit.write(user, FormAudit.Event.REFUSED, address, "denied");
            JsonReply.deny(response);
        } catch (RuntimeException failure) {
            LOGGER.error("Form request failed ({})", LogSafe.exceptionTrace(failure));
            if (response.isCommitted()) throw failure;
            response.resetBuffer();
            JsonReply.fail(response);
        }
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

    static boolean reads(HttpServletRequest request) {
        return "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
    }

    static ArrayNode notices(List<OpenedForm.Notice> notices) {
        return notices(notices, "");
    }

    static ArrayNode notices(List<OpenedForm.Notice> notices, String context) {
        ArrayNode list = JsonNodeFactory.instance.arrayNode();
        notices.forEach(notice -> list.addObject()
                .put("severity", notice.severity())
                .put("text", notice.text())
                .put("url", notice.url() == null ? null : FormPageAssembler.address(notice.url(), context)));
        return list;
    }
}
