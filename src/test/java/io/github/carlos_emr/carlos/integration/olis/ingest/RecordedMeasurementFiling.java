/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingDto;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService;
import java.util.List;

/**
 * Stands in for the filing service in unit tests: keeps what an import hands over, and accepts every
 * result as the clinic's filter does when none is configured.
 */
public final class RecordedMeasurementFiling {

    private RecordedMeasurementFiling() {
    }

    /**
     * @param measurements List&lt;Measurement&gt; receives each measurement to be filed
     * @param extensions   List&lt;MeasurementsExt&gt; receives their extension values
     * @return LabMeasurementFilingService the recording service
     */
    public static LabMeasurementFilingService into(List<Measurement> measurements, List<MeasurementsExt> extensions) {
        LabMeasurementFilingService filing = mock(LabMeasurementFilingService.class);
        when(filing.measurementValue(anyString(), anyString(), anyInt(), anyInt()))
                .thenAnswer(call -> call.getArgument(0));
        doAnswer(call -> {
            LabMeasurementFilingDto report = call.getArgument(0);
            for (var result : report.measurements()) {
                measurements.add(result.measurement());
                result.extensions().forEach((key, value) -> {
                    var extension = new MeasurementsExt();
                    extension.setKeyVal(key);
                    extension.setVal(value);
                    extensions.add(extension);
                });
            }
            return null;
        }).when(filing).fileAfterCommit(any(LabMeasurementFilingDto.class));
        return filing;
    }
}
