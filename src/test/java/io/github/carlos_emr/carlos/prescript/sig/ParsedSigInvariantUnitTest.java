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

import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.QuantityEligibility;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.prescript.util.SigOutputFormat;
import io.github.carlos_emr.carlos.prescript.util.SigPinnedInputs;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Invariants between the answers one {@link ParsedSig} gives, checked over every pinned input
 * ({@link SigPinnedInputs#all()}): the save blocker, the suggestion-site multiplier and the
 * suggested quantity come from one parse, so they cannot disagree.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("ParsedSig invariants over the pinned inputs")
class ParsedSigInvariantUnitTest {

    private static final String EYE_FORM = "OPHTHALMIC SOLUTION";
    /** An eye product whose quantity is typed in bottles: the prescriber's own quantity is kept. */
    private static final ProductContext TYPED_BOTTLE = new ProductContext(EYE_FORM, "", "", "bottle", "1", "", false);

    private final SigParser parser = SigParser.DEFAULT;

    /**
     * The save question the page shows ({@code RxUtil.eyeDirectionClarification}) is the save
     * blocker of the same parse, and that parse offers no multiplier while it blocks the save.
     */
    @Test
    @DisplayName("should offer no suggestion multiplier while saving is blocked")
    void shouldOfferNoSuggestion_whileSavingIsBlocked() {
        List<String> found = new ArrayList<>();
        for (SigOutputFormat.Case c : SigPinnedInputs.all()) {
            ParsedSig parsed = parser.parse(c.sig(), ProductContext.ofForm(c.form()));
            if (parsed.saveBlocker() != null && parsed.suggestionSites() != 0) {
                found.add(c.sig() + " | " + c.form() + " -> sites " + parsed.suggestionSites());
            }
            String shown = RxUtil.eyeDirectionClarification(c.sig(), c.form());
            String blocker = parsed.saveBlocker() == null ? null : parsed.saveBlocker().message();
            if (!Objects.equals(shown, blocker)) {
                found.add(c.sig() + " | " + c.form() + " -> shown " + shown + ", parsed " + blocker);
            }
        }

        assertThat(found).as("inputs whose save blocker and suggestion multiplier disagree").isEmpty();
    }

    /**
     * A taper whose second step is an amount in units, on an eye product: the save question and
     * the multiplier are both answered by the one parse. Its reading of the whole directions still
     * lists another question (one frequency per step) among its clarifications; the save blocker is
     * the single answer to whether the directions may be saved.
     */
    @Test
    @DisplayName("should answer the save question from the parse for a step in units on an eye product")
    void shouldAnswerTheSaveQuestionFromTheParse_forAStepInUnitsOnAnEyeProduct() {
        String sig = "Take 1 tab po daily x 7 days then 20 units SC daily x 7 days | po | OD | 14";
        ParsedSig parsed = parser.parse(sig, ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(parsed.saveBlocker()).isEqualTo(SigClarification.TAPER);
        assertThat(parsed.suggestionSites()).isZero();
        assertThat(RxUtil.eyeDirectionClarification(sig, "OPHTHALMIC SOLUTION"))
                .isEqualTo(SigClarification.TAPER.message());
    }

    @Test
    @DisplayName("should suggest a quantity only with a dose, a frequency and a course")
    void shouldSuggestAQuantity_onlyWithDoseFrequencyAndCourse() {
        List<String> found = new ArrayList<>();
        for (SigOutputFormat.Case c : SigPinnedInputs.all()) {
            ParsedSig parsed = parser.parse(c.sig(), productContext(c));
            if (parsed.suggestedQuantity() == null || parsed.suggestedQuantity() <= 0) {
                continue;
            }
            List<String> broken = new ArrayList<>();
            if (parsed.maxDose().isZero()) {
                broken.add("no dose");
            }
            if (parsed.frequencyCode().isEmpty()) {
                broken.add("no frequency");
            }
            if (!parsed.durationSpecifiedByUser()) {
                broken.add("no written course");
            }
            if (!parsed.clarifications().isEmpty()) {
                broken.add("a clarification");
            }
            if (parsed.eligibility() != QuantityEligibility.CALCULABLE) {
                broken.add("eligibility " + parsed.eligibility());
            }
            if (parsed.saveBlocker() != null) {
                broken.add("a save blocker");
            }
            if (!broken.isEmpty()) {
                found.add(c.sig() + " | " + c.form() + " -> " + broken);
            }
        }

        assertThat(found).as("inputs with a suggested quantity that lacks a dose, frequency or course").isEmpty();
    }

    /**
     * The save blocker depends on the directions, the drug form and the strength, and on nothing
     * else in the product context: for every pinned input it is the same under the full product
     * and prescription context (typed dispense unit, quantity, route, custom note) as under the
     * drug form and the dosage alone.
     */
    @Test
    @DisplayName("should read the same save blocker under the full context as under the form and strength alone")
    void shouldReadTheSameSaveBlocker_forTheFullContextAndTheFormAndStrengthAlone() {
        List<String> found = new ArrayList<>();
        for (SigOutputFormat.Case c : SigPinnedInputs.all()) {
            SigClarification full = parser.parse(c.sig(), productContext(c)).saveBlocker();
            ProductContext formAndStrength = new ProductContext(
                    nullToEmpty(c.form()), nullToEmpty(c.dosage()), "", "", "", "", false);
            SigClarification expected = parser.parse(c.sig(), formAndStrength).saveBlocker();
            if (full != expected) {
                found.add(c.sig() + " | " + c.form() + " | " + c.dosage() + " | " + c.unitName()
                        + " -> full " + full + ", form and strength " + expected);
            }
        }

        assertThat(found).as("inputs whose save blocker depends on more than the form and strength").isEmpty();
    }

    /**
     * Documented contract, not an accident: the parse reads a mass dose by the product strength, so
     * the save blocker read from it depends on the strength. With a 500 mg strength a 1 mcg step is
     * no dose a tablet can give, the steps are not a taper and saving is blocked; with the form
     * alone ({@code RxUtil.eyeDirectionClarification} asks that way) the amount is read as written
     * and nothing blocks the save.
     */
    @Test
    @DisplayName("should depend on the strength by contract for a mass dose in a taper step")
    void shouldBlockByTheStrengthContract_forAMassDoseTheStrengthCannotGive() {
        String sig = "1 mcg in the affected eye weekly x 10 days then 1 tab daily x 7 days";

        assertThat(parser.parse(sig, new ProductContext("TABLET", "500.0mg", "", "", "", "", false)).saveBlocker())
                .isEqualTo(SigClarification.TAPER);
        assertThat(parser.parse(sig, ProductContext.ofForm("TABLET")).saveBlocker()).isNull();
    }

    @Test
    @DisplayName("should not block an agreeing course drop count beside a typed dispense unit")
    void shouldNotBlockAnAgreeingCourseCount_withATypedDispenseUnit() {
        String sig = "Instill 1 drop OU BID x 7 days (28 drops)";
        ParsedSig typed = parser.parse(sig, TYPED_BOTTLE);
        // TYPED_BOTTLE carries no strength, so the same context without the unit is the form alone.
        ParsedSig withoutUnit = parser.parse(sig, ProductContext.ofForm(EYE_FORM));

        assertThat(withoutUnit.saveBlocker()).isNull();
        assertThat(typed.saveBlocker()).isNull();
        assertThat(typed.suggestionSites()).isEqualTo(withoutUnit.suggestionSites()).isEqualTo(2);
    }

    @Test
    @DisplayName("should not block a readable eye taper beside a typed dispense unit")
    void shouldNotBlockAReadableEyeTaper_withATypedDispenseUnit() {
        String sig = "Instill 1 drop OU BID x 7 days, then 1 drop OU daily x 7 days";
        ParsedSig typed = parser.parse(sig, TYPED_BOTTLE);
        // TYPED_BOTTLE carries no strength, so the same context without the unit is the form alone.
        ParsedSig withoutUnit = parser.parse(sig, ProductContext.ofForm(EYE_FORM));

        assertThat(withoutUnit.saveBlocker()).isNull();
        assertThat(typed.saveBlocker()).isNull();
        assertThat(typed.suggestionSites()).isEqualTo(withoutUnit.suggestionSites());
    }

    @Test
    @DisplayName("should keep blocking beside a typed dispense unit what the drug form alone blocks")
    void shouldKeepTheSaveBlocked_withATypedDispenseUnit() {
        String disagreeingCount = "Instill 1 drop OU BID x 7 days (20 drops)";
        String unreadableTaper = "Instill 1 drop OU BID x 7 days, then 1 drop OU daily";

        assertThat(parser.parse(disagreeingCount, ProductContext.ofForm(EYE_FORM)).saveBlocker())
                .isEqualTo(SigClarification.COURSE);
        assertThat(parser.parse(disagreeingCount, TYPED_BOTTLE).saveBlocker()).isEqualTo(SigClarification.COURSE);
        assertThat(parser.parse(unreadableTaper, ProductContext.ofForm(EYE_FORM)).saveBlocker())
                .isEqualTo(SigClarification.TAPER);
        assertThat(parser.parse(unreadableTaper, TYPED_BOTTLE).saveBlocker()).isEqualTo(SigClarification.TAPER);
        assertThat(parser.parse(unreadableTaper, TYPED_BOTTLE).suggestionSites()).isZero();
    }

    /** The product and prescription fields of a pinned input, as {@code SigOutputFormat} records them. */
    private static ProductContext productContext(SigOutputFormat.Case c) {
        return new ProductContext(
                nullToEmpty(c.form()), nullToEmpty(c.dosage()), nullToEmpty(c.unit()), nullToEmpty(c.unitName()),
                c.quantity() == null || c.quantity().isEmpty() ? "0" : c.quantity(),
                nullToEmpty(c.route()), c.customNote());
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
