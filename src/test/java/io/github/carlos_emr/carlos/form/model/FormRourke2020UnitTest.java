/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.model;

import java.util.Properties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class FormRourke2020UnitTest {
    static Properties recordProperties() {
        Properties values = new Properties();
        values.setProperty("provider_no", "999998");
        values.setProperty("demographic_no", "1");
        values.setProperty("formCreated", "14/10/2026");
        return values;
    }

    @ParameterizedTest
    @CsvSource(value = {"x|", "|x", "|"}, delimiter = '|', nullValues = "", emptyValue = "")
    void shouldPreserveSexMarkers_whenConvertingToPrintProperties(String male, String female) {
        Properties values = recordProperties();
        values.setProperty("c_male", male == null ? "" : male);
        values.setProperty("c_female", female == null ? "" : female);
        assertThat(new FormRourke2020(values).toProperties())
                .containsEntry("c_male", values.getProperty("c_male"))
                .containsEntry("c_female", values.getProperty("c_female"));
    }

    @Test
    void shouldRetainImmunizationNotes_whenSavingAndRedisplayingAllPages() {
        Properties values = recordProperties();
        values.setProperty("p3_immunization", "Page III note\nsecond line <&>");
        values.setProperty("p4_immunization", "Page IV note");
        Properties saved = new FormRourke2020(values).toProperties();
        assertThat(saved).containsEntry("p3_immunization", values.getProperty("p3_immunization"))
                .containsEntry("p4_immunization", values.getProperty("p4_immunization"));
        FormRourke2020 imported = new FormRourke2020(values);
        imported.setP3Immunization(null);
        imported.setP4Immunization(null);
        assertThat(imported.toProperties()).containsEntry("p3_immunization", "").containsEntry("p4_immunization", "");
    }

    @Test
    void shouldKeepRotavirusDosesSeparate_whenProjectingGuideVProperties() {
        Properties values = recordProperties();
        values.setProperty("p5_1InjeRota", "first");
        values.setProperty("p5_2InjeRota", "second");
        values.setProperty("p5_3InjeRota", "third");
        FormRourke2020 stored = new FormRourke2020(values);

        assertThat(stored.toProperties())
                .containsEntry("p5_1InjeRota", "first")
                .containsEntry("p5_2InjeRota", "second")
                .containsEntry("p5_3InjeRota", "third");

        stored.setP5_3InjeRota(null);
        assertThat(stored.toProperties())
                .containsEntry("p5_2InjeRota", "second")
                .containsEntry("p5_3InjeRota", "");
    }

    @Test
    void shouldPrintBlankFields_whenStoredColumnsAreNull() {
        // A record loaded with NULL text, date and edit-time columns used to fail the whole Print
        // (Properties.setProperty rejects null); each prints as a blank field, as Rourke 2017 does.
        FormRourke2020 stored = new FormRourke2020(recordProperties());
        stored.setCMale(null);
        stored.setP5_1CommentsOther(null);
        stored.setFormCreated(null);
        stored.setFormEdited(null);
        stored.setC_APGAR1min(null);
        stored.setC_APGAR5min(null);

        Properties printed = stored.toProperties();

        assertThat(printed)
                .containsEntry("c_male", "")
                .containsEntry("p5_1CommentsOther", "")
                .containsEntry("formCreated", "")
                .containsEntry("formEdited", "")
                // A NULL Integer column too: blank, never the text "null".
                .containsEntry("c_APGAR1min", "")
                .containsEntry("c_APGAR5min", "")
                .containsEntry("provider_no", "999998");
    }
}
