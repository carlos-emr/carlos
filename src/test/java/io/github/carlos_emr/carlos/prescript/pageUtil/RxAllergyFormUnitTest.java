/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.model.Allergy;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The entries of the reaction form that are refused")
@Tag("unit")
@Tag("rx")
class RxAllergyFormUnitTest {

    private static String refusedField(String field, String value, Allergy original) {
        return Forms.of(RxAllergyForm.class, Map.of(field, value)).findRefusedField(original);
    }

    @Test
    void shouldRefuseNothing_whenOnlyTheNameIsSent() {
        assertThat(refusedField("name", "Latex", null)).isNull();
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({"startDate, 2024-02-29", "startDate, 2024-5-3", "startDate, 2024-05", "startDate, '2019 '",
            "ageOfOnset, 0", "ageOfOnset, 7", "ageOfOnset, 102", "ageOfOnset, ' '", "atc, J01C", "atc, ' '",
            "saveToken, 11111111-2222-3333-4444-555555555555", "saveToken, ''"})
    void shouldAcceptAnEntry_thatMeansOneThing(String field, String value) {
        assertThat(refusedField(field, value, null)).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"2024-02-30", "2024-04-31", "2023-02-29", "2024-13-45", "2024-00-10", "2024-05-00",
            "2024-13", "2024-00", "0000", "0000-05-01", "2024/02/15", "2024-", "20240215", "2024-05-1x", "abcd", "12"})
    void shouldRefuseAStartDate_thatIsNotOnTheCalendar(String startDate) {
        assertThat(refusedField("startDate", startDate, null)).isEqualTo("startDate");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"abc", "12y", "-1", "1.5", "1234"})
    void shouldRefuseAnAgeOfOnset_thatIsNotANumberOfYears(String ageOfOnset) {
        assertThat(refusedField("ageOfOnset", ageOfOnset, null)).isEqualTo("ageOfOnset");
    }

    @Test
    void shouldAcceptAnImportedAgeOfOnset_onlyWhenItIsLeftAlone() {
        Allergy imported = new Allergy();
        imported.setAgeOfOnset("40s");

        assertThat(refusedField("ageOfOnset", "40s", imported)).isNull();
        assertThat(refusedField("ageOfOnset", "50s", imported)).isEqualTo("ageOfOnset");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"J", "J01", "j01c", "J01CA0", "J01C'--", "<b>J01C</b>"})
    void shouldRefuseAnAtcCode_thatIsNotAClass(String atc) {
        assertThat(refusedField("atc", atc, null)).isEqualTo("atc");
    }

    @Test
    void shouldRefuseASaveToken_thatNoFormWasDrawnWith() {
        assertThat(refusedField("saveToken", "<script>", null)).isEqualTo("saveToken");
    }
}
