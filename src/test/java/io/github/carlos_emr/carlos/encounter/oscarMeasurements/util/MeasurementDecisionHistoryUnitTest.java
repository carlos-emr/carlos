/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.temporal.ClinicalMoment;
import io.github.carlos_emr.carlos.temporal.EpsilonTimestampParser;
import io.github.carlos_emr.carlos.temporal.TemporalObservationHistory;
import io.github.carlos_emr.carlos.temporal.TemporalObservationHistory.Observation;
import io.github.carlos_emr.carlos.test.support.MeasurementReadHistory;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Compare the legacy rule helper and the isolated rehearsal on the same three observations. */
@Tag("unit")
@Tag("drools")
class MeasurementDecisionHistoryUnitTest extends CarlosUnitTestBase {
    @Test
    @SuppressWarnings("deprecation") // The production flowsheet still reads the MeasurementTypes catalogue.
    void shouldDistinguishTheLatestKnownWeightFromClinicalRecency_whenAnotherObservationIsUndated() {
        var rows = new MeasurementReadHistory();
        var validations = createAndRegisterMock(ValidationsDao.class);
        createAndRegisterMock(ProviderDao.class);
        var numeric = new Validations();
        numeric.setNumeric(true);
        when(validations.findValidationsBy(42, "WT", 7)).thenReturn(List.of(
                new Object[]{numeric, rows.second}, new Object[]{numeric, rows.first}, new Object[]{numeric, rows.undated}));

        // Baseline: the helper chooses the first dated row and its window excludes both endpoints.
        var legacy = new MeasurementDSHelper();
        legacy.demographic_no = "42";
        try (var lookup = mockStatic(MeasurementTypes.class)) {
            var types = mock(MeasurementTypes.class);
            lookup.when(MeasurementTypes::getInstance).thenReturn(types);
            when(types.getByType("WT")).thenReturn(new EctMeasurementTypesBean(1, "WT", "Weight", "Weight", "in kg", "7"));
            assertThat(legacy.setMeasurement("WT")).isTrue();
            assertThat(legacy.mdb.getId()).isEqualTo(801);
            assertThat(legacy.getDataAsDouble()).isEqualTo(70);
            Date first = rows.first.getDateObserved();
            Date second = rows.second.getDateObserved();
            assertThat(legacy.setMeasurement("WT", first, second)).isFalse();
            assertThat(legacy.setMeasurement("WT", new Date(first.getTime() - 1000), second)).isTrue();
            assertThat(legacy.mdb.getId()).isEqualTo(802);
            assertThat(legacy.getDataAsDouble()).isEqualTo(69);
        }

        // Comparison only: one synthetic report contains two explicit offsets and a day-only OBX.
        var first = observation(1, "20251102013000-0400");
        var second = observation(2, "20251102013000-0500");
        var partial = observation(3, "20251102");
        assertThat(first.instant()).contains(rows.first.getDateObserved().toInstant());
        assertThat(second.instant()).contains(rows.second.getDateObserved().toInstant());
        assertThat(partial.status()).isEqualTo(ClinicalMoment.Status.PARTIAL);
        assertThat(partial.precision()).isEqualTo(ClinicalMoment.Precision.DAY);
        assertThat(partial.instant()).isEmpty();
        var comparison = new TemporalObservationHistory(List.of(first, partial, second));
        assertThat(comparison.rows()).containsExactly(second, first, partial);
        assertThat(comparison.latestKnown()).containsExactly(second);
        assertThat(comparison.unambiguousLatest(true)).isEmpty();
        var resolved = new TemporalObservationHistory(List.of(first, second));
        assertThat(resolved.unambiguousLatest(false)).isEmpty();
        assertThat(resolved.unambiguousLatest(true)).contains(second);
    }

    private static Observation observation(int position, String token) {
        var moment = EpsilonTimestampParser.parse(token, Optional.of(ZoneId.of("America/Toronto")));
        return new Observation(913, 1, position, moment.status(), moment.precision(), moment.resolvedInstant(), false);
    }
}
