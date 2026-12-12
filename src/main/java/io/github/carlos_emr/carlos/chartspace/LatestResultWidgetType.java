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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The "Latest result" widget (#4349): the patient's newest reading of one measurement type the
 * clinic has, such as an ECG or an echocardiogram, one finding (line of the reading) per row, the
 * first row dated, and the reading's comments last. Every row opens the type's measurement history.
 * Settings: {@code {"mtype": "<type code>"}}, kept only when the clinic has that type. Requires
 * {@code _measurement} read for the patient, as the Measurements box does.
 *
 * @since 2026-12-03
 */
@Component
public class LatestResultWidgetType implements ChartSpaceWidgetType {

    /** The stored type id. */
    public static final String TYPE_ID = "latestResult";

    /** The longest type code accepted; codes are short (ECG, HOLT). */
    static final int MAX_CODE_LENGTH = 50;

    private final SecurityInfoManager securityInfoManager;
    private final MeasurementReadingLoader measurements;

    @Autowired
    public LatestResultWidgetType(SecurityInfoManager securityInfoManager, MeasurementReadingLoader measurements) {
        this.securityInfoManager = securityInfoManager;
        this.measurements = measurements;
    }

    @Override
    public String typeId() {
        return TYPE_ID;
    }

    @Override
    public Optional<Map<String, Object>> cleanSettings(JsonNode settings) {
        JsonNode code = settings == null ? null : settings.get("mtype");
        if (code == null || !code.isTextual() || code.textValue().length() > MAX_CODE_LENGTH
                || measurements.typeName(code.textValue()).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Map.of("mtype", code.textValue()));
    }

    @Override
    public String defaultTitle(Map<String, Object> settings) {
        String code = String.valueOf(settings.get("mtype"));
        return measurements.typeName(code).orElse(code);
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
        String code = String.valueOf(settings.get("mtype"));
        Optional<MeasurementReadingLoader.Reading> reading = measurements.latest(patient, code);
        if (reading.isEmpty()) {
            return RowBlockDto.of(List.of());
        }
        String path = historyPath(code, patient);
        String date = RowBlockDto.isoDay(reading.get().date());
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (String line : reading.get().value().split("\\R")) {
            if (!line.isBlank()) {
                rows.add(new RowBlockDto.Row(line.strip(), "", rows.isEmpty() ? date : "", line.strip(), path, List.of()));
            }
        }
        String comments = reading.get().comments().strip();
        if (!comments.isEmpty()) {
            rows.add(new RowBlockDto.Row(comments, "", rows.isEmpty() ? date : "", comments, path, List.of()));
        }
        return RowBlockDto.of(rows);
    }

    /** The legacy measurement history of one type for the patient. */
    static String historyPath(String code, int demographicNo) {
        return "/encounter/oscarMeasurements/SetupDisplayHistory?type=" + URLEncoder.encode(code, StandardCharsets.UTF_8)
                + "&demographicNo=" + demographicNo;
    }
}
