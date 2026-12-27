/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the text of every {@link SigClarification}: the prescription card shows these messages, and
 * they were the {@code SigVocabulary.CLARIFY_*} constants before the enum, so a change to one is a
 * change a prescriber sees and must be made on purpose.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigClarification messages")
class SigClarificationUnitTest {

    static Stream<Arguments> messages() {
        return Stream.of(
                Arguments.of(SigClarification.OD,
                        "OD can mean right eye or once daily. Write the intended site and frequency before calculating the quantity."),
                Arguments.of(SigClarification.SEPARATE_EYES,
                        "Enter separate directions for different doses or sites. For equal eye doses, write the number of drops per eye."),
                Arguments.of(SigClarification.ALLOCATION,
                        "Check that the total drop count equals the sum of the doses for both eyes."),
                Arguments.of(SigClarification.FREQUENCY,
                        "Write one supported administration frequency for each dosing step."),
                Arguments.of(SigClarification.TAPER,
                        "Write the dose, frequency and duration for every dosing step before calculating the quantity."),
                Arguments.of(SigClarification.COURSE,
                        "Check that the total drop count agrees with the dose and course duration."),
                Arguments.of(SigClarification.DISPENSING,
                        "Check the written dispensing quantity against the dose and course duration."),
                Arguments.of(SigClarification.REVERSED_BOUNDS,
                        "The entered maximum dose is below the minimum. Review the written range."));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("messages")
    void shouldKeepTheMessageAsWritten_forEachClarification(SigClarification clarification, String expected) {
        assertThat(clarification.message()).isEqualTo(expected);
    }

    @Test
    void shouldPinEveryConstant_forTheWholeEnum() {
        assertThat(messages().map(arguments -> arguments.get()[0]))
                .containsExactlyInAnyOrder((Object[]) SigClarification.values());
    }

    @Test
    void shouldBlockDisjunctiveEyeSites_andPreserveEachAffectedEyeBehaviour() {
        ProductContext eyeDrops = ProductContext.ofForm("OPHTHALMIC SOLUTION");

        ParsedSig osOrOd = SigParser.parse("1 drop OS or OD BID x 7 days", eyeDrops);
        assertThat(osOrOd.suggestedQuantity()).isZero();
        assertThat(osOrOd.saveBlocker()).isEqualTo(SigClarification.SEPARATE_EYES);

        ParsedSig leftOrRight = SigParser.parse("1 drop in the left or right eye BID x 7 days", eyeDrops);
        assertThat(leftOrRight.suggestedQuantity()).isZero();
        assertThat(leftOrRight.saveBlocker()).isEqualTo(SigClarification.SEPARATE_EYES);

        ParsedSig twoDosesOr = SigParser.parse("1 drop OS BID x 7 days or OD 1 drop TID x 7 days", eyeDrops);
        assertThat(twoDosesOr.suggestedQuantity()).isZero();
        assertThat(twoDosesOr.saveBlocker()).isEqualTo(SigClarification.SEPARATE_EYES);

        ParsedSig eachAffected = SigParser.parse("1 drop in each affected eye BID x 7 days",
                ProductContext.ofForm("DROPS"));
        assertThat(eachAffected.suggestedQuantity()).isZero();
        assertThat(eachAffected.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);
        assertThat(eachAffected.saveBlocker()).isNull();
    }

    @ParameterizedTest(name = "{0} — {1}")
    @CsvSource(delimiter = '|', value = {
        "TABLET                | 1 tab OD BID x 7 days",
        "TABLET                | 1 tab BID O.D. x 7 days",
        "TABLET                | 1 tab OD, same day each week x 4 weeks",
        "TABLET                | 1 tab BID TID x 7 days (od)",
        "TABLET                | 1 tab BID TID x 7 days",
        "CAPSULE               | 1 cap od twice daily x 7 days",
        "PATCH                 | Apply 1 patch OD BID x 7 days",
        "NASAL SPRAY           | 1 spray OD BID x 7 days",
        "OTIC SOLUTION         | 1 drop OD BID x 7 days",
        "ORAL DROPS            | 1 drop OD BID x 7 days",
        "DROPS                 | 1 drop PO OD BID x 7 days",
        "OPHTHALMIC SOLUTION   | 1 drop OD BID TID x 7 days",
        "OPHTHALMIC SOLUTION   | 1 drop OD in the morning and 1 drop OD at bedtime, TID x 7 days",
        "''                    | 1 tab OD TID x 7 days"
    })
    void shouldAskOnlyAboutFrequency_whenTheSameDoseHasConflictingRates(String form, String directions) {
        ParsedSig result = SigParser.parse(directions, ProductContext.ofForm(form));

        assertThat(result.saveBlocker()).isEqualTo(SigClarification.FREQUENCY);
        assertThat(result.clarifications()).containsExactly(SigClarification.FREQUENCY);
        assertThat(result.frequencyCode()).isEmpty();
        assertThat(result.suggestedQuantityText()).isEmpty();
        assertThat(result.suggestionSites()).isZero();
        assertThat(SigParser.lengthCoveredBy(directions, ProductContext.ofForm(form), BigDecimal.TEN)).isNull();
    }

    @ParameterizedTest(name = "{0} — {1}")
    @CsvSource(delimiter = '|', value = {
        "TABLET               | Take 1 tablet OD x 7 days",
        "CAPSULE              | Take 1 cap O.D. x 7 days",
        "ORAL SOLUTION        | 1 drop OD x 7 days",
        "ORAL DROPS           | 1 drop OD x 7 days",
        "NASAL DROPS          | 1 drop OD x 7 days",
        "OTIC SOLUTION        | 1 drop OD x 7 days",
        "DROPS                | 1 drop in the ear OD x 7 days",
        "DROPS                | 1 drop OD in the nose x 7 days",
        "DROPS                | 1 drop OD in the right nostril x 7 days",
        "DROPS                | 1 drop intranasally OD x 7 days",
        "DROPS                | 1 drop OD to the big toenail x 7 days",
        "DROPS                | 1 drop OD on the skin x 7 days",
        "DROPS                | 1 drop by mouth OD x 7 days"
    })
    void shouldReadOdAsDaily_whenTheFormOrDestinationRulesOutTheEye(String form, String directions) {
        ParsedSig result = SigParser.parse(directions, ProductContext.ofForm(form));

        assertThat(result.saveBlocker()).isNull();
        assertThat(result.route()).isNotEqualTo("OD");
        assertThat(result.frequencyCode()).isEqualTo("OD");
        assertThat(result.suggestedQuantity()).isEqualTo(7);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TABLET", "CAPSULE", "PATCH", "SUPPOSITORY", "NASAL SPRAY", "INHALER",
            "INJECTION", "INHALATION SOLUTION", "TEST STRIP", "POWDER", "CREAM", "INSERT", "PEN", "RING",
            "OVULE", "GUM", "SACHET"})
    void shouldWithholdAnIncompatibleDropDose_withoutAskingAboutEyes(String form) {
        ParsedSig result = SigParser.parse("1 drop OD x 7 days", ProductContext.ofForm(form));

        assertThat(result.saveBlocker()).isNull();
        assertThat(result.suggestedQuantity()).isZero();
        assertThat(result.route()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "DROPS", "SOLUTION", "OPHTHALMIC SOLUTION", "EYE DROPS", "OPHTHALMIC/OTIC DROPS"})
    void shouldAskAboutOd_onlyWhileBothReadingsArePossible(String form) {
        ProductContext product = ProductContext.ofForm(form);
        ParsedSig ambiguous = SigParser.parse("1 drop OD x 7 days", product);
        assertThat(ambiguous.saveBlocker()).isEqualTo(SigClarification.OD);
        assertThat(ambiguous.frequencyCode()).isEmpty();
        assertThat(ambiguous.suggestedQuantity()).isZero();

        ParsedSig scheduled = SigParser.parse("1 drop OD BID x 7 days", product);
        assertThat(scheduled.saveBlocker()).isNull();
        assertThat(scheduled.route()).isEqualTo("OD");
        assertThat(scheduled.frequencyCode()).isEqualTo("BID");
        assertThat(scheduled.suggestedQuantity()).isEqualTo(14);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 drop topically OD x 7 days", "1 drop OD x 7 days for severe ear pain"})
    void shouldStillAskAboutOd_whenNoOtherDestinationIsSpecified(String text) {
        ParsedSig result = SigParser.parse(text, ProductContext.ofForm("DROPS"));

        assertThat(result.saveBlocker()).isEqualTo(SigClarification.OD);
        assertThat(result.suggestedQuantity()).isZero();
    }

    @ParameterizedTest(name = "{0} — {1} — {2}")
    @CsvSource(delimiter = '|', value = {
        "''               | Insulin pen    | ''      | false",
        "DROPS            | Oral drops     | ''      | false",
        "SOLUTION         | ''             | NASAL   | false",
        "''               | Nasal drops    | ''      | false",
        "''               | ''             | ORAL    | false",
        "SOLUTION         | ''             | S02AA01 | false",
        "SOLUTION         | ''             | S01BA04 | true",
        "SOLUTION         | ''             | S03CA04 | true",
        "TABLET           | Eye vitamins   | S01EC01 | false",
        "TOPICAL SOLUTION | ''             | ''      | false",
        "LOTION           | ''             | ''      | false"
    })
    void shouldRespectCatalogAndProductName_whenDecidingWhetherToAskAboutOd(
            String form, String name, String hint, boolean ambiguous) {
        ProductContext product = new ProductContext(form, "", "", "", false, name, false, hint);
        ParsedSig result = SigParser.parse("1 drop OD x 7 days", product);

        assertThat(result.saveBlocker()).isEqualTo(ambiguous ? SigClarification.OD : null);
    }

    @ParameterizedTest(name = "{0} — {1}")
    @CsvSource(delimiter = '|', value = {
        "TABLET       | Take 1 tab OD                     | 14 | 14 | D",
        "TABLET       | Take 1 tab OD x 4 doses           | 4  | 4  | D",
        "TABLET       | 1 tab OD x 7 days then 2 tabs OD  | 21 | 14 | D",
        "TABLET       | Take 1 tab once weekly            | 2  | 2  | W",
        "TABLET       | Take 1 tab monthly                | 2  | 2  | M",
        "DROPS        | 1 drop OD BID                     | 14 | 7  | D",
        "ORAL DROPS   | 1 drop OD                         | 14 | 14 | D"
    })
    void shouldInferDurationOnlyFromTheResolvedRate(String form, String directions,
            BigDecimal supply, String length, String unit) {
        assertThat(SigParser.lengthCoveredBy(directions, ProductContext.ofForm(form), supply))
                .isEqualTo(new SigParser.Length(length, unit));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 drop by inhalation OD x 7 days", "1 drop OD alternating sites x 7 days"})
    void shouldRespectANonOcularRoute_evenOnGenericDrops(String text) {
        ParsedSig result = SigParser.parse(text, ProductContext.ofForm("DROPS"));

        assertThat(result.frequencyCode()).isEqualTo("OD");
        assertThat(result.route()).isNotEqualTo("OD");
        assertThat(result.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Take 1 tab OD once daily x 7 days", "1 tab OD x 3 days then 1 tab BID x 2 days",
            "Take 1 tab BID x 7 days. Check BP OD"})
    void shouldAllowRestatementsSeparateStepsAndMonitoring(String text) {
        assertThat(SigParser.parse(text, ProductContext.ofForm("TABLET")).saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2 puffs q4h 4 times daily maximum", "1 comprimé 3 fois par jour tous les jours"})
    void shouldWithholdAmbiguousCounts_withoutBlockingOnADailyQualifier(String text) {
        ParsedSig result = SigParser.parse(text, ProductContext.EMPTY);

        assertThat(result.suggestedQuantity()).isZero();
        assertThat(result.saveBlocker()).isNull();
    }
}
