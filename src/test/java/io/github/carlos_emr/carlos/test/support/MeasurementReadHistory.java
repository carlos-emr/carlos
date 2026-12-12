/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.test.support;

import io.github.carlos_emr.carlos.commn.model.Measurement;
import java.time.Instant;
import java.util.Date;
import java.util.List;

/**
 * Synthetic inputs at the legacy reader boundary. The two Toronto 01:30 instants arrive
 * in reverse order. These detached rows make no assumption about DATETIME round trips
 * or which source precisions the rehearsal will allow through filing.
 */
public final class MeasurementReadHistory {
    public final Measurement second = weight(801, 42, "70", "2025-11-02T06:30:00Z", "08:00:00");
    public final Measurement first = weight(802, 42, "69", "2025-11-02T05:30:00Z", "08:01:00");
    public final Measurement denied = weight(803, 43, "99", "2025-11-02T07:00:00Z", "08:01:00");
    public final Measurement undated = weight(804, 42, "71", null, "08:01:00");
    public final Measurement historical = weight(805, 42, "62", "1969-12-31T23:59:59Z", "08:02:00");

    public List<Measurement> byObservation() {
        return List.of(second, first, historical, undated);
    }

    private static Measurement weight(int id, int patient, String value, String observed, String entered) {
        var row = new Measurement(id);
        row.setDemographicId(patient);
        row.setType("WT");
        row.setDataField(value);
        row.setMeasuringInstruction("in kg");
        row.setDateObserved(observed == null ? null : Date.from(Instant.parse(observed)));
        row.setCreateDate(Date.from(Instant.parse("2025-11-02T" + entered + "Z")));
        return row;
    }
}
