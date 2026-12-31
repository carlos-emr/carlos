/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@Tag("demographic")
class DemographicFormInputUnitTest {

    private final List<String> errors = new ArrayList<>();

    @Test
    void shouldStoreNoMiddleNames_forTheWordNull() {
        assertThat(DemographicFormInput.middleNames(" null ")).isEmpty();
        assertThat(DemographicFormInput.middleNames(null)).isEmpty();
        assertThat(DemographicFormInput.middleNames(" Anne Marie ")).isEqualTo("Anne Marie");
    }

    @ParameterizedTest
    @CsvSource({"2026,2,9,2026-02-09", "' 2024 ',02,29,2024-02-29"})
    void shouldReadTheDate_fromItsThreeBoxes(String year, String month, String day, String expected) {
        assertThat(DemographicFormInput.date(year, month, day, "FAKE date", errors)).isEqualTo(expected);
        assertThat(errors).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"2026,2,31", "2026,13,1", "2026,1,0", "0000,1,1", "26,1,1", "2026,jan,1", "+202,1,1"})
    void shouldNameTheDate_whenThereIsNoSuchDay(String year, String month, String day) {
        assertThat(DemographicFormInput.date(year, month, day, "FAKE date", errors)).isNull();
        assertThat(errors).containsExactly("FAKE date is not a valid calendar date.");
    }

    @ParameterizedTest
    @CsvSource({"'',2,9", "2026,' ',9", "2026,2,"})
    void shouldReadNoDate_whenABoxIsEmpty(String year, String month, String day) {
        assertThat(DemographicFormInput.date(year, month, day, "FAKE date", errors)).isNull();
        assertThat(errors).isEmpty();
    }
}
