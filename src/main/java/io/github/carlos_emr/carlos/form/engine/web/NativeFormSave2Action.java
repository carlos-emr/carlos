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

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveRequest;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** {@code form/nativeSave}: appends one revision with the changes of an open editor. Also used for timed saves. */
public class NativeFormSave2Action extends FormRouteAction {
    private static final Set<String> FIELDS = Set.of("token", "receipt", "submission", "page", "set", "rows", "accepted", "refresh", "timed");

    private final transient FormLifecycle forms;

    public NativeFormSave2Action(FormLifecycle forms, FormAudit audit) {
        super(audit, true);
        this.forms = forms;
    }

    @Override
    protected void answer(Call call, HttpServletResponse response) throws FormRefusal, RequestRefused, IOException {
        JsonBody body = JsonBody.read(call.request(), FIELDS);
        AnswerPatch patch = AnswerCodec.patch(body.object("set"), body.object("rows"));
        SaveOutcome saved = forms.save(call.user(), call.session(), new SaveRequest(body.requiredText("token", 200), receipt(body),
                body.requiredText("submission", 128), body.text("page", 128), patch, body.names("accepted", 5_000), body.names("refresh", 200),
                body.flag("timed")));
        StoredRecord record = saved.record();
        audit.write(call.user(), saved.replayed() ? FormAudit.Event.REPLAYED : FormAudit.Event.SAVED, call.address().form(), record.ref().source(),
                Integer.toString(record.ref().id()), record.demographicNo(), body.flag("timed") ? "timed" : null);

        ObjectNode reply = JsonNodeFactory.instance.objectNode();
        reply.set("record", FormPageAssembler.record(record, body.text("page", 128)));
        reply.put("token", saved.token()).put("then", saved.then());
        ArrayNode effects = reply.putArray("effects");
        saved.effects().forEach(effect -> effects.addObject().put("id", effect.id()).put("state", effect.state()));
        reply.set("notices", notices(saved.notices()));
        reply.set("keys", newKeys(patch, record.answers()));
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

    /**
     * Stable key of every row that the browser added under a temporary one. The saved revision has the rows of a changed
     * group in the order of the patch. If it ever had another number of rows, no key is reported rather than a wrong one.
     */
    static ObjectNode newKeys(AnswerPatch patch, Answers saved) {
        ObjectNode keys = JsonNodeFactory.instance.objectNode();
        patch.rows().forEach((group, sent) -> {
            List<Answers.Row> stored = saved.rows().getOrDefault(group, List.of());
            if (stored.size() != sent.size()) return;
            for (int i = 0; i < sent.size(); i++) {
                String temporary = sent.get(i).key();
                if (!temporary.equals(stored.get(i).key())) keys.withObjectProperty(group).put(temporary, stored.get(i).key());
            }
        });
        return keys;
    }
}
