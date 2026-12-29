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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import java.util.GregorianCalendar;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The dates a provider's CPP preferences add after a medication's name, shared by the legacy
 * Medications box and ChartSpace's (#4349).
 *
 * @since 2026-12-15
 */
@DisplayName("EctDisplayRxController preference dates")
@Tag("unit")
@Tag("encounter")
class EctDisplayRxControllerPreferenceDatesUnitTest {

    private final CdsTemporalReadService dates = mock(CdsTemporalReadService.class, RETURNS_DEEP_STUBS);

    private static java.util.Date day(int year, int month, int day) {
        return new GregorianCalendar(year, month - 1, day).getTime();
    }

    private static CppPreferencesUIBean prefs(String start, String end) {
        CppPreferencesUIBean prefs = mock(CppPreferencesUIBean.class);
        when(prefs.getMedicationStartDate()).thenReturn(start);
        when(prefs.getMedicationEndDate()).thenReturn(end);
        return prefs;
    }

    private static RxPrescriptionData.Prescription medication(boolean longTerm, String currentness, java.util.Date end) {
        RxPrescriptionData.Prescription medication = mock(RxPrescriptionData.Prescription.class);
        when(medication.isLongTerm()).thenReturn(longTerm);
        when(medication.getCdsCurrentness()).thenReturn(currentness);
        when(medication.getRxDate()).thenReturn(day(2026, 3, 4));
        when(medication.getEndDate()).thenReturn(end);
        return medication;
    }

    @Test
    @DisplayName("should add nothing without preferences or with both dates off")
    void shouldAddNothing_whenPreferencesAbsentOrOff() {
        RxPrescriptionData.Prescription medication = medication(false, null, day(2026, 5, 6));

        assertThat(EctDisplayRxController.preferenceDates(dates, medication, Locale.CANADA, null)).isEmpty();
        assertThat(EctDisplayRxController.preferenceDates(dates, medication, Locale.CANADA, prefs("off", null))).isEmpty();
        verifyNoInteractions(dates);
    }

    @Test
    @DisplayName("should add the stored start and end dates when both are on")
    void shouldAddStartAndEnd_whenBothOn() {
        String text = EctDisplayRxController.preferenceDates(dates, medication(false, null, day(2026, 5, 6)),
                Locale.CANADA, prefs("on", "on"));

        // DATE_FORMAT is yyyy-MM-dd: the stored March 4 start, then the May 6 end.
        assertThat(text).isEqualTo(" Start Date:2026-03-04 End Date:2026-05-06");
        verifyNoInteractions(dates);
    }

    @Test
    @DisplayName("should leave out the end date of a long-term medication")
    void shouldOmitEndDate_forLongTermMedication() {
        String text = EctDisplayRxController.preferenceDates(dates, medication(true, null, day(2026, 5, 6)),
                Locale.CANADA, prefs(null, "on"));

        assertThat(text).isEmpty();
    }

    @Test
    @DisplayName("should read an imported medication's start through CDS and show a missing end as Unknown")
    void shouldUseCdsStartAndUnknownEnd_forImportedMedication() {
        RxPrescriptionData.Prescription medication = medication(false, "Current", null);
        when(medication.getDrugId()).thenReturn(9);
        when(dates.medicationStart(9, medication.getRxDate(), false).display()).thenReturn("2026");

        String text = EctDisplayRxController.preferenceDates(dates, medication, Locale.CANADA, prefs("on", "on"));

        assertThat(text).isEqualTo(" Start Date:2026 End Date:Unknown");
    }

    @Test
    @DisplayName("should show an imported medication's recorded end date")
    void shouldShowRecordedEnd_forImportedMedicationWithEndDate() {
        RxPrescriptionData.Prescription medication = medication(false, "Current", day(2026, 5, 6));

        String text = EctDisplayRxController.preferenceDates(dates, medication, Locale.CANADA, prefs("off", "on"));

        assertThat(text).isEqualTo(" End Date:2026-05-06");
    }
}
