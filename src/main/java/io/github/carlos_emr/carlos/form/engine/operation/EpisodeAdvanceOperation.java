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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Opens an episode, or brings the open one with {@code id} to another state. State {@code C} closes it for good. The due
 * date of an open episode is only replaced when {@code setsDueDate} says so, because other screens change it too. With
 * {@code setsDueDate} and without {@code dueDate} in the package it is removed.
 */
@Component
class EpisodeAdvanceOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.WRITE, "episode.advance@1").needs("_form", "w")
            .fixed(ValueType.TEXT, "type").fixed(ValueType.TEXTS, "states").required(ValueType.TEXT, "state")
            .optional(ValueType.TEXT, "id").optional(ValueType.DATE, "dueDate").option(ValueType.BOOLEAN, "setsDueDate").gives(ValueType.TEXT, "id").single();

    private final WorkFlowDao episodes;

    EpisodeAdvanceOperation(SecurityInfoManager security, WorkFlowDao episodes) {
        super(CONTRACT, security);
        this.episodes = episodes;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var type = input.text("type");
        var state = input.text("state");
        if (!input.texts("states").contains(state)) throw new OperationFailure("The episode cannot be brought to this state.");
        var due = input.date("dueDate");
        if (due != null && (due.getYear() < 1900 || due.getYear() > 9999)) throw new OperationFailure("The due date of the episode is not valid.");

        var id = input.text("id");
        if (id != null) {
            var episode = EpisodeCurrentOperation.find(episodes, context, type, id);
            if (EpisodeCurrentOperation.CLOSED.equals(episode.getCurrentState())) throw new OperationFailure("This episode was closed. Reload the form.");
            episode.setCurrentState(state);
            if (input.flag("setsDueDate", false)) episode.setCompletionDate(Row.stored(due));
            episodes.merge(episode);
            return List.of(new Row().text("id", id).map());
        }
        var patient = Integer.toString(context.demographicNo());
        if (!episodes.findActiveByWorkflowTypeAndDemographicNo(type, patient).isEmpty()) {
            throw new OperationFailure("An episode of this kind was opened after this form. Reload the form.");
        }
        var episode = new WorkFlow();
        episode.setWorkflowType(type);
        episode.setProviderNo(context.user().getLoggedInProviderNo());
        episode.setDemographicNo(patient);
        episode.setCurrentState(state);
        episode.setCompletionDate(Row.stored(due));
        episode.setCreateDateTime(new Date());
        episodes.persist(episode);
        return List.of(new Row().text("id", episode.getId().toString()).map());
    }
}
