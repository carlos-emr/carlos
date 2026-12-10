/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneReading;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import java.util.Arrays;
import java.util.regex.Pattern;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The reviewed corrections from public sources ({@code scripts/fixtures/phone/public-source-corrections.json},
 * on the class path as {@code phone/public-source-corrections.json}): each has a source, each correction is in
 * the stored form, none overrides what the rules already make of the stored value, and a lookup matches only
 * the exact stored value.
 */
@Tag("unit")
@DisplayName("public-source phone corrections")
class PublicSourceCorrectionsUnitTest {

    /** The stored form's grammar, verbatim. */
    private static final Pattern GRAMMAR = Pattern.compile(
            "\\+(?:1[2-9][0-9]{2}[2-9][0-9]{6}|1310[0-9]{4}|[2-9][0-9]{6,14})(?:;ext=[0-9]{1,10})?");

    @Test
    @DisplayName("the file holds only the eleven reviewed corrections, each with its source")
    void shouldHoldOnlyReviewedCorrections_inTheFile() {
        PublicSourceCorrections corrections = PublicSourceCorrections.load();
        assertThat(corrections.entries()).hasSize(11);
        SoftAssertions softly = new SoftAssertions();
        for (PublicSourceCorrections.Entry entry : corrections.entries()) {
            String name = entry.table() + " " + entry.key() + " " + entry.field();
            PublicSourceCorrections.Correction correction = entry.correction();
            softly.assertThat(correction.source()).as(name + ": source").startsWith("https://");
            softly.assertThat(correction.error()).as(name + ": error").isNotBlank();
            softly.assertThat(correction.checkedOn()).as(name + ": checked on").isEqualTo("2026-12-10");
            softly.assertThat(GRAMMAR.matcher(correction.corrected()).matches()).as(name + ": stored form").isTrue();
            softly.assertThat(PhoneNumber.isStoredShape(correction.corrected())).as(name + ": stored shape").isTrue();
            for (String areaCode : Arrays.asList("604", null)) {
                PhoneReading rules = PhoneNumberParser.takeOut(entry.stored(),
                        new PhoneReadContext(PhoneFieldKind.PHONE, PhoneRoute.CONVERSION, null, null, areaCode));
                softly.assertThat(rules.number().stored()).as(name + ": the rules alone, area code " + areaCode)
                        .isNotEqualTo(correction.corrected());
            }
            softly.assertThat(corrections.find(entry.table(), entry.key(), entry.field(), entry.stored()))
                    .as(name + ": found by its own key").contains(correction);
        }
        softly.assertAll();
    }

    @Test
    @DisplayName("a correction is found only for the exact stored value")
    void shouldMatchOnlyTheExactStoredValue_whenLookingUpACorrection() {
        PublicSourceCorrections corrections = PublicSourceCorrections.load();
        assertThat(corrections.find("professionalSpecialists", "9038", "phone", "604-682344"))
                .hasValueSatisfying(c -> assertThat(c.corrected()).isEqualTo("+16046822344"));
        assertThat(corrections.find("professionalSpecialists", "9038", "phone", "604-682-2344")).isEmpty();
        assertThat(corrections.find("professionalSpecialists", "9038", "phone", " 604-682344")).isEmpty();
        assertThat(corrections.find("professionalSpecialists", "9038", "fax", "604-682344")).isEmpty();
        assertThat(corrections.find("billingreferral", "9038", "phone", "604-682344")).isEmpty();
        assertThat(corrections.find("billingreferral", "5788", "phone", "250-3700-8000")).isEmpty();
        assertThat(corrections.find("billingreferral", "05788", "phone", "250-3700-8000")).isPresent();
        assertThat(corrections.find("professionalSpecialists", "3692", "phone", null)).isEmpty();
    }
}
