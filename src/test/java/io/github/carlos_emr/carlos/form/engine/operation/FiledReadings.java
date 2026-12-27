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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.time.LocalDate;
import java.util.List;

/** The operations that read measurements, over a chart with these readings, for tests of other packages. */
public record FiledReadings(FormOperation latest, FormOperation history) {
    public static FiledReadings of(SecurityInfoManager security, Measurement... readings) {
        var chart = mock(MeasurementManager.class);
        when(chart.getMeasurementByType(any(), anyInt(), anyList())).thenAnswer(call ->
                List.of(readings).stream().filter(reading -> call.<List<String>>getArgument(2).contains(reading.getType())).toList());
        var details = mock(MeasurementsExtDao.class);
        return new FiledReadings(new MeasurementLatestOperation(security, chart, details, mock(ReportedLabResults.class)),
                new MeasurementHistoryOperation(security, chart, details, mock(ReportedLabResults.class)));
    }

    public static Measurement reading(int id, String type, String value, String instruction, String day) {
        var reading = new Measurement(id);
        reading.setType(type);
        reading.setDataField(value);
        reading.setMeasuringInstruction(instruction);
        reading.setDateObserved(Row.stored(LocalDate.parse(day)));
        reading.setCreateDate(reading.getDateObserved());
        return reading;
    }
}
