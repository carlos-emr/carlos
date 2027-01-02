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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision;

import java.util.Properties;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.dao.AntenatalReportDao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AntenatalPlannerUnitTest extends io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase {
    @ParameterizedTest
    @CsvSource({"48,1.70,16.6,97", "62,1.70,21.5,98", "85,1.70,29.4,99", "57.80,1.70,20.0,98",
            "78,2,19.5,97", "80,2,20.0,98", "100,2,25.0,98", "102,2,25.5,99",
            "57.799,1.70,20.0,97", "72.251,1.70,25.0,99"})
    void shouldUseUnroundedBoundaries_whenSelectingOneBand(String weight, String height, String display, String expected) {
        assertThat(AntenatalPlanner.calculate(weight, height).display()).isEqualByComparingTo(display);
        Properties risks = new Properties();
        AntenatalPlanner.apply(new AntenatalReportDao.PlannerRow(null, null, weight, height,
                Set.of("97", "98", "99", "other")), risks);
        assertThat(risks.stringPropertyNames()).containsExactlyInAnyOrder(expected, "other");
    }

    @ParameterizedTest
    @CsvSource({",1.70", "70,", "0,1.70", "40,0", "70,170", "151,1.7", "NaN,2", "70,Infinity", "70,1..7", "3e2,2"})
    void shouldOmitBand_whenMeasurementsAreMissingOrInvalid(String weight, String height) {
        assertThat(AntenatalPlanner.calculate(weight, height)).isNull();
    }

    @Test
    void shouldRenderOnlySelectedRisksAndOneCalculatedBand_whenLoadingAStoredPlan() {
        var folder = java.nio.file.Path.of("src/main/webapp/decision/antenatal");
        var configured = new DesAntenatalPlannerRisks_99_12().getRiskName(
                folder.resolve(AntenatalConfigLocation.RISK_FILE_NAME).toUri().toString());
        Properties risks = PlannerSelections.savedRisks(configured, "<risk_risk102>checked</risk_risk102>");
        assertThat(risks.stringPropertyNames()).containsExactly("risk102");
        assertThat(PlannerSelections.savedRisks(configured, null)).isEmpty();
        var row = new AntenatalReportDao.PlannerRow("2026-03-01", null, "80", "2", Set.of("pg1_cp3"));
        AntenatalPlanner.apply(row, risks);
        risks.setProperty("finalEDB", row.edb());
        String html = new DesAntenatalPlannerChecklist_99_12().doStuff(
                folder.resolve(AntenatalConfigLocation.CHECKLIST_FILE_NAME).toUri().toString(), risks);
        assertThat(html).contains("checklist_cl12r8d", "checklist_cl12r2d", "checklist_cl12r98d")
                .doesNotContain("checklist_cl12r9d", "checklist_cl12r97d", "checklist_cl12r99d");
    }

    @Test
    void shouldOmitTheSchedule_whenDeliveryDateIsMissingOrInvalid() {
        assertThat(AntenatalPlanner.deliveryDate(null)).isNull();
        for (String date : new String[] {null, " ", "2026-02-29", "2026-03-01-extra", "not a date"}) {
            var row = new AntenatalReportDao.PlannerRow(date, null, null, null, Set.of());
            assertThat(AntenatalPlanner.deliveryDate(row)).isNull();
        }
        var leapDay = new AntenatalReportDao.PlannerRow("2028-02-29", null, null, null, Set.of());
        assertThat(AntenatalPlanner.deliveryDate(leapDay)).isEqualTo("2028-02-29");
        Properties previous = new Properties();
        previous.setProperty("98", "checked");
        AntenatalPlanner.apply(null, previous);
        assertThat(previous).isEmpty();
        AntenatalPlanner.apply(leapDay, previous);
        assertThat(previous).isEmpty();
    }

    @Test
    void shouldScopePlannerLookupToPatientAndForm_whenBothArePresent() {
        AntenatalReportDao dao = mock(AntenatalReportDao.class);
        assertThat(AntenatalPlanner.find(dao, 0, 42)).isNull();
        verifyNoInteractions(dao);
        var row = new AntenatalReportDao.PlannerRow(null, null, "62", "1.70", Set.of());
        when(dao.findPlanner(7, 42)).thenReturn(row);
        assertThat(AntenatalPlanner.find(dao, 7, 42)).isSameAs(row);
        assertThat(AntenatalPlanner.find(dao, 7, 43)).isNull();
    }
}
