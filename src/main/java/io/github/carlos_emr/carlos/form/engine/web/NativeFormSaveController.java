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
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveRequest;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;

import org.springframework.web.bind.annotation.PostMapping;

/** {@code form/nativeSave}: appends one revision with the changes of an open editor. Also used for timed saves. */
@PageController
public class NativeFormSaveController extends FormRouteController {
    private static final Set<String> FIELDS = Set.of("token", "receipt", "submission", "page", "set", "rows", "accepted", "refresh", "timed", "keepDraft");

    private final transient FormLifecycle forms;

    public NativeFormSaveController(FormLifecycle forms, FormAudit audit) {
        super(audit);
        this.forms = forms;
    }

    @Override
    void answer(Call call, HttpServletResponse response) throws FormRefusal, RequestRefused, IOException {
        JsonBody body = JsonBody.read(call.request(), FIELDS);
        AnswerPatch patch = AnswerCodec.patch(body.object("set"), body.object("rows"));
        var request = new SaveRequest(token(body), receipt(body), body.requiredText("submission", 128), body.text("page", 128), patch,
                body.names("accepted", 5_000), body.names("refresh", 200), body.flag("timed"), body.flag("keepDraft"));
        requireSame(forms, call, request.token());
        SaveOutcome saved = forms.save(call.user(), call.session(), request);
        StoredRecord record = saved.record();
        audit.write(call.user(), saved.replayed() ? FormAudit.Event.REPLAYED : FormAudit.Event.SAVED, call.address().form(), record.ref().source(),
                Integer.toString(record.ref().id()), record.demographicNo(), body.flag("timed") ? "timed" : null);

        ObjectNode reply = JsonNodeFactory.instance.objectNode();
        reply.set("record", FormPageAssembler.record(record, body.text("page", 128)));
        reply.put("token", saved.token()).put("then", saved.then());
        ArrayNode effects = reply.putArray("effects");
        saved.effects().forEach(effect -> {
            ObjectNode node = effects.addObject().put("id", effect.id()).put("state", effect.state()).put("message", effect.text());
            if (!"waiting".equals(effect.state())) return;
            effect.on().stream().sorted().forEach(node.putArray("on")::add);
            effect.items().forEach(node.putArray("items")::add);
        });
        reply.set("waiting", FormPageAssembler.texts(saved.waiting()));
        reply.set("notices", FormPageAssembler.notices(saved.notices()));
        ObjectNode keys = reply.putObject("rowKeys");
        saved.rowKeys().forEach((group, list) -> list.forEach(keys.putArray(group)::add));
        reply.set("assigned", AnswerCodec.values(saved.assigned()));
        reply.set("stored", AnswerCodec.answers(saved.stored()));
        ArrayNode untouched = reply.putArray("untouched");
        saved.untouched().forEach(place -> untouched.addObject().put("item", place.item()).put("row", place.row()));
        reply.set("outdated", FormPageAssembler.outdated(saved.outdated()));
        ObjectNode results = reply.putObject("results");
        saved.results().forEach((name, result) -> results.set(name, FormPageAssembler.result(result)));
        reply.put("hasDraft", saved.hasDraft());
        reply.set("urls", FormPageAssembler.urls(saved.plan(), record, record.demographicNo(), call.request().getContextPath()));
        reply.set("links", FormPageAssembler.links(saved.plan(), saved.links(), call.request().getContextPath()));
        JsonReply.send(response, reply);
    }

    /** The browser may repeat a receipt after a lost answer, so it has to be the same well-formed value each time. */
    static String receipt(JsonBody body) throws RequestRefused {
        String receipt = body.requiredText("receipt", 36);
        try {
            if (UUID.fromString(receipt).toString().equals(receipt)) return receipt;
        } catch (IllegalArgumentException malformed) {
            // Refused below.
        }
        throw new RequestRefused("The field receipt is not valid.");
    }

    @PostMapping("/form/nativeSave")
    @RequiresSignIn("checks the right of the form for the patient; a refusal is answered with JSON")
    public String nativeSave(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return execute(request, response);
    }
}
