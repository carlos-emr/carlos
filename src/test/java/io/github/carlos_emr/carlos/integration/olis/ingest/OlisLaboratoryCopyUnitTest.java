/*
 * Copyright (C) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@Tag("olis")
class OlisLaboratoryCopyUnitTest {
    private static final String FIRST = "2025-03-04 08:00:00";
    private static final String SECOND = "2025-03-04 10:00:00";

    @Test
    void shouldKeepBothReports_whenGlucoseValuesSwitchCollectionTimes() {
        var lab = glucose(FIRST, "5", SECOND, "9");
        var olis = glucose(FIRST, "9", SECOND, "5");

        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isFalse();
        assertThat(OlisLaboratoryCopy.saysNothingNew(lab, olis)).isFalse();
    }

    @Test
    void shouldRecogniseTheSameReadings_whenListedInReverseOrder() {
        var lab = glucose(FIRST, "5", SECOND, "9");
        var olis = glucose("2025-03-04T10:00:00", "9.0", "2025-03-04 08:00", "5.0");

        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"mIU/mL, MIU/mL, false", "mg/L, Mg/L, false", "mmol/mL, mmol/ML, false",
            "mIU/mL, mIU/mL, true", "mIU/mL, ' mIU / mL ', true", "mmol/L, mmol/<br>L, true"})
    void shouldPreserveUnitCaseInBothDirections_whenComparingReadings(String directUnit, String olisUnit, boolean same) {
        var lab = glucose(FIRST, "5", SECOND, "9");
        var olis = glucose(FIRST, "5.0", SECOND, "9.0");
        when(lab.getOBXUnits(0, 1)).thenReturn(directUnit);
        when(olis.getOBXUnits(0, 1)).thenReturn(olisUnit);

        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isEqualTo(same);
        assertThat(OlisLaboratoryCopy.saysNothingNew(lab, olis)).isEqualTo(same);
    }

    @Test
    void shouldPreserveInlineUnitsInEitherDeliveryOrder() {
        var lab = glucose(FIRST, "5.4 mIU/mL", SECOND, "9");
        var olis = glucose(FIRST, "5.4 MIU/mL", SECOND, "9");
        when(lab.getOBXUnits(0, 0)).thenReturn("");
        when(olis.getOBXUnits(0, 0)).thenReturn("");

        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isFalse();
        assertThat(OlisLaboratoryCopy.saysNothingNew(lab, olis)).isFalse();
        when(olis.getOBXResult(0, 0)).thenReturn("5.4<br>mIU/mL");
        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isTrue();
        when(olis.getOBXReferenceRange(0, 0)).thenReturn("0-6 mIU/mL");
        when(lab.getOBXReferenceRange(0, 0)).thenReturn("0-6 MIU/mL");
        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isFalse();
        assertThat(OlisLaboratoryCopy.saysNothingNew(lab, olis)).isFalse();
    }

    @Test
    void shouldKeepUnitCaseForTextResults_whenTheFeedGivesOnlyTheOrderStatus() {
        var lab = glucose(FIRST, "<5", SECOND, ">9");
        var olis = glucose(FIRST, "<5", SECOND, ">9");
        when(lab.getOBXResultStatus(0, 0)).thenReturn("");
        when(lab.getOrderStatus()).thenReturn("F");
        when(lab.getOBXUnits(0, 0)).thenReturn("mIU/mL");
        when(olis.getOBXUnits(0, 0)).thenReturn("MIU/mL");

        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isFalse();
        when(olis.getOBXUnits(0, 0)).thenReturn("mIU/mL");
        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isTrue();
    }

    @Test
    void shouldKeepBothReports_whenOneHasAnExtraReadingInAnotherUnit() {
        var lab = glucose(FIRST, "5", SECOND, "5");
        var olis = glucose(FIRST, "5", SECOND, "5");
        when(lab.getOBXCount(0)).thenReturn(1);
        when(olis.getOBXUnits(0, 1)).thenReturn("Mmol/L");

        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isFalse();
        assertThat(OlisLaboratoryCopy.saysNothingNew(lab, olis)).isFalse();
    }

    @Test
    void shouldCompareSingleReadingTimes_whenBothAreKnown() {
        MessageHandler lab = glucose(FIRST, "5", SECOND, "9");
        MessageHandler olis = glucose(SECOND, "5", FIRST, "9");
        when(lab.getOBXCount(0)).thenReturn(1);
        when(olis.getOBXCount(0)).thenReturn(1);

        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isFalse();
        when(lab.getTimeStamp(0, 0)).thenReturn("2025-03-04");
        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isTrue();
        when(lab.getTimeStamp(0, 0)).thenReturn("2025-03-05");
        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "unreadable", "2025-03-04", FIRST})
    void shouldKeepBothReports_whenRepeatedReadingsCannotBeDistinguished(String secondTime) {
        var lab = glucose(FIRST, "5", secondTime, "9");
        var olis = glucose(FIRST, "9", secondTime, "5");

        assertThat(OlisLaboratoryCopy.saysNothingNew(olis, lab)).isFalse();
    }

    private static MessageHandler glucose(String firstTime, String firstValue, String secondTime, String secondValue) {
        MessageHandler report = mock(MessageHandler.class);
        when(report.getOBRCount()).thenReturn(1);
        when(report.getOBXCount(0)).thenReturn(2);
        for (int i = 0; i < 2; i++) {
            when(report.getOBXName(0, i)).thenReturn("FAKE Glucose");
            when(report.getOBXUnits(0, i)).thenReturn("mmol/L");
            when(report.getOBXResultStatus(0, i)).thenReturn("F");
            when(report.getOBXResult(0, i)).thenReturn(i == 0 ? firstValue : secondValue);
            when(report.getTimeStamp(0, i)).thenReturn(i == 0 ? firstTime : secondTime);
        }
        return report;
    }
}
