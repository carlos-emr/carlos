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

import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import io.github.carlos_emr.carlos.provider.model.PreventionManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Marks one prevention as deleted. The row stays in the database. Only a prevention of the named type can be meant and, with
 * {@code episodeType}, only one of an episode of this patient, open or closed.
 */
@Component
class PreventionRetireOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.WRITE, "prevention.retire@1").needs("_prevention", "w")
            .required(ValueType.TEXT, "id").fixed(ValueType.TEXTS, "types").option(ValueType.TEXT, "withExtension", "episodeType").optional(ValueType.TEXT, "extensionValue")
            .together("episodeType", "withExtension").gives(ValueType.TEXT, "id").changes("prevention.list@1").single();

    private final PreventionDao preventions;
    private final WorkFlowDao episodes;
    private final PreventionManager warnings;

    PreventionRetireOperation(SecurityInfoManager security, PreventionDao preventions, WorkFlowDao episodes, PreventionManager warnings) {
        super(CONTRACT, security);
        this.preventions = preventions;
        this.episodes = episodes;
        this.warnings = warnings;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var id = input.needed("id");
        var prevention = !id.matches("[1-9]\\d{0,8}") ? null : preventions.find(Integer.valueOf(id));
        if (prevention == null || prevention.isDeleted() || !Objects.equals(prevention.getDemographicId(), context.demographicNo())
                || input.texts("types").stream().map(PreventionTypeAliases::current).noneMatch(PreventionTypeAliases.current(prevention.getPreventionType())::equals)
                || !PreventionListOperation.carrying(input).test(prevention)) {
            throw new OperationFailure("This entry is no longer in the chart. Reload the form to see the current list.");
        }
        var episode = input.text("episodeType");
        // What was recorded by mistake must not stay in the chart because the episode has ended meanwhile.
        if (episode != null) EpisodeCurrentOperation.locked(episodes, context, episode, PreventionListOperation.extensions(prevention).get(input.text("withExtension")));
        prevention.setDeleted(true);
        preventions.merge(prevention);
        audit(context, LogConst.DELETE, LogConst.CON_PREVENTION, prevention.getId());
        afterSave(() -> warnings.removePrevention(Integer.toString(context.demographicNo())));
        return List.of(new Row().text("id", id).map());
    }
}
