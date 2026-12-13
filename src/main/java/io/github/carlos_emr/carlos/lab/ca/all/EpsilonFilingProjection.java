/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all;

import io.github.carlos_emr.carlos.temporal.ClinicalMoment;
import io.github.carlos_emr.carlos.temporal.TemporalPilotDao;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** A rehearsal can replace a complete set only when every legacy value is lossless. */
final class EpsilonFilingProjection {
    private EpsilonFilingProjection() {}

    static List<FiledMeasurementDto> project(LabMeasurementFilingDto filing, TemporalPilotDao.Evidence evidence,
                                             ZoneId clinic) {
        var group = evidence.group();
        if (!"CANDIDATE".equals(evidence.disposition()) || group.restricted() || filing.routedPatient() <= 0
                || filing.measurements().size() != group.results().size()) return List.of();

        var projected = new ArrayList<FiledMeasurementDto>();
        for (int i = 0; i < group.results().size(); i++) {
            var result = group.results().get(i);
            var clock = result.clock();
            var dto = filing.measurements().get(i);
            var measurement = dto.newTransientMeasurement();
            var ext = dto.extensions();
            String coordinate = (clock.order() - 1) + "-" + (clock.observation() - 1);
            if (ext.containsKey("blocked") || !filing.labNo().equals(ext.get("lab_no"))
                    || !coordinate.equals(ext.get("other_id")) || !result.identifier().equals(ext.get("identifier"))
                    || !filing.patient().equals(measurement.getDemographicId())
                    || measurement.getType().isBlank() || measurement.getMeasuringInstruction() == null
                    || !result.singleFinalValue()
                    || !result.values().getFirst().equals(measurement.getDataField())) return List.of();

            var moment = clock.interpret(evidence.sender());
            if (!(moment instanceof ClinicalMoment.Timed timed) || timed.precision() != ClinicalMoment.Precision.SECOND
                    || timed.resolvedInstant().isEmpty()) return List.of();
            var instant = timed.resolvedInstant().orElseThrow();
            if (!instant.atZone(clinic).toLocalDateTime().equals(timed.local())
                    || clinic.getRules().getValidOffsets(timed.local()).size() != 1) return List.of();
            measurement.setDateObserved(Date.from(instant));
            projected.add(new FiledMeasurementDto(measurement, ext));
        }
        return List.copyOf(projected);
    }
}
