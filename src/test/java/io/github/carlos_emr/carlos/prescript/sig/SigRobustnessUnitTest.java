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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/**
 * What holds for every text a prescriber can type, however strange: the parser answers, it answers quickly, and the
 * fields of one answer agree with each other.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigParser with any text")
class SigRobustnessUnitTest {

    private static final int TEXTS = 5_000;
    private static final int LONGEST = 25;
    private static final int LONGEST_FREQUENCY = 120;
    /** Far above the few hundredths of a second it takes, so that only text that is read again and again fails. */
    private static final Duration PATIENCE = Duration.ofSeconds(5);

    private static final List<String> FORMS = List.of("", "TABLET", "CAPSULE", "OPHTHALMIC SOLUTION", "OTIC SOLUTION",
            "SUSPENSION", "CREAM", "METERED DOSE AEROSOL", "PATCH", "POWDER FOR SOLUTION", "NASAL SPRAY");
    private static final List<String> STRENGTHS = List.of("", "", "500.0mg", "250.0mg/5.0ml", "875.0mg 125.0mg",
            "100.0unit/ml", "25mcg/hr", "0.5%", "nonsense", "/", "0mg", "1e9mg");

    private static final List<String> PIECES = Arrays.asList(("take apply instill inhale use give insert 1 2 3 0 1/2 1/0"
            + " 0.5 .5 5. 1,000 10,5 1-2 2-1 1/2-1 2/3/4 1.2.3 99999999999999999999 -3 one two half ½ 1½ ² ٣ tab tabs"
            + " tablet tablet(s) cap mL ml mg mcg g units IU % puff drop drops gtt patch application dose doses po PO"
            + " OD od OS ou OU SC bid BID tid QID qhs qam q4h q4-6h q0h q6h/ prn PRN daily weekly monthly every other"
            + " day days week weeks month hours hour minutes on off x X for in at of the a and or & + / - – , . ; : ( )"
            + " [ ] # * = < > ? ! \" ' then stop hold skip except if when until before after with without food pain"
            + " max maximum mitte dispense repeat may not no do don't extra increase taper to by left right both each"
            + " eye eyes ear nostril morning noon night bedtime am pm 8 8am 8:00 25:99 20:00h 2026-12-22 mon wed fri"
            + " sunday january 7 14 30 7/7 21/28 2/52 day1 days1-5 xyzzy qwerty é 漢字 \n \t \u00a0 \u200b \ud83d\ude00"
            + " prendre fois par jour pendant jours comprimé").split(" "));

    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {1, 2, 3, 4})
    void shouldGiveAConsistentAnswer_forAnyMixtureOfWords(long seed) {
        Random random = new Random(seed);
        List<String> found = new ArrayList<>();
        for (int n = 0; n < TEXTS; n++) {
            StringBuilder text = new StringBuilder();
            for (int left = 1 + random.nextInt(LONGEST); left > 0; left--) {
                text.append(one(random, PIECES)).append(random.nextInt(6) == 0 ? "" : " ");
            }
            check(text.toString(), random, found);
        }
        assertThat(found).isEmpty();
    }

    /** Ordinary directions with a word lost, doubled or moved, as they are while someone is still typing. */
    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {5, 6})
    void shouldGiveAConsistentAnswer_whileTheTextIsBeingEdited(long seed) {
        List<String> directions = List.of(
                "Take 1-2 tabs PO q4-6h prn for pain x 7 days, max 8 tabs daily. Dispense 56 tablets",
                "Take 4 tabs daily x 3 days, then 3 tabs daily x 3 days, then 2 tabs daily x 3 days, then stop",
                "Instill 1 drop in each eye QID x 7 days, then BID x 7 days, then daily x 7 days",
                "Take 1 tab in the morning and 2 tabs at bedtime, 21 days on, 7 days off, x 3 cycles",
                "Apply 1 patch every 72 hours x 30 days, rotate sites, do not cut",
                "Take 500 mg (2 tabs of 250 mg) by mouth three (3) times daily for ten (10) days with food",
                "Prendre 1 comprimé 2 fois par jour pendant 10 jours au besoin");
        Random random = new Random(seed);
        List<String> found = new ArrayList<>();
        for (int n = 0; n < TEXTS; n++) {
            List<String> words = new ArrayList<>(List.of(one(random, directions).split(" ")));
            for (int edits = 1 + random.nextInt(3); edits > 0; edits--) {
                int at = random.nextInt(words.size());
                switch (random.nextInt(4)) {
                    case 0 -> words.remove(at);
                    case 1 -> words.add(at, words.get(random.nextInt(words.size())));
                    case 2 -> words.add(random.nextInt(words.size()), words.remove(at));
                    default -> words.set(at, words.get(at).substring(0, random.nextInt(words.get(at).length() + 1)));
                }
            }
            check(String.join(" ", words), random, found);
        }
        assertThat(found).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"1 ", "1/", "1-", "(", ")", "((1 tab) ", "(1 ", "and ", "then ", "x 7 days ",
            "1 tab daily then ", "take 1 tab BID, ", "or 1 tab ", "for 1 of ", "1 tab at 8 am and ", "mon wed ",
            "q", "½", "every other ", "2 (two) ", "max 4 ", "not ", "#7 ", ". ", "\n", "a", "a ", "1000000000",
            "tablet(s) ", "1 drop OU ", "500 mg/"})
    void shouldAnswerInTime_forTheLongestText(String piece) {
        String text = piece.repeat(SigText.MAX_LENGTH / piece.length());

        for (String form : List.of("", "TABLET", "OPHTHALMIC SOLUTION")) {
            assertTimeout(PATIENCE, () -> SigParser.parse(text, ProductContext.ofForm(form)));
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "Take 1 tab on day 2147483647",
            "Take 1 tab every 1000000000 weeks x 7 days",
            "Take 1 tab every 620000000 weeks x 7 days",
            "Take 1 tab x 1000000000 days, 1000000000 days off",
            "Take 1 tab daily on days 1-5 every 500000000 weeks",
            "Take 1 tab daily x 1e100000000 days",
            "Take 1e100000000 tabs daily x 7 days",
            "Take one thousand thousand thousand thousand thousand tabs daily x 7 days"})
    void shouldFailClosedQuickly_forAdversarialNumericOverflows(String text) {
        ParsedSig parsed = assertTimeout(PATIENCE, () -> SigParser.parse(text, ProductContext.ofForm("TABLET")));
        assertThat(fault(parsed)).isEmpty();
        assertThat(parsed.suggestedQuantity()).isZero();
    }

    private static void check(String text, Random random, List<String> found) {
        ProductContext product = new ProductContext(one(random, FORMS), one(random, STRENGTHS), "", "", false,
                random.nextInt(4) == 0 ? "Tylenol No. 3" : "");
        String about = "\"" + text + "\" of " + product.drugForm() + " " + product.dosage();
        ParsedSig answer;
        try {
            answer = SigParser.parse(text, product);
        } catch (RuntimeException e) {
            found.add(about + ": " + e);
            return;
        }
        String fault = fault(answer);
        if (!fault.isEmpty()) {
            found.add(about + ": " + fault);
        } else if (!answer.equals(SigParser.parse(text, product))) {
            found.add(about + ": another answer the second time");
        }
    }

    /** What contradicts itself in an answer, or nothing. */
    private static String fault(ParsedSig answer) {
        if (answer.equals(ParsedSig.EMPTY)) {
            return "";
        }
        boolean counted = answer.suggestedQuantity() > 0;
        if (answer.suggestedQuantity() < 0 || counted == (answer.noQuantityReason() != null)) {
            return "either a quantity or a reason: " + answer;
        }
        if ((answer.noQuantityReason() == NoQuantityReason.UNREAD_TEXT) == answer.unreadText().isEmpty()) {
            return "unread text is shown with its reason: " + answer;
        }
        if (counted && !answer.clarifications().isEmpty()) {
            return "a quantity beside a question: " + answer;
        }
        if (answer.saveBlocker() != null && !answer.clarifications().contains(answer.saveBlocker())) {
            return "a question that is not listed: " + answer;
        }
        if (!answer.clarifications().isEmpty() && answer.suggestionSites() != 0) {
            return "a multiplier beside a question: " + answer;
        }
        if (answer.suggestionSites() < 0 || answer.suggestionSites() > 2
                || answer.suggestionSites() == 2 == answer.pairedPlace().isEmpty()) {
            return "two places have a name: " + answer;
        }
        if (counted && answer.minDose().isAbove(answer.maxDose())) {
            return "a quantity for a range from high to low: " + answer;
        }
        if (answer.maxDose().isZero() && !answer.minDose().isZero()) {
            return "only the smaller dose of a range: " + answer;
        }
        if (answer.duration().equals("0") == answer.durationSpecifiedByUser()) {
            return "a length nobody wrote: " + answer;
        }
        return answer.frequencyCode().length() > LONGEST_FREQUENCY ? "a frequency too long to save: " + answer : "";
    }

    private static <T> T one(Random random, List<T> choices) {
        return choices.get(random.nextInt(choices.size()));
    }
}
