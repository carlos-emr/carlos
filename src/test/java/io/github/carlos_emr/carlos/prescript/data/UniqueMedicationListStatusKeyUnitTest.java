/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.model.Drug;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link UniqueMedicationList#statusKey(Drug, boolean, boolean)}.
 */
@DisplayName("Medication row status keys")
@Tag("unit")
@Tag("rx")
class UniqueMedicationListStatusKeyUnitTest {

    private static Date daysAgo(long days) {
        return Date.from(LocalDate.now().minusDays(days).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static Drug activeDrug() {
        Drug drug = new Drug();
        drug.setLongTerm(true);
        drug.setRxDate(daysAgo(10));
        drug.setArchived(false);
        return drug;
    }

    @Test
    void shouldReturnVoided_whenOrderIsEnteredInError() {
        Drug drug = activeDrug();
        drug.setArchived(true);
        drug.setArchivedReason("enteredInError");

        assertThat(UniqueMedicationList.statusKey(drug, false, false)).isEqualTo("VOIDED");
    }

    @Test
    void shouldReturnArchived_whenArchivedWithoutVoidReason() {
        Drug drug = activeDrug();
        drug.setArchived(true);
        drug.setArchivedReason("discontinued");

        assertThat(UniqueMedicationList.statusKey(drug, false, false)).isEqualTo("ARCHIVED");
    }

    @ParameterizedTest
    @CsvSource({
            "SUSPENDED,SUSPENDED",
            "NEW,NEW",
            "HISTORICAL,HISTORICAL",
            "CURRENT,CURRENT",
            "UNKNOWN,UNKNOWN_IMPORTED"
    })
    void shouldMapImportedStatus_forCdsCurrentnessValues(String currentness, String expected) {
        Drug drug = activeDrug();
        drug.setCdsCurrentness(currentness);

        assertThat(UniqueMedicationList.statusKey(drug, false, false)).isEqualTo(expected);
    }

    @Test
    void shouldReturnUncertain_whenEndDateMatchesStartWithoutDuration() {
        Drug drug = activeDrug();
        Date start = daysAgo(30);
        drug.setRxDate(start);
        drug.setEndDate(start);
        drug.setLongTerm(false);
        drug.setDuration(null);

        assertThat(UniqueMedicationList.statusKey(drug, false, false)).isEqualTo("UNCERTAIN");
    }

    @Test
    void shouldReturnInactive_forNonNoteExpiredMedication() {
        Drug drug = activeDrug();
        drug.setLongTerm(false);
        drug.setRxDate(daysAgo(30));
        drug.setEndDate(daysAgo(5));
        drug.setDuration("25");

        assertThat(UniqueMedicationList.statusKey(drug, false, false)).isEqualTo("INACTIVE");
        assertThat(UniqueMedicationList.statusKey(drug, false, true)).isNull();
    }

    @Test
    void shouldReturnNull_forActiveNonImportedMedication() {
        Drug drug = activeDrug();

        assertThat(UniqueMedicationList.statusKey(drug, false, false)).isNull();
    }
}
