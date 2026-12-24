/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
class ClinicDelimitedPhoneUnitTest {
    @Test
    void shouldKeepEntriesAndSeparators_inAClinicList() {
        Clinic clinic = new Clinic();
        String raw = "604-555-1234||(604) 555-9999";
        ReflectionTestUtils.setField(clinic, "clinicDelimPhone", raw);
        clinic.setClinicDelimPhone(clinic.getClinicDelimPhone());
        assertThat(ReflectionTestUtils.getField(clinic, "clinicDelimPhone")).isEqualTo(raw);
        clinic.setClinicDelimPhone("604-555-1234|(604) 555-0120|(604) 555-9999|");
        assertThat(ReflectionTestUtils.getField(clinic, "clinicDelimPhone"))
                .isEqualTo("604-555-1234|+16045550120|(604) 555-9999|");
        assertThat(clinic.getClinicDelimPhone()).isEqualTo("604-555-1234|604-555-0120|(604) 555-9999|");
    }

    @Test
    void shouldRetainWhitespaceAndNulls_whenFaxEntriesArePostedBack() {
        Clinic clinic = new Clinic();
        assertThat(clinic.getClinicDelimFax()).isNull();
        String raw = "|  |+16045550121||";
        ReflectionTestUtils.setField(clinic, "clinicDelimFax", raw);
        assertThat(clinic.getClinicDelimFax()).isEqualTo("||604-555-0121||");
        clinic.setClinicDelimFax(clinic.getClinicDelimFax());
        assertThat(ReflectionTestUtils.getField(clinic, "clinicDelimFax")).isEqualTo(raw);
        clinic.setClinicDelimFax("|");
        assertThat(clinic.getClinicDelimFax()).isEqualTo("|");
        clinic.setClinicDelimFax(null);
        assertThat(clinic.getClinicDelimFax()).isNull();
    }
}
