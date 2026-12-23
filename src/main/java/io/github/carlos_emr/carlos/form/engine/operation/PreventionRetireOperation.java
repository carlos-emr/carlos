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
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.model.PreventionManager;
import java.util.List;
import java.util.Map;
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

    private final StoredPreventionDao preventions;
    private final PreventionCatalogue catalogue;
    private final WorkFlowDao episodes;
    private final PreventionManager warnings;

    PreventionRetireOperation(SecurityInfoManager security, StoredPreventionDao preventions, PreventionCatalogue catalogue, WorkFlowDao episodes, PreventionManager warnings) {
        super(CONTRACT, security);
        this.preventions = preventions;
        this.catalogue = catalogue;
        this.episodes = episodes;
        this.warnings = warnings;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var id = input.needed("id");
        var prevention = preventions.ofPatient(context.demographicNo()).stream().filter(one -> id.equals(Integer.toString(one.id())))
                .filter(PreventionListOperation.ofTypes(input, catalogue)).filter(PreventionListOperation.carrying(input)).findAny().orElseThrow(() -> new OperationFailure("entry.gone"));
        var episode = input.text("episodeType");
        // What was recorded by mistake must not stay in the chart because the episode has ended meanwhile.
        if (episode != null) EpisodeCurrentOperation.owner(episodes, context, episode, prevention.extensions().get(input.text("withExtension")));
        if (!preventions.retire(context.demographicNo(), prevention.id())) throw new OperationFailure("entry.gone");
        audit(context, LogConst.DELETE, LogConst.CON_PREVENTION, prevention.id());
        afterSave(() -> warnings.removePrevention(Integer.toString(context.demographicNo())));
        return List.of(new Row().text("id", id).map());
    }
}
