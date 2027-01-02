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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("prescription")
class SigInterpretationUnitTest {

    @Test
    void shouldKeepTheSameCourse_whenAtOnceNamesAnAdministrationLimit() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye BID x 1 day";
        for (String cap : List.of("Maximum 2 drops at once", "Max 2 drops all at once",
                "Max 2 drops at\u00a0once", "Max 2 drops ALL\u202fAT\u00a0ONCE",
                "Max 1 drop per eye AT\tONCE", "Max 2 drops per eye per day, 2 at once")) {
            assertCompatible(course, cap, drops);
        }
        assertExcess(course, "Max 1 drop at once", drops, SigClarification.COURSE);
        String tablets = "2 tablets BID x 1 day. Max 4 tablets per day, 1 at once";
        assertThat(SigParser.parse(tablets, ProductContext.EMPTY).noQuantityReason())
                .isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(SigParser.parse("2 tablets at once BID x 1 day", ProductContext.EMPTY)
                .suggestedQuantity()).isEqualTo(4);
    }

    @Test
    void shouldLeaveOnceWithTheSchedule_whenItIsBareOrHyphenated() {
        for (String frequency : List.of("ONCE", "once-daily", "once-a-day")) {
            SigTokens tokens = SigLexer.tokenize("Max 2 tablets " + frequency);
            var limit = new SigPhraseScan(tokens, ProductForm.of("TABLET")).supplies.maximum(0);
            assertThat(tokens.at(limit.next()).word()).as(frequency).isEqualTo("once");
            assertThat(limit.phrase().days()).as(frequency).isNotEqualTo(SigPhrase.Maximum.ONE_DOSE);
        }
        for (String frequency : List.of("once daily", "once-daily", "once-a-day")) {
            String daily = "1 tablet BID x 1 day. Max 1 tablet " + frequency;
            ParsedSig answer = SigParser.parse(daily, ProductContext.ofForm("TABLET"));
            assertThat(answer.noQuantityReason()).as(frequency).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
            assertThat(answer.suggestedQuantityText()).isEmpty();
        }
    }

    @Test
    void shouldKeepAMeasuredDurationOrVolume_whenOnlyAnUnqualifiedMultiplierCanBeARefill() {
        ProductForm form = ProductForm.of("TABLET");
        for (String suffix : List.of(" days", " mL", "")) {
            SigTokens tokens = SigLexer.tokenize("#60 x 3" + suffix);
            var fill = new SigPhraseScan(tokens, form).supplies.dispensed(0);
            assertThat(fill.phrase().amount()).isEqualTo(ExactAmount.of(60));
            if (suffix.isEmpty()) {
                assertThat(tokens.isEnd(fill.next())).isTrue();
            } else {
                assertThat(tokens.at(fill.next()).word()).as(suffix).isEqualTo("x");
            }
        }
        assertThat(SigParser.parse("#60 x 3 days", ProductContext.EMPTY).duration()).isEqualTo("3");
    }

    @Test
    void shouldMatchTheWindowBeforeAndAfterWordJoining_whenTheSitePrecedesIt() {
        ProductForm form = ProductForm.of("OPHTHALMIC SOLUTION");
        for (String ending : List.of("per calendar day", "at once")) {
            String text = "Max 2 drops per eye " + ending;
            SigTokens tokens = SigLexer.tokenize(text);
            var joined = new SigPhraseScan(tokens, form).supplies.maximum(0);
            var separate = new ArrayList<>(tokens.asList());
            SigToken pair = separate.removeLast();
            int split = text.lastIndexOf(' ');
            String first = text.substring(pair.start(), split);
            String last = text.substring(split + 1);
            separate.add(new SigToken(SigToken.Kind.WORD, first, first, null, pair.start(), split, false));
            separate.add(new SigToken(SigToken.Kind.WORD, last, last, null, split + 1, text.length(), false));
            var unjoined = new SigPhraseScan(tokens.with(separate), form).supplies.maximum(0);
            assertThat(unjoined.next()).isEqualTo(separate.size());
            assertThat(unjoined.phrase()).isEqualTo(joined.phrase());
            assertThat(joined.phrase().scope().source().words()).isEqualTo(text);
        }
    }

    @Test
    void shouldQuestionOtherPhaseLabels_whenOnlyOneBelongsToTheMaximum() {
        String dose = "1 comprimé par jour pendant 2 jours. ";
        for (String limits : List.of("phase prévue. Max 2 comprimés par phase",
                "Max 2 comprimés par phase. phase inconnue", "Max 2 comprimés par jour. phase suivante")) {
            ParsedSig answer = SigParser.parse(dose + limits, ProductContext.EMPTY);
            assertThat(answer.unreadText()).as(limits).isEqualTo("phase");
            assertThat(answer.suggestedQuantityText()).isEmpty();
        }
    }

    @Test
    void shouldCompareCountedDropsPerEye_whenTheTimelineHasHalfDayBoundaries() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        var resolver = new ProductDoseResolver(drops, ProductForm.of(drops), ProductStrength.NONE,
                SigReading.EMPTY, doubt -> {});
        var validator = new MaximumDoseValidator(resolver);
        var site = new Site(Site.Organ.EYE, 2, Site.Side.EACH);
        Dose drop = Dose.of(ExactAmount.ONE, ExactAmount.ONE, DoseUnit.DROP, false);
        var dose = new SigReading.TimedDose(drop, Schedule.once(), site, false);
        var step = new SigReading.Step(List.of(dose), null, 1, null, false, null);
        var units = List.of(new UnitCount(ExactAmount.ONE, ExactAmount.ONE));
        ExactAmount noon = ExactAmount.fraction(1, 2);
        ExactAmount end = ExactAmount.fraction(5, 2);
        var spans = List.of(new MaximumDoseValidator.StepSpan(step, ExactAmount.ZERO, ExactAmount.ZERO, units),
                new MaximumDoseValidator.StepSpan(step, noon, noon, units),
                new MaximumDoseValidator.StepSpan(step, end, end, units));
        // The first two events share a window. The third follows two days later.
        for (int count : List.of(1, 2)) {
            String cap = "Max " + count + " drops per eye per day";
            var limit = new SigPhraseScan(SigLexer.tokenize(cap), ProductForm.of(drops)).supplies.maximum(0);
            assertThat(validator.checkCourse(spans, end, limit.phrase(), null))
                    .isEqualTo(count == 1 ? SigDoubt.OVER_MAXIMUM : null);
        }
    }

    @Test
    void shouldRefuseAnUnallocatedSiteLimit_whenValidatingAnIncompleteTimeline() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        var resolver = new ProductDoseResolver(drops, ProductForm.of(drops), ProductStrength.NONE,
                SigReading.EMPTY, doubt -> {});
        var validator = new MaximumDoseValidator(resolver);
        var scope = new SigPhrase.Maximum.Scope(Site.Organ.EYE, false,
                new SigText.Span(0, 26, "Max 1 drop per eye per day"));
        var limit = new SigPhrase.Maximum(ExactAmount.ONE, DoseUnit.DROP, 1, false, false, scope);
        Dose drop = Dose.of(ExactAmount.ONE, ExactAmount.ONE, DoseUnit.DROP, false);
        Schedule once = Schedule.once();
        for (var dose : List.of(
                new SigReading.TimedDose(drop, once, null, false),
                new SigReading.TimedDose(drop, once, new Site(Site.Organ.EAR, 1, Site.Side.RIGHT), false),
                new SigReading.TimedDose(drop, once, new Site(Site.Organ.EYE, Site.UNKNOWN, Site.Side.UNSTATED), false),
                new SigReading.TimedDose(drop, once, new Site(Site.Organ.EYE, 2, Site.Side.BOTH), true))) {
            var step = new SigReading.Step(List.of(dose), null, 1, null, false, null);
            assertThat(validator.check(step, List.of(new UnitCount(ExactAmount.ONE, ExactAmount.ONE)), limit, null))
                    .isEqualTo(SigDoubt.MAXIMUM_NOT_COMPARABLE);
        }
    }

    @Test
    void shouldRetainBothDenominators_whenASecondLimitOrPostfixCountIsPresent() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String base = "1 drop per eye BID x 1 day";
        for (String limit : List.of("2 drops maximum per eye per day", "Max 2 drops per eye per course",
                "Max 2 drops per eye per phase", "Max 2 drops per eye per calendar day")) {
            assertThat(SigParser.parse(base + ". " + limit, drops).suggestedQuantity()).as(limit).isEqualTo(4);
        }
        assertThat(SigParser.parse(base + ". Max 1 tablet per eye per day", drops).noQuantityReason())
                .isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
        assertThat(SigParser.parse(base + ". Max 2 drops per ear per day", drops).unreadText())
                .isEqualTo("Max 2 drops per ear per day");
        String tablets = "1 tablet daily x 2 days then 2 on day 3. 2 tablets maximum per phase";
        assertThat(SigParser.parse(tablets, ProductContext.EMPTY).suggestedQuantity()).isEqualTo(4);
        assertThat(SigParser.parse(tablets + ". Max 3 tablets per course", ProductContext.EMPTY)
                .noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(SigParser.parse(tablets + ". Max 4 tablets per course", ProductContext.EMPTY)
                .suggestedQuantity()).isEqualTo(4);
        assertThat(SigParser.parse("1 drop per ear BID x 1 day. Max 2 drops per ear per day", ProductContext.EMPTY)
                .suggestedQuantity()).isEqualTo(4);
        assertThat(SigParser.parse("1 spray in each nostril BID x 1 day. Max 2 sprays per nostril per day",
                ProductContext.EMPTY).suggestedQuantity()).isEqualTo(4);
    }

    @Test
    void shouldKeepTheOriginalTimeline_whenSitesOrRestDaysDiffer() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String parallel = "1 drop in right eye BID x 7 days and 1 drop in left eye BID x 14 days";
        String limit = ". Max 2 drops per eye per day";
        assertThat(SigParser.parse(parallel + limit, drops).suggestedQuantity()).isEqualTo(42);
        String unknown = "1 drop in affected eye BID x 1 day";
        assertThat(SigParser.parse(unknown + limit, drops).suggestedQuantity()).isEqualTo(2);
        assertThat(SigParser.parse(unknown + " then " + unknown + limit, drops).action())
                .isEqualTo(ParsedSig.Action.REVIEW);
        String repeated = "1 tab daily x 2 days, rest day 3, repeat this cycle twice more then 1 tab daily x 5 days";
        assertThat(SigParser.parse(repeated + ". Max 5 tablets per phase", ProductContext.EMPTY)
                .noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(SigParser.parse(repeated + ". Max 6 tablets per phase", ProductContext.EMPTY)
                .suggestedQuantity()).isEqualTo(11);
        assertThat(SigParser.parse("1 tablet daily. Max 2 tablets per phase", ProductContext.EMPTY)
                .unreadText()).isEqualTo("Max 2 tablets per phase");
        assertThat(SigParser.parse("1 tablet daily x 2 days, repeat once. Max 2 tablets per phase", ProductContext.EMPTY)
                .unreadText()).isEqualTo("Max 2 tablets per phase");
    }

    @Test
    void shouldNotSupplyAMissingUnit_whenTheDayOrPrecedingDoseIsUncertain() {
        for (String start : List.of("1 mL daily", "500 mg daily", "1 tablet q8h", "1 tablet BID",
                "1 tablet", "1 tablet 20 mg daily")) {
            String text = start + " x 2 days then 2 on day 3";
            assertThat(SigParser.parse(text, ProductContext.EMPTY).suggestedQuantityText()).as(text).isEmpty();
        }
        for (String ending : List.of("0 on day 3", "2 on day 3-5", "2 on day 3 and 4", "2 on day five",
                "2 on Monday", "2 on day 5")) {
            String text = "1 tablet daily x 2 days then " + ending;
            assertThat(SigParser.parse(text, ProductContext.EMPTY).suggestedQuantityText()).as(text).isEmpty();
        }
    }

    @Test
    void shouldWithholdUnverifiedBounds_whenOptionalDosesHaveDifferentLimits() {
        String tablet = "1 tablet PRN x 7 days max 2 tablets per day, max 3 days per week";
        assertThat(SigParser.parse(tablet, ProductContext.EMPTY).suggestedQuantity()).isEqualTo(6);
        assertThat(SigParser.parse(tablet.replace("3 days", "3 times"), ProductContext.EMPTY)
                .suggestedQuantityText()).isEmpty();
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String weekly = "1 drop per eye PRN x 7 days max 2 drops per eye per day, max 3 days per week";
        assertThat(SigParser.parse(weekly, drops).suggestedQuantityText()).isEmpty();
        String mixed = "1 drop per eye BID PRN x 2 days, max 1 drop per eye per day, max 2 drops per day";
        ParsedSig answer = SigParser.parse(mixed, drops);
        assertThat(answer.action()).isEqualTo(ParsedSig.Action.REVIEW);
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
    }

    @Test
    void shouldKeepRescueUseSeparateFromTheDose_whenOnlyTheCeilingIsKnown() {
        String pain = "maximum 4 comprimés par jour en cas de douleur pendant 2 semaines";
        ParsedSig rescue = SigParser.parse(pain, ProductContext.EMPTY);
        assertThat(rescue.prn()).isTrue();
        assertThat(rescue.suggestedQuantityText()).isEmpty();
        assertThat(rescue.atMost()).isFalse();
        assertThat(rescue.unreadText()).isEqualTo("en cas de douleur");
        for (String other : List.of(pain.replace("douleur", "fièvre"), pain.replace("pendant", "matin et soir pendant"),
                pain.replace("pendant", "1 comprimé deux fois par jour pendant"))) {
            ParsedSig unresolved = SigParser.parse(other, ProductContext.EMPTY);
            assertThat(unresolved.suggestedQuantityText()).as(other).isEmpty();
            assertThat(unresolved.prn()).as(other).isFalse();
        }
        String event = "1 tablet after each event for 2 days";
        assertThat(SigParser.parse(event, ProductContext.EMPTY).suggestedQuantityText()).isEmpty();
        ParsedSig limited = SigParser.parse(event + " as needed, at most twice per day", ProductContext.EMPTY);
        assertThat(limited.suggestedQuantityText()).isEqualTo("4");
        assertThat(limited.prn()).isTrue();
        assertThat(limited.atMost()).isTrue();
    }

    @Test
    void shouldKeepTimeAndSiteTogether_whenAWindowCrossesMidnight() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop in each eye day 1 at 22:00 then 1 drop in each eye day 2 at ";
        String cap = "Max 1 drop per eye in any 24 hours";
        assertCompatible(course + "22:00", cap, drops);
        assertExcess(course + "06:00", cap, drops, SigClarification.COURSE);
        String different = "1 drop in right eye day 1 at 22:00 then 1 drop in left eye day 2 at 06:00";
        assertThat(SigParser.parse(different + ". " + cap, drops).suggestedQuantity()).isEqualTo(2);
        assertThat(SigParser.parse("1 drop in each eye day 1 then 1 drop in each eye day 2. " + cap, drops)
                .suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldCheckBothSidesIndependently_whenDosesAreUnequal() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop in the right eye and 2 drops in the left eye BID x 1 day";
        assertThat(SigParser.parse(course + ". Max 4 drops per eye per day", drops).suggestedQuantity()).isEqualTo(6);
        assertExcess(course, "Max 3 drops per eye per day", drops, SigClarification.COURSE);
        String single = "1 drop in the right eye BID x 1 day. Avoid left eye. Max 2 drops per eye per day";
        assertThat(SigParser.parse(single, drops).suggestedQuantity()).isEqualTo(2);
        assertCompatible("1 drop per eye BID x 1 day", "Max 1 drop per eye per administration", drops);
        assertCompatible("1 drop per eye BID x 1 day", "Max 2 drops per day per eye", drops);
        assertExcess("1 drop per eye BID x 1 day. Max 2 drops per eye per day",
                "Max 2 drops per day", drops, SigClarification.COURSE);
    }

    @Test
    void shouldKeepTheSiteWithItsWindow_whenEachEyeFollowsAPreposition() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye BID x 1 day";
        for (String cap : List.of("Maximum 2 drops in each eye per day", "2 drops maximum into each eye daily",
                "Max 2 drops per day for each eye", "Max 1 drop to each eye per administration",
                "Maximum 2 gouttes par jour dans chaque œil", "Max 2 gouttes à chaque œil par jour")) {
            assertCompatible(course, cap, drops);
        }
        String french = "1 goutte par œil BID pendant 1 jour";
        assertCompatible(french, "Maximum 2 gouttes dans chaque œil par jour", drops);
        assertExcess(french, "Max 1 drop per day in each eye", drops, SigClarification.COURSE);
        assertExcess(course, "Max 1 goutte dans chaque œil par jour", drops, SigClarification.COURSE);
        assertCompatible("1 drop per ear BID x 1 day", "Max 2 drops in each ear per day", ProductContext.EMPTY);
        assertCompatible("1 spray per nostril BID x 1 day", "Max 2 sprays per day in each nostril", ProductContext.EMPTY);
    }

    @Test
    void shouldQuoteTheWholeLimit_whenOnlyItNamesASideOrTheAllocationIsMissing() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye BID x 1 day";
        for (String cap : List.of("Max 2 drops in the right eye per day", "Max 2 drops per day in both eyes",
                "Maximum 2 gouttes dans l’œil gauche par jour", "Maximum 2 gouttes par jour dans l’œil droit",
                "Max 2 gouttes à l’œil droit par jour", "Max 2 drops left eye only per day",
                "Max 2 drops in each affected eye per day", "Max 2 drops in each eye",
                "Max 2 drops in each eye per 12h", "Max 2 drops in each eye per day in any 12 hours",
                "Max 2 gouttes dans chaque œil par 12 heures", "Max 2 drops in each eye per 12-hour period",
                "Max 2 drops in each eye every 90 min", "Max 2 drops in each eye per day every 12-hours",
                "Max 2 drops in each eye per day in any week", "Max 2 drops in each eye per day per 4 weeks",
                "Max 2 drops in each eye per day every 2 days", "Max 2 drops in each eye per day each 12 hours",
                "Max 2 drops in each eye any 12 hours", "Max 2 drops in each eye within each 12 hours",
                "Max 2 drops in each eye per day any 12 hours", "Max 2 drops in each eye within one hour")) {
            assertUnresolvedEyeLimit(course, cap, drops);
        }
        String cap = "Maximum 2 gouttes dans chaque œil\tpar jour";
        ParsedSig missing = SigParser.parse("1 drop BID x 1 day. " + cap, drops);
        assertThat(missing.unreadText()).isEqualTo(cap);
        assertThat(missing.route()).isEmpty();
        assertThat(missing.suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldQuoteUnsupportedWindows_whenTheLimitAppliesToAllSitesTogether() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye daily x 1 day";
        for (String cap : List.of("Max 2 drops per day in any 12 hours", "Max 2 gouttes par jour par 12 heures",
                "Max 2 drops per day per hour", "Max 2 drops in any 12 hours", "Max 2 drops per day in any week")) {
            assertUnresolvedEyeLimit(course, cap, drops);
        }
        assertThat(SigParser.parse(course + ". Max 2 drops per day", drops).suggestedQuantityText()).isEqualTo("2");
        assertExcess(course, "Max 1 drop per day", drops, SigClarification.COURSE);
    }

    @Test
    void shouldKeepAnExceptionWithTheLimit_whenItQualifiesTheMaximum() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye BID x 1 day";
        for (String cap : List.of("Max 2 drops per day excluding left eye", "Max 2 drops per day, excluding left eye",
                "Max 2 drops except in the left eye per day", "Maximum 2 gouttes par jour sauf l’œil gauche")) {
            assertUnresolvedEyeLimit(course, cap, drops);
        }
        ParsedSig separate = SigParser.parse(course + ". Max 4 drops per day. Exclude left eye", drops);
        assertThat(separate.saveBlocker()).isEqualTo(SigClarification.SEPARATE_EYES);
    }

    @Test
    void shouldNotInferTheNumberOfDosesFromALimit_whenMealTimesAreAmbiguous() {
        ProductContext tablets = ProductContext.ofForm("TABLET");
        String limit = " x 2 days. Max 1 tablet per day";
        for (String time : List.of("in the morning before lunch", "in the afternoon after lunch")) {
            assertThat(SigParser.parse("1 tablet " + time + limit, tablets).suggestedQuantityText()).isEqualTo("2");
        }
        for (String text : List.of("1 tablet in the morning, before lunch" + limit,
                "1 tablet BID and after each meal x 2 days. Max 2 tablets per day")) {
            ParsedSig answer = SigParser.parse(text, tablets);
            assertThat(answer.action()).as(text).isEqualTo(ParsedSig.Action.REVIEW);
            assertThat(answer.suggestedQuantityText()).isEmpty();
        }
    }

    private static void assertUnresolvedEyeLimit(String course, String cap, ProductContext drops) {
        for (String text : List.of(course + ". " + cap, cap + ". " + course)) {
            ParsedSig answer = SigParser.parse(text, drops);
            assertThat(answer.unreadText()).as(text).isEqualTo(cap);
            assertThat(answer.action()).isEqualTo(ParsedSig.Action.REVIEW);
            assertThat(answer.saveBlocker()).isNull();
            assertThat(answer.suggestedQuantityText()).isEmpty();
            assertThat(answer.route()).isEqualTo("OU");
        }
    }

    @Test
    void shouldRespectExcludedEyes_whenTheLimitIsPerSite() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String cap = "Max 2 drops per eye per day";
        for (String exclusion : List.of("Exclude left eye", "Skip the left eye", "Omit left eye",
                "Sauf l’œil gauche", "Éviter l’œil gauche", "Avoid left eye", "(Avoid left eye)")) {
            for (String text : List.of(exclusion + ". 1 drop per eye BID x 1 day. " + cap,
                    cap + ". 1 drop per eye BID x 1 day. " + exclusion,
                    "1 drop per eye BID x 1 day. " + exclusion + ". " + cap)) {
                ParsedSig answer = SigParser.parse(text, drops);
                assertThat(answer.saveBlocker()).as(text).isEqualTo(SigClarification.SEPARATE_EYES);
                assertThat(answer.suggestedQuantityText()).isEmpty();
            }
            ParsedSig right = SigParser.parse("1 drop in right eye BID x 1 day. " + exclusion + ". " + cap, drops);
            assertThat(right.suggestedQuantityText()).as(exclusion).isEqualTo("2");
            assertThat(right.route()).isEqualTo("OD");
        }
    }

    @Test
    void shouldWithholdOnlyForReview_whenAnExclusionDependsOnTheDayOrACondition() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye BID x 2 days. ";
        for (String exclusion : List.of("Skip the left eye on day 2", "Skip the left eye if painful",
                "If painful, omit the left eye", "Do not skip the left eye", "Omit the left eye on Monday",
                "Omit left eye Monday", "Skip the left eye at night", "Éviter l’œil gauche si douleur",
                "If irritated, exclude left eye", "Omit left eye once pain improves", "Once pain improves, omit left eye",
                "Once pain improves, please omit left eye", "Once pain improves, you may omit left eye")) {
            ParsedSig answer = SigParser.parse(course + exclusion + ". Max 2 drops in each eye per day", drops);
            assertThat(answer.unreadText()).as(exclusion).isEqualTo(exclusion);
            assertThat(answer.action()).isEqualTo(ParsedSig.Action.REVIEW);
            assertThat(answer.suggestedQuantityText()).isEmpty();
            assertThat(answer.saveBlocker()).isNull();
            assertThat(answer.route()).isEqualTo("OU");
        }
        ParsedSig inline = SigParser.parse("1 drop per eye BID x 2 days, skip left eye if painful", drops);
        assertThat(inline.unreadText()).isEqualTo("skip left eye if painful");
        assertThat(inline.action()).isEqualTo(ParsedSig.Action.REVIEW);
        ParsedSig onceDaily = SigParser.parse("Once daily 1 drop per eye x 2 days, exclude left eye", drops);
        assertThat(onceDaily.saveBlocker()).isEqualTo(SigClarification.SEPARATE_EYES);
        ParsedSig tight = SigParser.parse(course + "Skip the left eye on day 2. Max 1 drop in each eye per day", drops);
        assertThat(tight.saveBlocker()).isEqualTo(SigClarification.COURSE);
    }

    @Test
    void shouldQuoteTheLocalOmission_whenTimingOrAConditionComesFirst() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye BID x 2 days";
        for (String omission : List.of("if irritated, exclude left eye", "On Monday, omit left eye",
                "On Monday, please omit left eye", "On Monday, also skip the left eye",
                "If irritated, temporarily avoid left eye", "At night, kindly omit left eye",
                "Skip the left eye in the morning", "In the morning, skip left eye", "On day 2, omit left eye",
                "If irritated exclude left eye", "At night, skip left eye", "Monday, exclude left eye",
                "Le matin, éviter l’œil gauche", "En cas de douleur, éviter l’œil gauche")) {
            for (String separator : List.of(", ", ". ")) {
                String text = course + separator + omission;
                ParsedSig answer = SigParser.parse(text, drops);
                assertThat(answer.unreadText()).as(text).isEqualTo(omission);
                assertThat(answer.action()).as(text).isEqualTo(ParsedSig.Action.REVIEW);
                assertThat(answer.saveBlocker()).isNull();
                assertThat(answer.suggestedQuantityText()).isEmpty();
                assertThat(answer.route()).isEqualTo("OU");
                assertThat(answer.duration()).isEqualTo("2");
                assertThat(answer.frequencyCode()).isEmpty();
            }
        }
        ParsedSig independent = SigParser.parse(course + ", if irritated, exclude left eye. Max 1 drop per day", drops);
        assertThat(independent.saveBlocker()).isEqualTo(SigClarification.COURSE);
        for (String omission : List.of("On Monday, omit left eye", "On Monday, please omit left eye",
                "In the morning, skip left eye",
                "If irritated, exclude left eye")) {
            ParsedSig leading = SigParser.parse(omission + ". " + course, drops);
            assertThat(leading.action()).as(omission).isEqualTo(ParsedSig.Action.REVIEW);
            assertThat(leading.unreadText()).isEqualTo(omission);
            assertThat(leading.suggestedQuantityText()).isEmpty();
        }
        ParsedSig separate = SigParser.parse("On Monday, 1 drop per eye BID x 2 days, exclude left eye", drops);
        assertThat(separate.saveBlocker()).isEqualTo(SigClarification.SEPARATE_EYES);
    }

    @Test
    void shouldKeepExclusionsLocal_whenTheOrganOrWordsDiffer() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye BID x 1 day. Max 2 drops in each eye per day";
        for (String other : List.of("Exclude left ear", "Skip the left knee", "Avoid left ear")) {
            assertThat(SigParser.parse(course + ". " + other, drops).suggestedQuantityText()).as(other).isEqualTo("4");
        }
        for (String advice : List.of("If irritated, avoid rubbing the eyes", "When outdoors, avoid sunlight",
                "If irritated, avoid left knee", "In case of emergency, call your doctor")) {
            ParsedSig answer = SigParser.parse(course + ". " + advice, drops);
            assertThat(answer.suggestedQuantityText()).as(advice).isEqualTo("4");
            assertThat(answer.route()).isEqualTo("OU");
        }
        String right = "1 drop in right eye BID x 1 day. E\u0301viter l’œil gauche. ";
        ParsedSig complete = SigParser.parse(right + "Maximum 2 gouttes dans chaque œil par jour", drops);
        assertThat(complete.suggestedQuantityText()).isEqualTo("2");
        assertThat(SigParser.parse(right + "Éviter", drops).unreadText()).isEqualTo("Éviter");
    }

    @Test
    void shouldWithholdTheCount_whenWordsOutsideTheLimitAreUnresolved() {
        String course = "1 drop per eye BID x 1 day. Max 2 drops in each eye per day";
        assertThat(SigParser.parse(course + "…", ProductContext.EMPTY).suggestedQuantityText()).isEmpty();
        assertThat(SigParser.parse("1 comprimé par jour pendant 2 jours. Max 2 comprimés par phase. Inconnu",
                ProductContext.EMPTY).unreadText()).isEqualTo("Inconnu");
    }

    @Test
    void shouldKeepTheAllocationAcrossPhases_whenOnlyTheTimingChanges() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String first = "1 drop in right eye and 2 drops in left eye BID x 1 day then daily in ";
        String limit = "Max 4 drops in each eye per day";
        String pair = first + "both eyes x 1 day";
        assertThat(SigParser.parse(pair + ". " + limit, drops).suggestedQuantityText()).isEqualTo("9");
        assertExcess(pair, "Max 3 drops in each eye per day", drops, SigClarification.COURSE);
        String equal = first.replace("2 drops", "1 drop") + "right eye x 1 day";
        assertThat(SigParser.parse(equal + ". " + limit, drops).suggestedQuantityText()).isEqualTo("5");
        for (String site : List.of("affected eye", "left ear")) {
            ParsedSig unclear = SigParser.parse(first + site + " x 1 day. " + limit, drops);
            assertThat(unclear.saveBlocker()).as(site).isEqualTo(SigClarification.SEPARATE_EYES);
            assertThat(unclear.suggestedQuantityText()).isEmpty();
        }
    }

    @Test
    void shouldCheckEachNight_whenTheCourseNamesNights() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        ParsedSig nights = SigParser.parse("1 drop per eye x 3 nights. Max 1 drop in each eye per day", drops);
        assertThat(nights.frequencyCode()).isEqualTo("QHS");
        assertThat(nights.suggestedQuantityText()).isEqualTo("6");
    }

    @Test
    void shouldKeepTheSharedConflict_whenTwoLimitsApplyInEitherOrder() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye BID x 1 day";
        String site = "Max 2 drops in each eye per day";
        assertExcess(course + ". " + site, "Max 2 drops per day", drops, SigClarification.COURSE);
        assertExcess(course + ". Max 2 drops per day", site, drops, SigClarification.COURSE);
        assertExcess(course, "Max 2 drops per day. In case of emergency call your doctor",
                drops, SigClarification.COURSE);
    }

    @Test
    void shouldRespectBothTheWindowAndOptionalUse_whenEachEyeIsExplicit() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String cap = "Max 1 drop in each eye in any 24 hours";
        String course = "1 drop in each eye day 1 at 22:00 then 1 drop in each eye day 2 at ";
        assertCompatible(course + "22:00", cap, drops);
        assertExcess(course + "21:59", cap, drops, SigClarification.COURSE);
        String limit = ". Max 1 drop in each eye per day";
        ParsedSig optional = SigParser.parse("1 drop per eye BID PRN x 2 days" + limit, drops);
        assertThat(optional.suggestedQuantityText()).isEqualTo("4");
        assertThat(optional.prn()).isTrue();
        assertThat(optional.atMost()).isTrue();
        ParsedSig both = SigParser.parse("1 drop per eye BID x 2 days and PRN" + limit, drops);
        assertThat(both.suggestedQuantityText()).isEmpty();
        assertThat(both.atMost()).isFalse();
    }

    @Test
    void shouldKeepThePrescribedSites_whenOnlyTheLimitNamesASideOrAnExtraWindow() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye BID x 1 day";
        for (String cap : List.of("Max 2 drops per right eye per day", "Max 2 drops per day per left eye",
                "Maximum 2 gouttes par œil droit par jour", "Max 2 drops per eye per hour",
                "Max 2 drops per eye per day per phase")) {
            for (String text : List.of(course + ". " + cap, cap + ". " + course)) {
                ParsedSig answer = SigParser.parse(text, drops);
                assertThat(answer.unreadText()).as(text).isEqualTo(cap);
                assertThat(answer.action()).as(text).isEqualTo(ParsedSig.Action.REVIEW);
                assertThat(answer.route()).as(text).isEqualTo("OU");
                assertThat(answer.suggestedQuantityText()).as(text).isEmpty();
            }
        }
    }

    @Test
    void shouldQuoteTheLimit_whenItsScopeCannotBeAssigned() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String cap = "Maximum 2 gouttes par œil\tpar jour";
        for (String course : List.of("2 drops split between both eyes BID x 1 day", "1 drop BID x 1 day")) {
            ParsedSig answer = SigParser.parse(course + ". " + cap, drops);
            assertThat(answer.unreadText()).as(course).isEqualTo(cap);
            assertThat(answer.action()).isEqualTo(ParsedSig.Action.REVIEW);
        }
        ParsedSig missing = SigParser.parse("1 drop per eye BID x 1 day. Max 2 drops per eye", drops);
        assertThat(missing.unreadText()).isEqualTo("Max 2 drops per eye");
        assertThat(missing.saveBlocker()).isNull();
        ProductContext tablets = ProductContext.ofForm("TABLET");
        for (String join : List.of(", ", " and ")) {
            String text = "1 tablet daily x 2 days" + join + "2 tablets daily x 1 day. Max 2 tablets per phase";
            assertThat(SigParser.parse(text, tablets).unreadText()).as(text).isEqualTo("Max 2 tablets per phase");
        }
        assertThat(SigParser.parse("1 tablet daily x 2 days then 2 on day 4", tablets).unreadText()).isEqualTo("2");
    }

    @Test
    void shouldCapOnlyOptionalUse_whenTheMaximumIsTighterThanTheSchedule() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        String course = "1 drop per eye BID PRN x 2 days. Max 1 drop per eye per day";
        ParsedSig optional = SigParser.parse(course, drops);
        assertThat(optional.suggestedQuantity()).isEqualTo(4);
        assertThat(optional.prn()).isTrue();
        assertThat(optional.atMost()).isTrue();
        ParsedSig fixed = SigParser.parse(course.replace(" PRN", ""), drops);
        assertThat(fixed.saveBlocker()).isEqualTo(SigClarification.COURSE);
        assertThat(fixed.prn()).isFalse();
        assertThat(fixed.atMost()).isFalse();
        assertThat(SigParser.parse(course.replace("1 drop per eye BID", "2 drops per eye BID"), drops)
                .saveBlocker()).isEqualTo(SigClarification.COURSE);
        ProductContext tablets = ProductContext.ofForm("TABLET");
        String phase = "1 tablet BID PRN x 2 days. Max 2 tablets per phase";
        assertThat(SigParser.parse(phase, tablets).suggestedQuantity()).isEqualTo(2);
        assertThat(SigParser.parse(phase.replace(" PRN", ""), tablets).noQuantityReason())
                .isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(SigParser.parse("1 tablet BID x 2 days and PRN. Max 2 tablets per phase", tablets)
                .suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldCountEachEyeBeforeMultiplying_whenTheMaximumNamesASite() {
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        for (String course : List.of("1 drop per eye BID x 1 day", "1 goutte par œil BID pendant 1 jour")) {
            for (String cap : List.of("Maximum 2 drops per eye per day", "Maximum 2 gouttes par œil par jour",
                    "Max 2 drops per administration", "Max 2 gouttes par administration", "Max 2 drops per dose")) {
                assertCompatible(course, cap, drops);
            }
            for (String cap : List.of("Max 1 drop per eye per day", "Maximum 2 drops per day",
                    "Max 1 goutte par œil par jour", "Max 1 drop per administration")) {
                assertExcess(course, cap, drops, SigClarification.COURSE);
            }
        }
    }

    @Test
    void shouldResetOnlyPhaseLimits_whenTheNextStepStarts() {
        ProductContext tablets = ProductContext.ofForm("TABLET");
        for (String course : List.of("1 tablet daily x 2 days then 2 tablets daily x 1 day",
                "1 comprimé par jour pendant 2 jours puis 2 comprimés par jour pendant 1 jour",
                "1 tablet daily x 2 days then 2 on day 3")) {
            for (String cap : List.of("Max 2 tablets per phase", "Max 2 comprimés par phase", "Max 2 tablets per day")) {
                assertCompatible(course, cap, tablets);
            }
            for (String cap : List.of("Max 1 tablet per phase", "Max 1 comprimé par phase", "Max 2 tablets per course")) {
                assertExcess(course, cap, tablets, null);
            }
        }
    }

    private static void assertCompatible(String course, String cap, ProductContext product) {
        ParsedSig base = SigParser.parse(course, product);
        assertThat(base.suggestedQuantityText()).as(course).isEqualTo("4");
        assertThat(base.action()).isEqualTo(ParsedSig.Action.NONE);
        for (String text : List.of(course + ". " + cap, cap + ". " + course)) {
            // A maximum intentionally disables recalculation from edited fields alone.
            assertThat(SigParser.parse(text, product)).as(text).usingRecursiveComparison()
                    .ignoringFields("suggestionSites", "pairedPlace").isEqualTo(base);
        }
    }

    private static void assertExcess(String course, String cap, ProductContext product, SigClarification blocker) {
        for (String text : List.of(course + ". " + cap, cap + ". " + course)) {
            ParsedSig answer = SigParser.parse(text, product);
            assertThat(answer.suggestedQuantityText()).as(text).isEmpty();
            assertThat(answer.noQuantityReason()).as(text).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
            assertThat(answer.saveBlocker()).as(text).isEqualTo(blocker);
            assertThat(answer.action()).isEqualTo(blocker == null ? ParsedSig.Action.REVIEW : ParsedSig.Action.BLOCK);
        }
    }

    @Test
    void shouldCompareTheTypedFillWithAnExactTotal_whenOnlyOnePhaseRepeats() {
        ProductContext product = ProductContext.ofForm("TABLET");
        String course = "1 tab daily x 2 days, 1 day off x 3 cycles then 1 tab daily x 6 days.";
        String exact = course + " Dispense 12 tablets.";
        assertThat(SigParser.parse(exact, product, BigDecimal.valueOf(4)).saveBlocker())
                .isEqualTo(SigClarification.DISPENSING);
        assertThat(SigParser.parse(exact, product, BigDecimal.valueOf(12)).saveBlocker()).isNull();
        ParsedSig range = SigParser.parse(course + " Dispense 10-12 tablets.", product, BigDecimal.TEN);
        assertThat(range.saveBlocker()).isNull();

        String conflict = "1 tab morning x 5 days and 1 tab night x 2 days, rest day 3, "
                + "repeat this cycle twice more. Dispense 21 tablets.";
        ParsedSig disputed = SigParser.parse(conflict, product, BigDecimal.valueOf(21));
        assertThat(disputed.suggestedQuantityText()).isEmpty();
        assertThat(disputed.unreadText()).contains("rest day 3");
    }

    @Test
    void shouldDistinguishStepCountsFromTheCourseTotal_whenCheckingAQuantity() {
        ProductContext product = ProductContext.ofForm("TABLET");
        String phases = "1 tab daily x 2 days (2 tablets) then 1 tab daily x 6 days (6 tablets)";
        assertThat(SigParser.parse(phases, product, BigDecimal.valueOf(8)).suggestedQuantityText())
                .isEqualTo("8");
        String mismatched = "1 tab daily x 2 days (1 tablet) then 1 tab daily x 6 days. Dispense 8 tablets.";
        assertThat(SigParser.parse(mismatched, product, BigDecimal.valueOf(8)).saveBlocker())
                .isEqualTo(SigClarification.DISPENSING);
    }

    @Test
    void shouldCheckTheDropTotalAcrossEveryPhase_onlyForADispensedProduct() {
        String sig = "1 drop in each eye daily x 2 days, rest day 3, repeat this cycle twice more "
                + "then 1 drop in each eye daily x 6 days (12 drops total)";
        ProductContext drops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        ProductContext note = new ProductContext("OPHTHALMIC SOLUTION", "", "", "", true, "");
        assertThat(SigParser.parse(sig, drops).saveBlocker()).isEqualTo(SigClarification.COURSE);
        ParsedSig annotation = SigParser.parse(sig, note);
        assertThat(annotation.saveBlocker()).isNull();
        assertThat(annotation.suggestedQuantityText()).isEmpty();
        String beside = "1 drop in each eye BID x 7 days (14 drops total)";
        assertThat(SigParser.parse(beside, note, BigDecimal.valueOf(14)).saveBlocker()).isNull();
        assertThat(SigParser.parse(beside, drops, BigDecimal.valueOf(14)).saveBlocker())
                .isEqualTo(SigClarification.COURSE);
        String stepCount = "1 drop in the left eye BID x 2 days (4 drops) then 1 drop daily x 3 days (5 drops)";
        assertThat(SigParser.parse(stepCount, drops, BigDecimal.valueOf(5)).saveBlocker())
                .isEqualTo(SigClarification.COURSE);
    }

    @Test
    void shouldCheckEveryActiveLength_whenANumberedRestDayClosesTheCourse() {
        String end = " and 1 tab night x 2 days, rest day 3, repeat this cycle twice more";
        ParsedSig matching = SigParser.parse("1 tab morning x 2 days" + end, ProductContext.EMPTY);
        assertThat(matching.suggestedQuantityText()).isEqualTo("12");
        assertThat(matching.duration()).isEqualTo("9");
        for (String first : new String[]{"1 tab morning x 5 days", "1 tab morning x 1 day"}) {
            String sig = first + end;
            ParsedSig conflict = SigParser.parse(sig, ProductContext.EMPTY);
            assertThat(conflict.suggestedQuantityText()).as(sig).isEmpty();
            assertThat(conflict.unreadText()).as(sig).contains("rest day 3");
            assertThat(SigParser.lengthCoveredBy(sig, ProductContext.EMPTY, BigDecimal.valueOf(21))).isNull();
        }
    }

    @Test
    void shouldDistinguishProductSwitchesFromUnfinishedSteps_afterTheLastRepeat() {
        String start = "1 tab daily x 2 days, 1 day off x 3 cycles then ";
        ParsedSig switched = SigParser.parse(start + "switch to Lasix", ProductContext.EMPTY);
        assertThat(switched.suggestedQuantityText()).isEqualTo("6");
        assertThat(switched.duration()).isEqualTo("9");
        for (String last : new String[]{"switch", "switch to daily", "switch to Lasix 20", "as discussed"}) {
            ParsedSig unclear = SigParser.parse(start + last, ProductContext.EMPTY);
            assertThat(unclear.suggestedQuantityText()).as(last).isEmpty();
            assertThat(unclear.unreadText()).as(last).contains("then");
        }
    }

    @Test
    void shouldRequireTheCompleteRestPattern_beforeRepeatingAnotherPhase() {
        String dose = "1 tab daily x 2 days, ";
        String next = " then 1 tab daily x 5 days";
        for (String repeat : new String[]{"rest 1 day, repeat this cycle twice more",
                "rest for 1 day, repeat the cycle twice more"}) {
            assertThat(SigParser.parse(dose + repeat + next, ProductContext.EMPTY)
                    .suggestedQuantityText()).as(repeat).isEqualTo("11");
        }
        for (String repeat : new String[]{"repeat this cycle twice more", "repeat the course twice more",
                "rest day off, repeat this cycle twice more",
                "rest day 3, repeat the cycle three more", "rest day 3, repeat this course twice more",
                "1 day off, repeat this dose twice more", "repeat this dose twice more",
                "then 1 tab daily days 1-2, rest day 3, repeat this cycle twice more"}) {
            assertThat(SigParser.parse(dose + repeat + next, ProductContext.EMPTY)
                    .suggestedQuantityText()).as(repeat).isEmpty();
        }
        assertThat(SigParser.parse("1 tab daily days 2-3, rest day 3, repeat the cycle twice more" + next,
                ProductContext.EMPTY).suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldKeepTheRefillOrderSeparate_fromRepeatedTreatmentDays() {
        ProductContext product = ProductContext.ofForm("TABLET");
        String directions = "1 tab daily x 2 days, 1 day off x 3 cycles then 1 tab daily x 6 days.";
        String order = directions + " Dispense 4 tablets with 2 refills.";
        BigDecimal fill = BigDecimal.valueOf(4);
        BigDecimal days = BigDecimal.valueOf(15);
        assertThat(SigParser.confirmsRefillOrder(order, product, fill, 2, days)).isTrue();
        assertThat(SigParser.confirmsRefillOrder(order, product, fill, 2, BigDecimal.valueOf(12))).isFalse();
        assertThat(SigParser.confirmsRefillOrder(directions + " Dispense 5 tablets with 2 refills.",
                product, BigDecimal.valueOf(5), 2, days)).isFalse();
    }

    @Test
    void shouldRequireOneFixedOrder_whenCheckingAPerFillAmountAgainstAllCycles() {
        ProductContext product = ProductContext.ofForm("TABLET");
        ProductForm form = ProductForm.of(product);
        ProductStrength strength = ProductStrength.of(product);
        SigTokens tokens = SigLexer.tokenize("1 tab daily x 2 days, 1 day off x 3 cycles");
        List<SigPhrase> course = SigPhraseParser.parse(tokens, form);
        ExactAmount fill = ExactAmount.of(2);
        BigDecimal days = BigDecimal.valueOf(9);
        SigPhrase.Dispensed order = new SigPhrase.Dispensed(fill, fill, DoseUnit.TABLET, false);
        assertThat(SigAnswerComposer.confirmsRefillOrder(tokens, SigStepComposer.compose(course),
                product, form, strength, fill, 2, days)).isFalse();
        for (SigPhrase.Dispensed count : List.of(order.besideAStep(),
                new SigPhrase.Dispensed(ExactAmount.ONE, fill, DoseUnit.TABLET, false),
                new SigPhrase.Dispensed(fill, ExactAmount.of(3), DoseUnit.TABLET, false),
                new SigPhrase.Dispensed(fill, fill, DoseUnit.DROP, false))) {
            List<SigPhrase> phrases = new ArrayList<>(course);
            phrases.add(count);
            assertThat(SigAnswerComposer.confirmsRefillOrder(tokens, SigStepComposer.compose(phrases),
                    product, form, strength, fill, 2, days)).as(count.toString()).isFalse();
        }
        for (SigPhrase qualifier : List.of(new SigPhrase.AsNeeded(false), new SigPhrase.OnOccasion(),
                new SigPhrase.Doubtful(SigDoubt.BOUNDARY_WORDS, "then"))) {
            List<SigPhrase> phrases = new ArrayList<>(course);
            phrases.add(1, qualifier);
            phrases.add(order);
            assertThat(SigAnswerComposer.confirmsRefillOrder(tokens, SigStepComposer.compose(phrases),
                    product, form, strength, fill, 2, days)).as(qualifier.toString()).isFalse();
        }
    }

    @Test
    void shouldWithholdACourseWideCount_whenAnotherTreatmentPhraseFollowsIt() {
        List<SigPhrase> first = SigPhraseParser.parse(SigLexer.tokenize("1 tab daily x 2 days"),
                ProductForm.of("TABLET"));
        Course days = Course.of(ExactAmount.of(5), 1);
        for (SigPhrase next : List.of(first.getFirst(), days, new SigPhrase.DayHeader(days), Schedule.everyDays(1))) {
            List<SigPhrase> phrases = new ArrayList<>(first);
            phrases.add(new SigPhrase.Cycles(3));
            phrases.add(new SigPhrase.Joint(SigPhrase.Link.THEN));
            phrases.add(next);
            assertThat(SigStepComposer.compose(phrases).doubts()).as(next.toString())
                    .extracting(SigPhrase.Doubtful::why).contains(SigDoubt.LENGTH_OPEN);
        }
    }

    @Test
    void shouldRequireASingleScheduledPhase_whenBindingACycleCount() {
        String next = " then 1 tab daily x 5 days";
        String repeat = ", 1 day off x 3 cycles";
        for (String phase : new String[]{"1 tab x 2 days", "1 tab every other day x 2 days",
                "1 tab daily", "1 tab daily x 2 doses", "1 tab daily x 2 nights",
                "1 tab daily prn x 2 days", "1 tab daily x 1.5 days",
                "1 tab daily x 2 days then 1 tab daily x 4 days"}) {
            assertThat(SigParser.parse(phase + repeat + next, ProductContext.EMPTY).suggestedQuantityText())
                    .as(phase).isEmpty();
        }
        assertThat(SigParser.parse("1 tab every morning x 2 days" + repeat + next, ProductContext.EMPTY)
                .suggestedQuantityText()).isEqualTo("11");
        String on = "1 tab daily x 2 days, 1 day off repeat every ";
        assertThat(SigParser.parse(on + "3 days for 12 weeks", ProductContext.EMPTY)
                .suggestedQuantityText()).isEqualTo("56");
        assertThat(SigParser.parse(on + "7 days for 12 weeks", ProductContext.EMPTY)
                .suggestedQuantityText()).isEmpty();
        String missingRest = "1 tab daily x 2 days, repeat this course every 7 days for 4 weeks";
        assertThat(SigParser.parse(missingRest, ProductContext.EMPTY).suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldCheckTheNumberedRestDay_whenTheActiveLengthIsWrittenInDays() {
        String next = ", repeat this cycle twice more then 1 tab daily x 5 days";
        for (String unclear : new String[]{"1 tab daily x 2 days, rest day 4",
                "1 tab daily days 1-2, rest 3", "1 tab daily x 2 days, rest day three or four",
                "1 tab daily x 3 cycles x 2 days, rest day 3"}) {
            assertThat(SigParser.parse(unclear + next, ProductContext.EMPTY).suggestedQuantityText())
                    .as(unclear).isEmpty();
        }
    }

    @Test
    void shouldBoundOnlyAnIdentifiableDose_whenAskedToHoldOneDay() {
        ParsedSig last = SigParser.parse("1 tab daily x 7 days. Hold day 7 dose if drowsy", ProductContext.EMPTY);
        assertThat(last.suggestedQuantityText()).isEqualTo("7");
        assertThat(last.quantityKind()).isEqualTo(ParsedSig.QuantityKind.BOUND);

        for (String sig : new String[]{"1 tab daily x 7 days. Hold day 0 dose if dizzy",
                "1 tab daily x 7 days. Hold day 8 dose if dizzy",
                "1 tab daily x 7 days. Hold day 2 dose unless dizzy",
                "1 tab daily x 7 days. Hold day 2 dose if tired",
                "1 tab bid x 7 days. Hold day 1 dose if dizzy",
                "1 tab every other day x 7 days. Hold day 1 dose if dizzy"}) {
            ParsedSig answer = SigParser.parse(sig, ProductContext.EMPTY);
            assertThat(answer.suggestedQuantityText()).as(sig).isEmpty();
            assertThat(answer.unreadText()).as(sig).isEqualTo(sig.substring(sig.indexOf("Hold")));
        }
    }

    @Test
    void shouldCountTheFinalRestDayOnlyWithAnExplicitRepeatCount() {
        String cycle = "1 tab daily days 1-2, rest day 3, repeat the cycle";
        ParsedSig repeated = SigParser.parse(cycle + " once more.", ProductContext.EMPTY);
        assertThat(repeated.suggestedQuantityText()).isEqualTo("4");
        assertThat(repeated.duration()).isEqualTo("6");
        for (String suffix : new String[]{"", " once"}) {
            ParsedSig unclear = SigParser.parse(cycle + suffix, ProductContext.EMPTY);
            assertThat(unclear.suggestedQuantityText()).as(suffix).isEmpty();
            assertThat(unclear.unreadText()).contains("rest day 3");
        }
    }

    @Test
    void shouldRequireAnExactWindowAndFirstEvent_forPartialDays() {
        ParsedSig exact = SigParser.parse("1 tab q8h for 36 h, first at start.", ProductContext.EMPTY);
        assertThat(exact.suggestedQuantityText()).isEqualTo("5");
        assertThat(exact.duration()).isEqualTo("1.5");
        for (String window : new String[]{"30-36 h, first at start", "35 h, first at start",
                "36 h, first at bedtime", "36 h, first dose now", "36 h, first at start unless dizzy"}) {
            ParsedSig unclear = SigParser.parse("1 tab q8h for " + window, ProductContext.EMPTY);
            assertThat(unclear.suggestedQuantityText()).as(window).isEmpty();
            assertThat(unclear.duration()).as(window).isEqualTo("0");
        }
    }

    @Test
    void shouldRequireAnUnconditionalPositiveRefillCount_forASeparateRenewal() {
        String course = "1 sachet le soir 1 mois à renouveler ";
        assertThat(SigParser.parse(course + "2 fois.", ProductContext.EMPTY).suggestedQuantityText()).isEqualTo("30");
        for (String suffix : new String[]{"0 fois", "2 fois si besoin", "dans 2 heures"}) {
            ParsedSig answer = SigParser.parse(course + suffix, ProductContext.EMPTY);
            assertThat(answer.suggestedQuantityText()).as(suffix).isEmpty();
            assertThat(answer.unreadText()).as(suffix).contains("à renouveler");
        }
    }

    @Test
    void shouldRetainBothNames_whenBrandAndIngredientIdentifyDifferentMedicines() {
        for (String names : new String[]{"Lipitor metformine", "Glucophage atorvastatine"}) {
            ParsedSig answer = SigParser.parse(names + " 5 milligrammes 1 comprimé chaque matin pendant 3 mois",
                    ProductContext.EMPTY);
            assertThat(answer.suggestedQuantityText()).as(names).isEmpty();
            assertThat(answer.unreadText()).isEqualTo(names);
            assertThat(answer.action()).isEqualTo(ParsedSig.Action.REVIEW);
        }
    }

    @Test
    void shouldSumFiveConsecutiveOrdinalDays_withoutExtendingTheLastStep() {
        ParsedSig course = SigParser.parse("1 comprimé le premier jour puis 2 comprimés le deuxième jour "
                + "puis 1 comprimé le troisième jour puis 2 comprimés le quatrième jour puis 1 comprimé le cinquième jour",
                ProductContext.EMPTY);
        assertThat(course.suggestedQuantityText()).isEqualTo("7");
        assertThat(course.duration()).isEqualTo("5");
    }

    @Test
    void shouldWithholdDuration_whenAnEarlierStepHasNoEndOrRunsConcurrently() {
        for (String sig : new String[]{"1 tab daily then 2 tabs daily",
                "1 tab daily x 3 days. Also 1 tab at night x 3 days then 1 tab daily",
                "1 tab daily x 3 days and 1 tab at night x 3 days then 1 tab daily",
                "1 tab daily x 3 days or 1 tab at night x 3 days then 1 tab daily"}) {
            assertThat(SigParser.lengthCoveredBy(sig, ProductContext.EMPTY, java.math.BigDecimal.TEN))
                    .as(sig).isNull();
        }
    }

    @Test
    void shouldNotShortenTheCourse_whenTheAdditionalDoseEndsFirst() {
        String sig = "1 tab each morning days 1-5. Also 1 at night on days 2-4 then 1 tab daily for a total of 8 days";
        ParsedSig answer = SigParser.parse(sig, ProductContext.EMPTY);
        assertThat(answer.suggestedQuantityText()).isEqualTo("11");
        assertThat(answer.duration()).isEqualTo("8");
    }

    @Test
    void shouldWithholdQuantity_whenBottleAndDoseUnitsDisagreeOrCapacityIsUnclear() {
        for (String sig : new String[]{"bottle of 60 tablets 1 ml daily x 7 days",
                "bottle of 60 ml 1 tab daily x 7 days", "bottle of 60 1 ml daily x 7 days",
                "bottle of 0 ml 1 ml daily x 7 days", "2 bottle of 60 ml 1 ml daily x 7 days"}) {
            ParsedSig answer = SigParser.parse(sig, ProductContext.EMPTY);
            assertThat(answer.suggestedQuantityText()).as(sig).isEmpty();
            assertThat(answer.action()).as(sig).isEqualTo(ParsedSig.Action.REVIEW);
        }
    }

    @Test
    void shouldKeepIndependentCycleCounts_whenTwoPatternsAreSeparatedByThen() {
        String first = "1 tab daily x 2 days, 1 day off x 3 cycles";
        String second = "1 tab daily x 5 days, 2 days off x 2 cycles";
        ParsedSig course = SigParser.parse(first + " then " + second, ProductContext.EMPTY);
        assertThat(course.suggestedQuantityText()).isEqualTo("16");
        assertThat(course.duration()).isEqualTo("23");
        String both = first + " then " + second;
        ParsedSig third = SigParser.parse(both + " then 1 tab daily x 4 days", ProductContext.EMPTY);
        assertThat(third.suggestedQuantityText()).isEqualTo("20");
        assertThat(third.duration()).isEqualTo("27");
        for (String unclear : new String[]{both + " and 1 tab daily x 4 days",
                both + ". 1 tab daily x 4 days", both + " or 1 tab daily x 4 days",
                first + ". 1 tab daily x 5 days",
                first + " then 1 tab daily x 5 days x 2 cycles",
                first + " and 1 tab daily x 5 days", "1 tab daily x 2 days x 3 cycles then 1 tab daily x 5 days",
                "1 tab daily x 2 days, 1 day off x 999999 cycles then 1 tab daily x 5 days"}) {
            assertThat(SigParser.parse(unclear, ProductContext.EMPTY).suggestedQuantityText()).as(unclear).isEmpty();
        }
    }

    @Test
    void shouldNotMultiplyALaterStep_whenOnlyTheRestCycleRepeats() {
        String cycle = "1 tab daily days 1-2, rest day 3, repeat this cycle twice more";
        for (String start : new String[]{cycle, "1 tab daily x 2 days, 1 day off x 3 cycles",
                "1 tab daily x 2 days then 1 day off x 3 cycles",
                "1 tab daily x 2 days, rest day 3, repeat this cycle twice more",
                "1 tab daily x 2 days, 1 day off, repeat this cycle twice more"}) {
            for (String link : new String[]{". Then ", " then ", ", then "}) {
                String next = start + link + "1 tab daily";
                ParsedSig mixed = SigParser.parse(next + " x 5 days", ProductContext.EMPTY);
                assertThat(mixed.suggestedQuantityText()).as(next).isEqualTo("11");
                assertThat(mixed.duration()).isEqualTo("14");
                assertThat(mixed.frequencyCode()).isEmpty();
                assertThat(SigParser.parse(next + " for a total of 14 days", ProductContext.EMPTY)
                        .suggestedQuantityText()).isEqualTo("11");
                assertThat(SigParser.lengthCoveredBy(next, ProductContext.EMPTY, java.math.BigDecimal.valueOf(11)))
                        .isEqualTo(new SigParser.Length("14", "D"));
            }
        }
        assertThat(SigParser.parse(cycle + ".", ProductContext.EMPTY).suggestedQuantityText()).isEqualTo("6");
        for (String link : new String[]{". ", " or ", " and "}) {
            assertThat(SigParser.parse(cycle + link + "1 tab daily x 5 days", ProductContext.EMPTY)
                    .suggestedQuantityText()).isEmpty();
        }
    }

    @Test
    void shouldApplyDailyLimitsAcrossTreatmentPhases_whenTheFrequencyChangesAfterRepeats() {
        String text = "1 tab BID days 1-2, rest day 3, repeat this cycle once more then 2 tab daily x 4 days";
        ParsedSig course = SigParser.parse(text + ". Max 2 tablets daily", ProductContext.EMPTY);
        assertThat(course.suggestedQuantityText()).isEqualTo("16");
        assertThat(course.duration()).isEqualTo("10");
        assertThat(SigParser.parse(text + ". Max 1 tablet daily", ProductContext.EMPTY)
                .suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldCountOverlappingDaysOnlyOnce_whenInferringAnEndFromQuantity() {
        String sig = "1 tab each morning days 1-3. Also 1 at night days 2-4 then 1 tab daily";
        assertThat(SigParser.lengthCoveredBy(sig, ProductContext.EMPTY, java.math.BigDecimal.TEN))
                .isEqualTo(new SigParser.Length("8", "D"));
        assertThat(SigParser.lengthCoveredBy(sig, ProductContext.EMPTY, java.math.BigDecimal.valueOf(5))).isNull();
    }

    @Test
    void shouldWithholdAnUnresolvedOrdinalEnd_evenWithoutAnExplicitThen() {
        String first = "1 comprimé le premier jour ";
        String second = "2 comprimés le deuxième jour";
        for (String link : new String[]{"", "et "}) {
            ParsedSig unresolved = SigParser.parse(first + link + second + " pendant 3 semaines", ProductContext.EMPTY);
            assertThat(unresolved.suggestedQuantityText()).isEmpty();
            assertThat(unresolved.duration()).isEqualTo("0");
            assertThat(unresolved.unreadText()).contains("deuxième jour");
        }
        ParsedSig clear = SigParser.parse(first + "puis " + second, ProductContext.EMPTY);
        assertThat(clear.suggestedQuantityText()).isEqualTo("3");
        assertThat(clear.duration()).isEqualTo("2");
    }

    @Test
    void shouldKeepAnExplicitCourseTriggerDistinctFromASymptomAtEachDose() {
        String trigger = "en cas d’angoisse commencer le traitement puis ";
        String course = "prendre 1 comprimé le matin 1 comprimé le soir pendant 3 mois";
        ParsedSig initiated = SigParser.parse(trigger + course + " même sans symptômes", ProductContext.EMPTY);
        assertThat(initiated.suggestedQuantityText()).isEqualTo("180");
        assertThat(initiated.quantityKind()).isEqualTo(ParsedSig.QuantityKind.FIXED);
        assertThat(initiated.prn()).isFalse();
        assertThat(SigParser.parse(trigger + course, ProductContext.EMPTY).suggestedQuantityText()).isEmpty();
        ParsedSig rescue = SigParser.parse(course + " seulement si besoin à chaque prise", ProductContext.EMPTY);
        assertThat(rescue.prn()).isTrue();
        assertThat(rescue.quantityKind()).isEqualTo(ParsedSig.QuantityKind.BOUND);
        ParsedSig symptom = SigParser.parse("1 tab each morning x 7 days. Hold the day 1 dose if dizzy",
                ProductContext.EMPTY);
        assertThat(symptom.suggestedQuantityText()).isEqualTo("7");
        assertThat(symptom.quantityKind()).isEqualTo(ParsedSig.QuantityKind.BOUND);
        assertThat(symptom.prn()).isFalse();
    }

    @Test
    void shouldNotLoseTheWrittenFrequency_forAnIntervalBetweenRescueDoses() {
        String sig = "5 gouttes en cas de douleur à renouveler toutes les 4 heures pendant 6 mois";
        ParsedSig rescue = SigParser.parse(sig, ProductContext.EMPTY);
        assertThat(rescue.frequencyCode()).isEqualToIgnoringCase("Q4H");
        assertThat(rescue.suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldRequireCompatibleStrengthAndForm_forBareCountsAndMeasuredConcentrations() {
        for (String strength : new String[]{"500", "125"}) {
            boolean single = strength.equals("500");
            String sig = strength + " milligrammes " + (single ? "1 par jour pendant 7 jours"
                    : "2 le matin 1 à midi 2 le soir pendant 4 semaines");
            ProductContext matching = new ProductContext("TABLET", strength + " mg", "mg", "", false, "");
            assertThat(SigParser.parse(sig, matching).suggestedQuantity()).isEqualTo(single ? 7 : 140);
            for (ProductContext other : new ProductContext[]{ProductContext.EMPTY,
                    new ProductContext("TABLET", "250 mg", "mg", "", false, ""),
                    new ProductContext("TABLET", "100 mg/25 mg", "mg", "", false, ""),
                    new ProductContext("SOLUTION", strength + " mg", "mg", "", false, "")}) {
                assertThat(SigParser.parse(sig, other).suggestedQuantityText()).as(sig).isEmpty();
            }
        }
        ProductContext liquid = new ProductContext("ORAL SOLUTION", "100 mg/ml", "ml", "", false, "");
        ParsedSig small = SigParser.parse("1 mg par prise 3 fois par jour pendant 1 mois", liquid);
        assertThat(small.suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldAlignOverlappingDays_onlyWhenTheAdditionalDoseIsExplicit() {
        String before = "1 tab each morning days 1-3. ";
        String later = "1 at night days 2-4";
        ParsedSig combined = SigParser.parse(before + "Also " + later, ProductContext.EMPTY);
        assertThat(combined.suggestedQuantityText()).isEqualTo("6");
        assertThat(combined.duration()).isEqualTo("4");
        assertThat(combined.administrationFrequency()).isEmpty();
        ParsedSig follow = SigParser.parse(before + "Also " + later + " then 1 tab daily for a total of 8 days",
                ProductContext.EMPTY);
        assertThat(follow.suggestedQuantityText()).isEqualTo("10");
        assertThat(follow.duration()).isEqualTo("8");
        assertThat(SigParser.parse(before + "Also " + later + ". Max 2 tablets daily", ProductContext.EMPTY)
                .suggestedQuantityText()).isEqualTo("6");
        assertThat(SigParser.parse(before + later, ProductContext.EMPTY).suggestedQuantityText()).isEmpty();
        assertThat(SigParser.parse(before + "Also " + later + ". Max 1 tab per day", ProductContext.EMPTY)
                .suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldPreserveRestAndElapsedTime_whenTheScheduleDeterminesAllEvents() {
        String course = "1 tab daily days 1-2, rest day ";
        String cycles = ", repeat this cycle twice more";
        ParsedSig rest = SigParser.parse(course + "3" + cycles, ProductContext.EMPTY);
        assertThat(rest.suggestedQuantityText()).isEqualTo("6");
        assertThat(rest.duration()).isEqualTo("9");
        assertThat(SigParser.parse("1 tab daily days 1-2" + cycles, ProductContext.EMPTY)
                .suggestedQuantityText()).isEmpty();
        assertThat(SigParser.parse(course + "4" + cycles, ProductContext.EMPTY).suggestedQuantityText()).isEmpty();
        ParsedSig hourly = SigParser.parse("1 tab q8h for 36 h, first at start", ProductContext.EMPTY);
        assertThat(hourly.suggestedQuantityText()).isEqualTo("5");
        assertThat(hourly.duration()).isEqualTo("1.5");
        assertThat(SigParser.parse("1 tab morning and evening for 36 h", ProductContext.EMPTY)
                .suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldPreserveCompetingNames_whenEitherProductIsSelected() {
        String dose = " 5 milligrammes 1 comprimé chaque matin pendant 3 mois";
        for (String name : new String[]{"", "Corvasal", "Coversyl", "other"}) {
            ProductContext product = name.isEmpty() ? ProductContext.EMPTY
                    : new ProductContext("TABLET", "5 mg", "mg", "", false, name);
            ParsedSig answer = SigParser.parse("Corvasal\tCoversyl" + dose, product);
            assertThat(answer.suggestedQuantityText()).as(name).isEmpty();
            assertThat(answer.unreadText()).isEqualTo("Corvasal\tCoversyl");
            assertThat(answer.action()).isEqualTo(ParsedSig.Action.REVIEW);
            assertThat(answer.administrationFrequency()).isEmpty();
            assertThat(answer.administrationMax().isZero()).isTrue();
        }
        for (String name : new String[]{"Coversyl", "acide folique", "Coversyl perindopril"}) {
            assertThat(SigParser.parse(name + dose, ProductContext.EMPTY).suggestedQuantity()).as(name).isEqualTo(90);
        }
        assertThat(SigParser.parse("Coversyl molsidomine" + dose, ProductContext.EMPTY)
                .suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldCountVolumeOnly_whenASeparateBottleLabelPrecedesTheDose() {
        String sig = "solution buvable flacon de 60 millilitres 1 millilitre par jour pendant 3 semaines";
        for (ProductContext product : new ProductContext[]{ProductContext.EMPTY,
                new ProductContext("ORAL SOLUTION", "1 mg/ml", "ml", "", false, "Risperdal")}) {
            ParsedSig answer = SigParser.parse(sig, product);
            assertThat(answer.suggestedQuantityText()).isEqualTo("21");
            assertThat(answer.quantityUnit()).isEqualToIgnoringCase("ml");
            assertThat(answer.administrationMin().sameValue(ExactAmount.ONE)).isTrue();
        }
        for (String label : new String[]{"flacon de 60 ml par jour pendant 3 semaines", "bottle of 60 ml daily x 7 days"}) {
            assertThat(SigParser.parse(label, ProductContext.EMPTY).suggestedQuantityText()).as(label).isEmpty();
        }
        assertThat(SigParser.parse("60 ml 1 ml par jour pendant 3 semaines", ProductContext.EMPTY)
                .suggestedQuantityText()).isEmpty();
        assertThat(SigParser.parse(sig, new ProductContext("ORAL SOLUTION", "1 mg/ml", "ml", "bottle", false, ""))
                .suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldDistinguishASeparateRenewalFromASecondAdministration() {
        String course = "1 sachet le soir 1 mois à renouveler ";
        for (String number : new String[]{"1", "2"}) {
            ParsedSig supply = SigParser.parse(course + number + " fois", ProductContext.EMPTY);
            assertThat(supply.suggestedQuantityText()).isEqualTo("30");
            assertThat(supply.duration()).isEqualTo("1");
            assertThat(supply.durationUnit()).isEqualTo("M");
        }
        ParsedSig repeat = SigParser.parse("1 injection aujourd’hui à renouveler dans 6 mois", ProductContext.EMPTY);
        assertThat(repeat.suggestedQuantityText()).isEmpty();
        assertThat(repeat.unreadText()).isEqualTo("à renouveler dans 6 mois");
        assertThat(SigParser.parse("1 spray à renouveler toutes les 2 minutes si la crise", ProductContext.EMPTY)
                .suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldCountOnlyTheDaysLeft_whenTheOrdinalStartAndCourseEndAgree() {
        String first = "1 comprimé matin midi et soir le premier jour puis 1 comprimé matin et soir le deuxième jour puis ";
        String last = "à partir du troisième jour 1 comprimé par jour pour un total de 10 jours";
        ParsedSig whole = SigParser.parse(first + last, ProductContext.EMPTY);
        assertThat(whole.suggestedQuantityText()).isEqualTo("13");
        assertThat(whole.duration()).isEqualTo("10");
        assertThat(whole.durationUnit()).isEqualTo("D");
        ParsedSig inclusive = SigParser.parse(first + "du jour 3 au jour 12 inclus 1 comprimé par jour", ProductContext.EMPTY);
        assertThat(inclusive.suggestedQuantityText()).isEqualTo("15");
        assertThat(inclusive.duration()).isEqualTo("12");

        for (String unresolved : new String[]{"1 comprimé par jour tous les jours pendant 10 jours",
                last.replace("troisième", "quatrième"), last.replace("10 jours", "2 jours"),
                "du jour 4 au jour 12 inclus 1 comprimé par jour", "du jour 3 au jour 2 inclus 1 comprimé par jour"}) {
            ParsedSig answer = SigParser.parse(first + unresolved, ProductContext.EMPTY);
            assertThat(answer.suggestedQuantityText()).as(unresolved).isEmpty();
            assertThat(answer.duration()).as(unresolved).isEqualTo("0");
            assertThat(answer.saveBlocker()).isNull();
        }
    }

    @Test
    void shouldUseTheExplicitDailyCount_whenTimesHasALeadingQ() {
        for (String frequency : new String[]{"q4 times per day", "q4times per day", "Q4 TIMES DAILY", "q 4 times a day"}) {
            ParsedSig answer = SigParser.parse("Percocet 1-2 tab po " + frequency + " mitte 7 days", ProductContext.EMPTY);
            assertThat(answer.frequencyCode()).as(frequency).isEqualTo("QID");
            assertThat(answer.suggestedQuantity()).isEqualTo(56);
            assertThat(answer.quantityKind()).isEqualTo(ParsedSig.QuantityKind.BOUND);
            assertThat(answer.prn()).isFalse();
        }
        ParsedSig prn = SigParser.parse("Percocet 1-2 tab po q6times per day prn", ProductContext.EMPTY);
        assertThat(prn.frequencyCode()).isEqualTo("6 times daily");
        assertThat(prn.prn()).isTrue();
        assertThat(prn.suggestedQuantityText()).isEmpty();
        assertThat(prn.unreadText()).isEmpty();
        ParsedSig capped = SigParser.parse("1 tab q6times per day prn, max 3 tabs per day x 10 days", ProductContext.EMPTY);
        assertThat(capped.suggestedQuantity()).isEqualTo(30);
        assertThat(capped.atMost()).isTrue();
    }

    @Test
    void shouldKeepHoursAndUnqualifiedQDistinctFromDailyCounts() {
        String dose = "1-2 tab po ";
        for (String frequency : new String[]{"q4", "q4 times", "q4 times per week", "q4h 4 times per day", "q0 times per day"}) {
            assertThat(SigParser.parse(dose + frequency + " mitte 7 days", ProductContext.EMPTY)
                    .suggestedQuantityText()).as(frequency).isEmpty();
        }
        ParsedSig hourly = SigParser.parse(dose + "q4h mitte 7 days", ProductContext.EMPTY);
        assertThat(hourly.frequencyCode()).isEqualToIgnoringCase("Q4H");
        assertThat(hourly.suggestedQuantity()).isEqualTo(84);
    }

    @Test
    void shouldCountOneMitteSupply_whenAnIntervalFollowsTheSupplyLength() {
        String sig = "Percocet 1 tab po 4 times per day, mitte 30 days";
        for (String suffix : new String[]{" q28 days", ", q28 days", " Q28D.", " q 28 days", ""}) {
            ParsedSig answer = SigParser.parse(sig + suffix, ProductContext.EMPTY);
            assertThat(answer.suggestedQuantity()).as(suffix).isEqualTo(120);
            assertThat(answer.duration()).isEqualTo("30");
            assertThat(answer.durationSpecifiedByUser()).isTrue();
            assertThat(answer.frequencyCode()).isEqualTo("QID");
            assertThat(answer.skippedWords()).isEmpty();
        }
        ParsedSig cycle = SigParser.parse("1 tab BID x 21 days q28d", ProductContext.EMPTY);
        assertThat(cycle.frequencyCode()).contains("21 days of 28");
        assertThat(cycle.suggestedQuantity()).isEqualTo(42);
    }

    @Test
    void shouldRequireAnIndependentScheduleAndOneSupply_whenReadingAReleaseInterval() {
        for (String sig : new String[]{"1 tab mitte 30 days q28 days", "1 tab daily mitte 30 days q0 days",
                "1 tab BID x 7 days then 1 tab mitte 30 days q28 days",
                "1 tab BID x 7 days then 1 tab daily mitte 30 days q28 days"}) {
            assertThat(SigParser.parse(sig, ProductContext.EMPTY).suggestedQuantityText()).as(sig).isEmpty();
        }
    }

    @Test
    void shouldRetainTheCondition_whenItMovesAroundTheSameCourse() {
        String course = "prendre 1 comprimé le matin 1 comprimé le soir pendant 3 mois";
        String condition = "en cas d’angoisse";
        for (String text : new String[]{condition + " " + course, course + " " + condition}) {
            ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);
            assertThat(answer.use()).isEqualTo(ParsedSig.Use.UNRESOLVED);
            assertThat(answer.quantityKind()).isEqualTo(ParsedSig.QuantityKind.WITHHELD);
            assertThat(answer.action()).isEqualTo(ParsedSig.Action.REVIEW);
            assertThat(answer.unreadText()).isEqualTo(condition);
        }
        assertThat(SigParser.parse(course, ProductContext.EMPTY).suggestedQuantity()).isEqualTo(180);
    }

    @Test
    void shouldLabelNonPrnBounds_withoutChangingSavePolicy() {
        for (String text : new String[]{"1 tablet daily x 4 weeks. If dizzy, skip weekends.",
                "1-2 tablets daily x 14 days"}) {
            ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);
            assertThat(answer.quantityKind()).isEqualTo(ParsedSig.QuantityKind.BOUND);
            assertThat(answer.suggestedQuantity()).isEqualTo(28);
            assertThat(answer.prn()).isFalse();
            assertThat(answer.action()).isEqualTo(ParsedSig.Action.NONE);
        }
        assertThat(SigParser.parse("2-1 tablets daily x 7 days", ProductContext.EMPTY).action())
                .isEqualTo(ParsedSig.Action.BLOCK);
    }

    @Test
    void shouldCheckBothSidesOfMidnight_whenTheMaximumMoves() {
        String course = "3 capsules day 1 at 22:00 then 2 capsules day 2 at ";
        String rolling = "maximum 4 capsules in any 24 hours";
        assertThat(SigParser.parse("3 capsules day 1 then 2 capsules day 2. " + rolling, ProductContext.EMPTY)
                .suggestedQuantityText()).isEmpty();
        for (String pattern : new String[]{"%s. %s", "%2$s. %1$s"}) {
            assertThat(SigParser.parse(pattern.formatted(course + "06:00", rolling), ProductContext.EMPTY)
                    .suggestedQuantityText()).isEmpty();
            for (String cap : new String[]{"maximum 4 capsules per day", "maximum 4 capsules per calendar day"}) {
                assertThat(SigParser.parse(pattern.formatted(course + "06:00", cap), ProductContext.EMPTY)
                        .suggestedQuantity()).isEqualTo(5);
            }
            assertThat(SigParser.parse(pattern.formatted(course + "22:00", rolling), ProductContext.EMPTY)
                    .suggestedQuantity()).isEqualTo(5);
        }
    }

    @Test
    void shouldReadTheCountAsPartOfTheMaximum_whenTheUnitPrecedesTheLimit() {
        String course = "1 gélule 1 jour sur 2 pendant 1 semaine puis "
                + "1 gélule le matin le midi et le soir pendant 3 jours ";
        for (String cap : new String[]{"avec 4 gélules maximum par jour",
                "maximum 4 gélules par jour pendant tout le traitement"}) {
            assertThat(SigParser.parse(course + cap, ProductContext.EMPTY).suggestedQuantity()).isEqualTo(13);
            assertThat(SigParser.parse(course + cap.replace("4", "2"), ProductContext.EMPTY)
                    .suggestedQuantityText()).isEmpty();
        }
    }

    @Test
    void shouldKeepTheDailyTotalWithoutPrescribingAveragePortions() {
        var tablets = new ProductContext("TABLET", "100 mg", "mg", "", false, "");
        for (String division : new String[]{"in 3 divided doses", "divided TID"}) {
            String course = "300 mg/day " + division + " x 10 days";
            ParsedSig answer = SigParser.parse(course, tablets);
            assertThat(answer.suggestedQuantity()).isEqualTo(30);
            assertThat(answer.division()).isEqualTo(new ParsedSig.Division(ExactAmount.of(300), "mg", 3,
                    division.endsWith("TID") ? "TID" : ""));
            assertThat(answer.administrationMin().isZero()).isTrue();
            assertThat(answer.administrationMax().isZero()).isTrue();
            assertThat(answer.administrationFrequency()).isEqualTo(answer.division().frequency());
            for (int cap : new int[]{90, 100, 150}) {
                ParsedSig capped = SigParser.parse(course + ". Maximum " + cap + " mg per dose", tablets);
                assertThat(capped.suggestedQuantityText()).isEmpty();
                assertThat(capped.action()).isEqualTo(ParsedSig.Action.REVIEW);
            }
        }
        ParsedSig explicit = SigParser.parse("100 mg TID x 10 days. Maximum 100 mg per dose", tablets);
        assertThat(explicit.suggestedQuantity()).isEqualTo(30);
        assertThat(explicit.administrationMax()).isEqualTo(ExactAmount.ONE);
    }

    @Test
    void shouldRequireProductEvidence_whenAUnitlessCountFollowsStrength() {
        String course = "lévofloxacine 500 milligrammes 1 par jour pendant 7 jours";
        var tablets = new ProductContext("TABLET", "500 mg", "mg", "", false, "");
        String named = "azithromycine comprimés 500 milligrammes 1 par jour pendant 3 jours";
        assertThat(SigParser.parse(named, ProductContext.EMPTY).suggestedQuantity()).isEqualTo(3);
        assertThat(SigParser.parse(course, tablets).suggestedQuantity()).isEqualTo(7);
        for (var product : new ProductContext[]{ProductContext.EMPTY, ProductContext.ofForm("TABLET"),
                new ProductContext("TABLET", "250 mg", "mg", "", false, ""),
                new ProductContext("SOLUTION", "500 mg/5 mL", "mg", "", false, "")}) {
            assertThat(SigParser.parse(course, product).suggestedQuantityText()).isEmpty();
        }
    }

    @Test
    void shouldWithholdSupply_whenAllocationIsMissing() {
        for (String text : new String[]{"vitamine b12 3 ampoules par semaine pendant 2 mois",
                "dacudoses en collyre en lavage des yeux 2 application matin et soir pendant 2 semaines puis arrêt"}) {
            ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);
            assertThat(answer.unreadText()).isNotEmpty();
            assertThat(answer.suggestedQuantityText()).isEmpty();
            assertThat(answer.action()).isEqualTo(ParsedSig.Action.REVIEW);
        }
    }

    private static SigReading reading(String text) {
        return SigStepComposer.compose(SigPhraseParser.parse(SigLexer.read(SigText.of(text)),
                ProductForm.of(ProductContext.EMPTY)));
    }

    @Test
    void shouldDistinguishEqualTotals_whenTreatmentWindowsDiffer() {
        String course = "2 comprimés le matin et 1 le soir pendant 1 semaine ";
        String second = "1 comprimé le matin pendant 3 semaines";
        String ambiguous = course + "et " + second;
        assertThat(reading(ambiguous).steps().getLast().relation()).isEqualTo(SigReading.Relation.UNRESOLVED);
        ParsedSig result = SigParser.parse(ambiguous, ProductContext.EMPTY);
        assertThat(result.suggestedQuantityText()).isEmpty();
        assertThat(result.unreadText()).isEqualTo("et " + second);
        assertThat(result.durationSpecifiedByUser()).isFalse();
        assertThat(result.saveBlocker()).isNull();
        assertThat(SigParser.parse(course + "puis " + second, ProductContext.EMPTY)
                .suggestedQuantityText()).isEqualTo("42");
    }

    @Test
    void shouldKeepDistinctWithinDaySlotsAndExplicitSuccessors() {
        String slots = "2 comprimés le matin puis 1 comprimé à midi puis 2 comprimés le soir pendant 4 semaines";
        assertThat(reading(slots).steps()).hasSize(1);
        assertThat(SigParser.parse(slots, ProductContext.EMPTY).suggestedQuantity()).isEqualTo(140);
        assertThat(reading("1 tablet daily x 7 days then 2 tablets daily x 14 days").steps().getLast().relation())
                .isEqualTo(SigReading.Relation.SUCCESSIVE);
    }

    @Test
    void shouldRetainExplicitFrequency_whenAConditionQualifiesACountableDose() {
        ParsedSig answer = SigParser.parse("Take 1 tablet BID if BP 120-140 for 7 days", ProductContext.EMPTY);
        assertThat(answer.use()).isEqualTo(ParsedSig.Use.CONDITIONAL);
        assertThat(answer.administrationFrequency()).isEqualTo("BID");
        assertThat(answer.quantityKind()).isEqualTo(ParsedSig.QuantityKind.BOUND);
    }

    @Test
    void shouldMapOriginalOffsets_whenAccentsAndWhitespaceCollapse() {
        String phrase = "Arre\u0302ter\t  aujourd’hui";
        String written = "Prendre 1 comprime\u0301 par jour pendant 4 semaines.\r\n  " + phrase + ".";
        SigTokens tokens = SigLexer.read(SigText.of(written));
        SigText.Span span = tokens.span(tokens.size() - 3, tokens.size() - 1);
        assertThat(span.start()).isEqualTo(written.indexOf(phrase));
        assertThat(span.end()).isEqualTo(written.length() - 1);
        assertThat(SigParser.parse(written, ProductContext.EMPTY).unreadText()).isEqualTo(phrase);
    }
}
