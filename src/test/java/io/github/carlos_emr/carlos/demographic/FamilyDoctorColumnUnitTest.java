/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.model.Demographic;

/**
 * The rule the Master Record save and a PHS/STAR patient update share for the family doctor the
 * column already holds: carried over beside the referral doctor being written while the column
 * still holds both, and left out when it does not.
 */
@Tag("unit")
@Tag("demographic")
@DisplayName("FamilyDoctorColumn")
class FamilyDoctorColumnUnitTest {

    /** 45 characters: with the 33 of {@code <family_doc>FAKE,Doc</family_doc>}, 78 of the column's 80. */
    private static final String REFERRAL = "<rdohip>654321</rdohip><rd>FAKE-REF, Pat</rd>";

    @Test
    void shouldReturnTheStoredElement_whenItFitsBesideTheReferralDoctor() {
        String stored = "<rdohip>123456</rdohip><rd>FAKE, Old</rd><family_doc>FAKE,Doc</family_doc>";

        assertThat(FamilyDoctorColumn.storedFamilyDoctorElement(stored, REFERRAL))
                .isEqualTo("<family_doc>FAKE,Doc</family_doc>");
    }

    @Test
    void shouldReturnNothing_whenTheColumnHoldsNoFamilyDoctor() {
        assertThat(FamilyDoctorColumn.storedFamilyDoctorElement(null, REFERRAL)).isEmpty();
        assertThat(FamilyDoctorColumn.storedFamilyDoctorElement("", REFERRAL)).isEmpty();
        assertThat(FamilyDoctorColumn.storedFamilyDoctorElement("<rdohip>1</rdohip><rd>FAKE, Old</rd>", REFERRAL))
                .isEmpty();
    }

    @Test
    void shouldKeepTheElement_whenTheColumnIsExactlyFull() {
        String element = elementFilling(Demographic.FAMILY_DOCTOR_MAX_LENGTH - REFERRAL.length());

        assertThat(FamilyDoctorColumn.storedFamilyDoctorElement(element, REFERRAL)).isEqualTo(element);
        assertThat(REFERRAL.length() + element.length()).isEqualTo(Demographic.FAMILY_DOCTOR_MAX_LENGTH);
    }

    @Test
    void shouldLeaveTheElementOut_whenItNoLongerFitsBesideTheReferralDoctor() {
        String element = elementFilling(Demographic.FAMILY_DOCTOR_MAX_LENGTH - REFERRAL.length() + 1);

        assertThat(FamilyDoctorColumn.storedFamilyDoctorElement(element, REFERRAL)).isEmpty();
    }

    @Test
    void shouldCountCharactersNotUtf16Units_forNamesOutsideTheBasicPlane() {
        // Each of these is one character in the column but two UTF-16 units in Java.
        String supplementary = "\uD840\uDC0B";
        String open = "<family_doc>";
        String close = "</family_doc>";
        int room = Demographic.FAMILY_DOCTOR_MAX_LENGTH - REFERRAL.length() - open.length() - close.length();
        String element = open + supplementary.repeat(room) + close;

        assertThat(element.length()).isGreaterThan(Demographic.FAMILY_DOCTOR_MAX_LENGTH - REFERRAL.length());
        assertThat(FamilyDoctorColumn.storedFamilyDoctorElement(element, REFERRAL)).isEqualTo(element);
    }

    @Test
    void shouldFit_whenTheValueHoldsNoMoreCharactersThanTheColumn() {
        int max = Demographic.FAMILY_DOCTOR_MAX_LENGTH;

        assertThat(FamilyDoctorColumn.fits("F".repeat(max))).isTrue();
        assertThat(FamilyDoctorColumn.fits("F".repeat(max + 1))).isFalse();
        // Two UTF-16 units each, one character each to the database.
        assertThat(FamilyDoctorColumn.fits("\uD840\uDC0B".repeat(max))).isTrue();
    }

    /** A {@code <family_doc>} element of exactly {@code length} characters. */
    private static String elementFilling(int length) {
        String open = "<family_doc>";
        String close = "</family_doc>";
        return open + "F".repeat(length - open.length() - close.length()) + close;
    }
}
