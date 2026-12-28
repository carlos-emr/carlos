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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Every open episode of a type, the one that began first at the top. There should be one at most, but older programs could
 * open several, and only the clinician can say which one is meant.
 */
@Component
class EpisodeListOperation extends ClinicalOperation {
    private static final Comparator<WorkFlow> OLDEST_FIRST = Comparator.comparing((WorkFlow episode) -> Row.day(episode.getCreateDateTime()),
            Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(WorkFlow::getId);

    private final WorkFlowDao episodes;

    EpisodeListOperation(SecurityInfoManager security, WorkFlowDao episodes) {
        super(DeclaredContracts.EPISODE_LIST, security);
        this.episodes = episodes;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        return episodes.findOpen(input.needed("type"), Integer.toString(context.demographicNo())).stream().sorted(OLDEST_FIRST)
                .map(episode -> EpisodeCurrentOperation.describe(episode).map()).toList();
    }
}
