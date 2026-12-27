/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.model.clinical;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ClinicalFormColumn} bindings and numeric blank-to-null conversion
 * (issue #5693).
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("form")
@DisplayName("ClinicalFormColumn bindings")
class ClinicalFormColumnUnitTest {

    @Test
    void shouldStoreBlankAsNull_forNumericTextColumns() {
        AtomicReference<String> slot = new AtomicReference<>("initial");
        var column = ClinicalFormColumn.Text.<FormConsult>forNumericColumn(
                "billingreferral_no", form -> slot.get(), (form, value) -> slot.set(value));

        FormConsult entity = new FormConsult();
        column.writer().accept(entity, "");
        assertThat(column.reader().apply(entity)).isNull();

        column.writer().accept(entity, "   ");
        assertThat(column.reader().apply(entity)).isNull();

        column.writer().accept(entity, "0");
        assertThat(column.reader().apply(entity)).isEqualTo("0");

        column.writer().accept(entity, "123456");
        assertThat(column.reader().apply(entity)).isEqualTo("123456");
    }

    @Test
    void shouldReadAndWriteEachColumnKind_throughDirectAccessorLambdas() {
        AtomicReference<Byte> tick = new AtomicReference<>();
        AtomicReference<String> text = new AtomicReference<>();
        AtomicReference<Date> day = new AtomicReference<>();

        var checkboxCol = new ClinicalFormColumn.Checkbox<FormAlpha>("c_flag", f -> tick.get(), (f, v) -> tick.set(v));
        var textCol = new ClinicalFormColumn.Text<FormAlpha>("c_note", f -> text.get(), (f, v) -> text.set(v));
        var dayCol = new ClinicalFormColumn.Day<FormAlpha>("c_date", f -> day.get(), (f, v) -> day.set(v));

        FormAlpha entity = new FormAlpha();
        checkboxCol.writer().accept(entity, (byte) 1);
        textCol.writer().accept(entity, "FAKE note");
        Date sampleDate = new Date(1_700_000_000_000L);
        dayCol.writer().accept(entity, sampleDate);

        assertThat(checkboxCol.name()).isEqualTo("c_flag");
        assertThat(checkboxCol.reader().apply(entity)).isEqualTo((byte) 1);
        assertThat(textCol.reader().apply(entity)).isEqualTo("FAKE note");
        assertThat(dayCol.reader().apply(entity)).isEqualTo(sampleDate);
    }

    @Test
    void shouldExposeHeaderAccessorsAndNullSafety_forAllFourMappedSuperclasses() {
        Date created = new Date(1_700_000_000_000L);
        Date edited = new Date(1_700_000_100_000L);

        FormAlpha standard = new FormAlpha();
        assertThat(standard.getId()).isNull();
        standard.setDemographicNo(101);
        standard.setProviderNo(999998);
        standard.setFormCreated(created);
        standard.setFormEdited(edited);
        assertThat(standard.getDemographicNo()).isEqualTo(101);
        assertThat(standard.getProviderNo()).isEqualTo(999998);
        assertThat(standard.getFormCreated()).isEqualTo(created);
        assertThat(standard.getFormEdited()).isEqualTo(edited);

        FormPositionHazard providerless = new FormPositionHazard();
        assertThat(providerless.getId()).isNull();
        assertThat(providerless.providerNoValue()).isNull();
        providerless.setDemographicNo(102);
        providerless.setFormCreated(created);
        providerless.setFormEdited(edited);
        assertThat(providerless.getDemographicNo()).isEqualTo(102);
        assertThat(providerless.getFormCreated()).isEqualTo(created);
        assertThat(providerless.getFormEdited()).isEqualTo(edited);

        FormMentalHealthForm1 statutory = new FormMentalHealthForm1();
        assertThat(statutory.getId()).isNull();
        assertThat(statutory.demographicNoValue()).isNull();
        assertThat(statutory.providerNoValue()).isNull();
        statutory.setDemographicNo(103L);
        statutory.setFormCreated(created);
        statutory.setFormEdited(edited);
        assertThat(statutory.getDemographicNo()).isEqualTo(103L);
        assertThat(statutory.demographicNoValue()).isEqualTo(103);
        assertThat(statutory.getFormCreated()).isEqualTo(created);
        assertThat(statutory.getFormEdited()).isEqualTo(edited);

        FormDischargeSummary bigInt = new FormDischargeSummary();
        assertThat(bigInt.getId()).isNull();
        assertThat(bigInt.versionId()).isNull();
        assertThat(bigInt.demographicNoValue()).isNull();
        assertThat(bigInt.providerNoValue()).isNull();
        bigInt.setDemographicNo(104L);
        bigInt.setProviderNo(999998L);
        bigInt.setFormCreated(created);
        bigInt.setFormEdited(edited);
        assertThat(bigInt.getDemographicNo()).isEqualTo(104L);
        assertThat(bigInt.getProviderNo()).isEqualTo(999998L);
        assertThat(bigInt.getFormCreated()).isEqualTo(created);
        assertThat(bigInt.getFormEdited()).isEqualTo(edited);
        bigInt.bindHeader(104, null, created, edited);
        assertThat(bigInt.getProviderNo()).isEqualTo(0L);
    }
}
