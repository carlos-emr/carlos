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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * The open episode of a type, such as a pregnancy or a rehabilitation programme, or the one that a saved record belongs
 * to, also when it has ended. No row means that there is none. A day before 1900 is a zero date or a slip of the pen and
 * counts as missing, so that nothing is calculated from it.
 */
@Component
class EpisodeCurrentOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "episode.current@1").needs("_form", "r").fixed(ValueType.TEXT, "type").optional(ValueType.TEXT, "id")
            .gives(ValueType.TEXT, "id", "state", "providerNumber").gives(ValueType.DATE, "startDate", "dueDate").gives(ValueType.BOOLEAN, "closed").single();
    /** State that ends an episode, in every type. */
    static final String CLOSED = "C";

    private final WorkFlowDao episodes;

    EpisodeCurrentOperation(SecurityInfoManager security, WorkFlowDao episodes) {
        super(CONTRACT, security);
        this.episodes = episodes;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var id = input.text("id");
        var found = id == null ? episodes.findActiveByWorkflowTypeAndDemographicNo(input.text("type"), Integer.toString(context.demographicNo()))
                : List.of(find(episodes::find, context, input.text("type"), id));
        if (found.size() > 1) throw new OperationFailure("More than one episode of this kind is open. Close the ones that have ended first.");
        return found.stream().map(episode -> describe(episode).put("closed", Row.blankToNull(episode.getCurrentState()) == null ? null : CLOSED.equals(episode.getCurrentState())).map()).toList();
    }

    static Row describe(WorkFlow episode) {
        return new Row().text("id", episode.getId().toString()).text("state", episode.getCurrentState()).text("providerNumber", episode.getProviderNo())
                .put("startDate", usable(Row.day(episode.getCreateDateTime()))).put("dueDate", usable(Row.day(episode.getCompletionDate())));
    }

    private static WorkFlow find(Function<Integer, WorkFlow> episodes, OperationContext context, String type, String id) throws OperationFailure {
        var episode = id.matches("[1-9]\\d{0,8}") ? episodes.apply(Integer.valueOf(id)) : null;
        if (episode == null || !Objects.equals(episode.getWorkflowType(), type) || !Integer.toString(context.demographicNo()).equals(episode.getDemographicNo())) {
            throw new OperationFailure("The episode of this record is not in the chart.");
        }
        return episode;
    }

    /**
     * The episode that a change belongs to. One that ended meanwhile takes no more changes, and until the change is
     * committed nobody else can end it.
     */
    static WorkFlow open(WorkFlowDao episodes, OperationContext context, String type, String id) throws OperationFailure {
        var episode = find(episodes::findFreshForUpdate, context, type, id);
        if (CLOSED.equals(episode.getCurrentState())) throw new OperationFailure("This episode was closed. Reload the form.");
        return episode;
    }

    /**
     * For a change that names its episode in a detail: with {@code episodeType} the detail that {@code withExtension} names is
     * an episode of this patient, which must still be open.
     */
    static void requireOpen(WorkFlowDao episodes, OperationContext context, Input input, Map<String, String> details) throws OperationFailure {
        var type = input.text("episodeType");
        if (type == null) return;
        open(episodes, context, type, details.get(input.text("withExtension")));
    }

    /** The day, or null when its year cannot be meant. */
    static LocalDate usable(LocalDate day) {
        return day == null || day.getYear() < 1900 || day.getYear() > 9999 ? null : day;
    }
}
