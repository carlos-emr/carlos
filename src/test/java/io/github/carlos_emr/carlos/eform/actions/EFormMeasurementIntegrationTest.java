/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.eform.actions;

import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("eform")
class EFormMeasurementIntegrationTest extends CarlosTestBase {
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;
    @Autowired private MeasurementDao measurements;

    @Test
    void shouldStoreOneObservationPerType_whenTheSameExportIsSubmittedTwice() {
        var weight = new Validations();
        weight.setName("Test weight");
        weight.setNumeric(true);
        weight.setMaxValue(300.0);
        define("Q7WT", "in kg", weight);
        var pressure = new Validations();
        pressure.setName("Test pressure");
        pressure.setRegularExp("[0-9]{2,3}/[0-9]{2,3}");
        define("Q7BP", "sitting position", pressure);

        var fields = List.of("m$Q7WT#value", "m$Q7BP#value", "m$Q7BP#dateObserved");
        var readings = EFormMeasurement.changes(Map.of(fields.get(0), "", fields.get(1), "", fields.get(2), ""),
                fields, List.of("82.5", "136/84", "2024-02-29"), Map.of());
        for (int attempt = 0; attempt < 2; attempt++) {
            readings.forEach(reading -> reading.persist(7489, "999001"));
            entityManager.flush();
            entityManager.clear();
            assertThat(measurements.findByType(7489, "Q7WT")).singleElement().satisfies(row -> {
                assertThat(row.getDataField()).isEqualTo("82.5");
                assertThat(row.getDateObserved()).isToday();
                assertThat(row.getMeasuringInstruction()).isEqualTo("in kg");
            });
            assertThat(measurements.findByType(7489, "Q7BP")).singleElement().satisfies(row -> {
                assertThat(row.getDataField()).isEqualTo("136/84");
                assertThat(row.getDateObserved()).isInSameDayAs("2024-02-29");
                assertThat(row.getProviderNo()).isEqualTo("999001");
            });
        }
    }

    private void define(String code, String instruction, Validations rule) {
        entityManager.persist(rule);
        var type = new MeasurementType();
        type.setType(code);
        type.setTypeDisplayName(code);
        type.setTypeDescription("Test reading");
        type.setMeasuringInstruction(instruction);
        type.setValidation(rule.getId().toString());
        entityManager.persist(type);
    }
}
