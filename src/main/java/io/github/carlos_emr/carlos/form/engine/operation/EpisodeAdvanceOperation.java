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
 * {@code setsDueDate} and no {@code dueDate} it is removed. A due date whose year cannot be meant changes nothing, and the
 * clinician is told; it does not stop the save of the other answers.
 */
@Component
class EpisodeAdvanceOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.WRITE, "episode.advance@1").needs("_form", "w")
            .fixed(ValueType.TEXT, "type").fixed(ValueType.TEXTS, "states").required(ValueType.TEXT, "state")
            .optional(ValueType.TEXT, "id").detail(ValueType.DATE, "dueDate").option(ValueType.BOOLEAN, "setsDueDate").gives(ValueType.TEXT, "id").single();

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
        var due = Row.stored(EpisodeCurrentOperation.usable(input.date("dueDate")));
        boolean sets = input.flag("setsDueDate", false) && !hasUnusableDate(input);

        var id = input.text("id");
        if (id != null) {
            var episode = EpisodeCurrentOperation.open(episodes, context, type, id);
            episode.setCurrentState(state);
            var stored = Row.day(episode.getCompletionDate());
            if (sets) episode.setCompletionDate(due);
            // The database driver reads a zero date as a day of the year 1. The update would write that day into the chart.
            else if (stored != null && stored.getYear() <= 1) episode.setCompletionDate(null);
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
        episode.setCompletionDate(due);
        episode.setCreateDateTime(new Date());
        episodes.persist(episode);
        return List.of(new Row().text("id", episode.getId().toString()).map());
    }

    private static boolean hasUnusableDate(Input input) {
        return input.date("dueDate") != null && EpisodeCurrentOperation.usable(input.date("dueDate")) == null;
    }

    @Override
    OperationResult.Remark remark(Input input, List<Map<String, Object>> rows) {
        boolean stores = input.text("id") == null || input.flag("setsDueDate", false);
        return stores && hasUnusableDate(input) ? new OperationResult.Remark("dueDateUnusable", input.date("dueDate")) : null;
    }
}
