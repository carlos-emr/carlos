/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The "Findings" widget (#4349): the patient's newest reading of each of several measurement types
 * the clinic has, such as a calcium score, a carotid doppler and an ABI, one row per type with a
 * result, newest first. A row is the type's name and the reading's first line; the whole reading is
 * its tooltip, and it opens the type's measurement history. Settings:
 * {@code {"mtypes": ["<code>", ...]}}, at most {@link #MAX_TYPES}, each kept only when the clinic
 * has it. Requires {@code _measurement} read for the patient.
 *
 * @since 2026-12-03
 */
@Component
public class FindingsWidgetType implements ChartSpaceWidgetType {

    /** The stored type id. */
    public static final String TYPE_ID = "findings";

    /** Most measurement types one widget may list. */
    static final int MAX_TYPES = 20;

    /** The most measurement-type lookups one settings check makes. */
    static final int MAX_LOOKUPS = MAX_TYPES * 2;

    private final SecurityInfoManager securityInfoManager;
    private final MeasurementReadingLoader measurements;

    @Autowired
    public FindingsWidgetType(SecurityInfoManager securityInfoManager, MeasurementReadingLoader measurements) {
        this.securityInfoManager = securityInfoManager;
        this.measurements = measurements;
    }

    @Override
    public String typeId() {
        return TYPE_ID;
    }

    @Override
    public Optional<Map<String, Object>> cleanSettings(JsonNode settings) {
        JsonNode codes = settings == null ? null : settings.get("mtypes");
        if (codes == null || !codes.isArray()) {
            return Optional.empty();
        }
        Set<String> kept = new LinkedHashSet<>();
        Set<String> seen = new HashSet<>();
        // Each code still to keep is one lookup of the clinic's measurement types, and settings are
        // cleaned on every layout read: repeats and malformed entries are skipped before any lookup,
        // and the lookups stop at MAX_LOOKUPS however many unknown codes were saved.
        int lookups = 0;
        for (JsonNode code : codes) {
            if (kept.size() >= MAX_TYPES || lookups >= MAX_LOOKUPS) {
                break;
            }
            if (!code.isTextual() || code.textValue().length() > LatestResultWidgetType.MAX_CODE_LENGTH
                    || !seen.add(code.textValue())) {
                continue;
            }
            lookups++;
            if (measurements.typeName(code.textValue()).isPresent()) {
                kept.add(code.textValue());
            }
        }
        return kept.isEmpty() ? Optional.empty() : Optional.of(Map.of("mtypes", List.copyOf(kept)));
    }

    @Override
    public String defaultTitle(Map<String, Object> settings) {
        return "Findings";
    }

    /** The patient's records it shows are the Measurements box's: that box's legacy gate applies too. */
    @Override
    public Optional<String> recordBlockId() {
        return Optional.of(MeasurementBlockLoader.BLOCK_ID);
    }

    @Override
    public RowBlockDto load(ChartSpaceBlockContext context, Map<String, Object> settings) {
        int patient = context.demographicNo();
        if (!securityInfoManager.hasPrivilege(context.loggedInInfo(), "_measurement", "r", String.valueOf(patient))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<MeasurementReadingLoader.Reading> readings = new ArrayList<>();
        Object codes = settings.get("mtypes");
        if (codes instanceof List<?> list) {
            for (Object code : list) {
                measurements.latest(patient, String.valueOf(code)).ifPresent(readings::add);
            }
        }
        readings.sort(Comparator.comparing(MeasurementReadingLoader.Reading::date,
                Comparator.nullsLast(Comparator.<Date>reverseOrder())));
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (MeasurementReadingLoader.Reading reading : readings) {
            String value = reading.value().strip();
            String first = value.isEmpty() ? "" : value.split("\\R", 2)[0].strip();
            String hint = (value + (reading.comments().isBlank() ? "" : "\n" + reading.comments().strip())).strip();
            rows.add(new RowBlockDto.Row(reading.displayName() + ": " + first, "", RowBlockDto.isoDay(reading.date()),
                    hint, LatestResultWidgetType.historyPath(reading.code(), patient), List.of()));
        }
        return RowBlockDto.of(rows);
    }
}
