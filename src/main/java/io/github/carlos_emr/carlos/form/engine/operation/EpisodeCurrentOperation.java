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
            .gives(ValueType.TEXT, "id", "state").givesNumber(ValueType.TEXT, "providerNumber").gives(ValueType.DATE, "startDate", "dueDate").gives(ValueType.BOOLEAN, "closed").single();
    /** State that ends an episode, in every type. */
    static final String CLOSED = "C";

    private final WorkFlowDao episodes;

    EpisodeCurrentOperation(SecurityInfoManager security, WorkFlowDao episodes) {
        super(CONTRACT, security);
        this.episodes = episodes;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var type = input.needed("type");
        var id = input.text("id");
        var found = id == null ? episodes.findActiveByWorkflowTypeAndDemographicNo(type, Integer.toString(context.demographicNo()))
                : List.of(present(find(episodes::find, context, type, id)));
        if (found.size() > 1) throw new OperationFailure("entry.several");
        return found.stream().map(episode -> describe(episode).put("closed", Row.blankToNull(episode.getCurrentState()) == null ? null : CLOSED.equals(episode.getCurrentState())).map()).toList();
    }

    static Row describe(WorkFlow episode) {
        return new Row().text("id", episode.getId().toString()).text("state", episode.getCurrentState()).text("providerNumber", episode.getProviderNo())
                .put("startDate", usable(Row.day(episode.getCreateDateTime()))).put("dueDate", usable(Row.day(episode.getCompletionDate())));
    }

    /** Null when this patient has no such episode. */
    private static WorkFlow find(Function<Integer, WorkFlow> episodes, OperationContext context, String type, String id) {
        var episode = id.matches("[1-9]\\d{0,8}") ? episodes.apply(Integer.valueOf(id)) : null;
        boolean isOfPatient = episode != null && Objects.equals(episode.getWorkflowType(), type) && Integer.toString(context.demographicNo()).equals(episode.getDemographicNo());
        return isOfPatient ? episode : null;
    }

    private static WorkFlow present(WorkFlow episode) throws OperationFailure {
        if (episode == null) throw new OperationFailure("entry.missing");
        return episode;
    }

    /** An episode to change, which it takes only while it is open. Until the change is committed nobody else can change it. */
    static WorkFlow open(WorkFlowDao episodes, OperationContext context, String type, String id) throws OperationFailure {
        var episode = present(find(episodes::findFreshForUpdate, context, type, id));
        if (CLOSED.equals(episode.getCurrentState())) throw new OperationFailure("entry.closed");
        return episode;
    }

    /** The episode that another entry belongs to, open or closed. Until that entry is committed nobody else can change it. */
    static WorkFlow owner(WorkFlowDao episodes, OperationContext context, String type, String id) throws OperationFailure {
        var episode = find(episodes::findFreshForUpdate, context, type, id);
        if (episode == null) throw new OperationFailure("ownerMissing");
        return episode;
    }

    /** The same for an entry that is only added while the episode is open. */
    static void requireOpenOwner(WorkFlowDao episodes, OperationContext context, String type, String id) throws OperationFailure {
        if (CLOSED.equals(owner(episodes, context, type, id).getCurrentState())) throw new OperationFailure("ownerClosed");
    }

    /** The day, or null when its year cannot be meant. */
    static LocalDate usable(LocalDate day) {
        return day == null || day.getYear() < 1900 || day.getYear() > 9999 ? null : day;
    }
}
