/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Test fixtures for ChartSpace layouts: a block resolver with the ids of the blocks built so far,
 * and a stand-in widget type.
 *
 * @since 2026-12-03
 */
final class ChartSpaceTestBlocks {

    /** The ids of the blocks built so far. */
    static final List<String> BUILT = List.of(PreventionBlockLoader.BLOCK_ID, TicklerBlockLoader.BLOCK_ID,
            DocumentBlockLoader.BLOCK_ID, LabBlockLoader.BLOCK_ID, MeasurementBlockLoader.BLOCK_ID,
            ConsultationBlockLoader.BLOCK_ID, EconsultBlockLoader.BLOCK_ID, FormBlockLoader.BLOCK_ID, EFormBlockLoader.BLOCK_ID,
            AllergyBlockLoader.BLOCK_ID, MedicationBlockLoader.BLOCK_ID,
            ChartSpaceCppBlocks.SOCIAL_HISTORY, ChartSpaceCppBlocks.MEDICAL_HISTORY, ChartSpaceCppBlocks.CONCERNS,
            ChartSpaceCppBlocks.REMINDERS, ChartSpaceCppBlocks.FAMILY_HISTORY, ChartSpaceCppBlocks.OTHER_MEDS,
            ChartSpaceCppBlocks.RISK_FACTORS, FamilyDoctorBlockLoader.BLOCK_ID, MessengerBlockLoader.BLOCK_ID,
            HrmBlockLoader.BLOCK_ID, DiseaseRegistryBlockLoader.BLOCK_ID, ChartSpaceIssueBlocks.UNRESOLVED,
            ChartSpaceIssueBlocks.RESOLVED, DecisionSupportBlockLoader.BLOCK_ID, HealthCareTeamBlockLoader.BLOCK_ID);

    private ChartSpaceTestBlocks() {
    }

    /** @return a resolver whose loaders are mocks reporting the {@link #BUILT} ids */
    static ChartSpaceBlockResolver resolver() {
        return new ChartSpaceBlockResolver(BUILT.stream().map(id -> {
            ChartSpaceBlockLoader loader = mock(ChartSpaceBlockLoader.class);
            when(loader.blockId()).thenReturn(id);
            return loader;
        }).toList());
    }

    /** @return a validator with the built blocks and no widget types */
    static ChartSpaceLayoutValidator validator() {
        return new ChartSpaceLayoutValidator(resolver(), List.of());
    }

    /**
     * A widget type that accepts settings {@code {"code": "<one of the allowed codes>"}}.
     *
     * @param typeId the type id
     * @param one    whether a layout may hold only one
     * @return the type
     */
    static ChartSpaceWidgetType widgetType(String typeId, boolean one) {
        return new ChartSpaceWidgetType() {
            @Override
            public String typeId() {
                return typeId;
            }

            @Override
            public Optional<Map<String, Object>> cleanSettings(JsonNode settings) {
                JsonNode code = settings == null ? null : settings.get("code");
                return code != null && code.isTextual() && List.of("ECG", "HOLT").contains(code.textValue())
                        ? Optional.of(Map.of("code", code.textValue())) : Optional.empty();
            }

            @Override
            public String defaultTitle(Map<String, Object> settings) {
                return "Latest " + settings.get("code");
            }

            @Override
            public boolean onePerLayout() {
                return one;
            }

            @Override
            public ChartSpaceBlockData load(ChartSpaceBlockContext context, Map<String, Object> settings) {
                return new RowBlockDto(BlockStatus.EMPTY, List.of());
            }
        };
    }
}
