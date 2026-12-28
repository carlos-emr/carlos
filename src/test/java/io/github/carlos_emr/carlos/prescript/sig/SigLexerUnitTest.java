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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link SigLexer}: every spelling of a word, number or symbol becomes one token.
 *
 * <p>The tables show each token as its agreed spelling. A number is shown by its value, and a token that is neither a
 * number, a word nor a symbol by its kind.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigLexer: one token for every spelling")
class SigLexerUnitTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 1/2 tabs BID             | take 3/2 tabs bid",
        "1½ tab                          | 3/2 tab",
        "½ tab                           | 1/2 tab",
        "1-1/2 tabs                      | 3/2 tabs",
        "1-½ tabs                        | 3/2 tabs",
        "1 and 1/2 tabs                  | 3/2 tabs",
        "1&1/2 tabs                      | 3/2 tabs",
        "one and a half tabs             | 3/2 tabs",
        "half a tablet                   | 1/2 a tablet",
        "a half tablet                   | 1/2 tablet",
        "3/4 tab                         | 3/4 tab",
        ".5 mL                           | 0.5 ml",
        "2.5mL                           | 2.5 ml",
        "1,000 mg                        | 1000 mg",
        "1,000,000 units                 | 1000000 units",
        "1,5 mg                          | 1.5 mg",
        "one hundred mg                  | 100 mg",
        "twenty-five mg                  | 25 mg",
        "twenty five mg                  | 25 mg",
        "five hundred mg                 | 500 mg",
        "ii gtts                         | 2 gtts",
        "i tab                           | 1 tab"
    })
    void shouldReadOneValue_forEverySpellingOfANumber(String written, String expected) {
        assertThat(read(written)).isEqualTo(expected);
    }

    /** A number written in digits and in words is one number, so it is never added up or multiplied. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "two (2) tablets                       | 2 tablets",
        "2 (two) tablets                       | 2 tablets",
        "one (1)                               | 1",
        "two (2) times daily for ten (10) days | 2 times daily for 10 days",
        "two (3) tablets                       | 2 ( 3 ) tablets"
    })
    void shouldReadOneNumber_whenItIsRepeatedInBrackets(String written, String expected) {
        assertThat(read(written)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "250/50     | RATIO:250/50",
        "120/80     | RATIO:120/80",
        "2/52       | RATIO:2/52",
        "1,5 tabs   | UNREADABLE_NUMBER:1,5 tabs",
        "1,8,15     | 1 , 8 , 15",
        "1/0 tab    | UNREADABLE_NUMBER:1/0 tab",
        "1.2.3      | UNREADABLE_NUMBER:1.2.3",
        "8:30 am    | CLOCK_TIME:8:30 am",
        "2026-12-22 | DATE:2026-12-22",
        "HR > 100   | MEASUREMENT:heart rate > 100",
        "≥ 140      | >= 140",
        "1-2 tabs   | 1 - 2 tabs",
        "1/2-1 tab  | 1/2 - 1 tab"
    })
    void shouldNotTakeForAnAmount_whatIsWrittenAsSomethingElse(String written, String expected) {
        assertThat(read(written)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "b.i.d.                 | bid",
        "B.I.D. PRN             | bid prn",
        "p.o.                   | po",
        "per os                 | po",
        "q.am                   | qam",
        "q.4h                   | q 4 h",
        "q4h                    | q 4 h",
        "q4-6h                  | q 4 - 6 h",
        "q-6-h                  | q 6 - h",
        "w/o food               | without food",
        "w/ food                | with food",
        "+/- food               | with food",
        "s/c                    | sc",
        "1 tab. BID             | 1 tab bid",
        "max. 4 tabs            | max 4 tabs",
        "once-daily             | once daily",
        "every-other-day        | every other day",
        "3-times-daily          | 3 times daily",
        "BID times 7 days       | bid x 7 days",
        "90 days' supply        | 90 days supply",
        "followed by            | then",
        "table spoon            | tablespoon",
        "bed time               | bedtime",
        "M/W/F                  | mon / wed / fri",
        "M W Fri                | mon wed fri",
        "2 t/w                  | 2 t / w",
        "1 m/w/f                | 1 mon / wed / fri",
        "1 t Mon, Wed           | 1 t mon , wed",
        "1W, R EYE              | 1 w , r eye",
        "for 1 m, R ear         | for 1 m , r ear",
        "on T/R                 | on tue / thu",
        "M-F                    | mon - fri"
    })
    void shouldReadOneWord_forEverySpellingOfAnAbbreviation(String written, String expected) {
        assertThat(read(written)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "500mgBID  | 500 mg bid",
        "1tabdaily | 1 tab daily",
        "2xday     | 2 x day",
        "bidx10d   | bid x 10 d",
        "x10d      | x 10 d",
        "B12       | b12",
        "A1C       | MEASUREMENT:a1c",
        "Q10       | q10",
        "COVID-19  | covid-19",
        "x-ray     | x-ray"
    })
    void shouldSplitWordsRunTogether_butKeepNamesWhole(String written, String expected) {
        assertThat(read(written)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "1 jour sur 2                                | qod",
        "un jour sur deux                            | qod",
        "1 jour sur deux                             | qod",
        "un jour sur 2                               | qod",
        "1 comprimé le soir 1 jour sur 2             | 1 tablet the evening qod",
        "prendre 2,1 jour sur 2                      | take 2.1 day sur 2",
        "prendre 2/1 jour sur 2                      | take RATIO:2/1 day sur 2",
        "1 jour sur 2 à 3 semaines                   | 1 day sur 2 to 3 weeks",
        "un comprimé matin et soir                   | 1 tablet morning and evening",
        "1 à 2 comprimés au besoin                   | 1 to 2 tablet prn",
        "deux gouttes                                | 2 drops",
        "1 comprimé 3 fois par jour pendant 7 jours  | 1 tablet 3 times per day for 7 days",
        "1 comprimé pendant vingt-huit jours         | 1 tablet for 28 days",
        "1 goutte BID OU x 7 jours                   | 1 drops bid ou x 7 days",
        "4 gouttes AU BID                            | 4 drops au bid",
        "4 gouttes au coucher                        | 4 drops at bedtime",
        "1 comprimé BID selon avis                   | 1 tablet bid as directed"
    })
    void shouldReadEnglishWords_fromAFrenchDirection(String written, String expected) {
        assertThat(read(written)).isEqualTo(expected);
    }

    /** "ou" is "or" in a French sentence and both eyes in an English one. */
    @Test
    void shouldReadOuAsOr_onlyInAFrenchSentence() {
        assertThat(read("1 ou 2 comprimés par jour")).isEqualTo("1 or 2 tablet per day");
        assertThat(read("1 drop ou BID")).isEqualTo("1 drop ou bid");
    }

    /** The dot of an abbreviation ends no sentence, unless advice begins after it. */
    @Test
    void shouldKeepTheFullStop_whenAdviceFollowsAnAbbreviation() {
        assertThat(read("b.i.d. Check BP weekly")).isEqualTo("bid . check MEASUREMENT:bp weekly");
        assertThat(read("b.i.d. for 7 days")).isEqualTo("bid for 7 days");
    }

    @Test
    void shouldMarkTheWord_whenItsPluralIsOptional() {
        SigTokens tokens = SigLexer.tokenize("in the affected eye(s) or the eye");

        assertThat(tokens.asList()).filteredOn(token -> token.is("eye"))
                .extracting(SigToken::hasOptionalPlural).containsExactly(true, false);
    }

    /** Every character of a direction belongs to one token or is blank, so nothing is skipped without a trace. */
    @ParameterizedTest
    @ValueSource(strings = {
        "Take one (1) tab. b.i.d. (with food) x 10/7, then 1/2 tab q.4-6h PRN; max. 4 tabs/24 h!",
        "Instill 1 gtt O.D. & 2 gtts O.S. Q2H\nwhile awake – 5 × daily ½ “dose” [see note] #30 @ 8:30",
        "Prendre 1½ comprimé(s) au besoin, jusqu'à 3 fois par jour \u200b pendant 1,5 semaine",
        "~`!@#$%^&*()_+-={}[]|\\:;'<>?,./ 5% µg 2026-12-22 \uD83D\uDC8A é"
    })
    void shouldCoverEveryCharacter_ofTheDirection(String written) {
        List<SigToken> tokens = SigLexer.tokenize(written).asList();

        int end = 0;
        for (SigToken token : tokens) {
            assertThat(token.start()).isGreaterThanOrEqualTo(end);
            assertThat(written.substring(end, token.start())).matches(gap -> gap.chars()
                    .allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\u200b'), "blank");
            assertThat(token.text()).isEqualTo(written.substring(token.start(), token.end()));
            end = token.end();
        }
        assertThat(written.substring(end)).isBlank();
    }

    @Test
    void shouldGiveNoTokens_withoutADirection() {
        assertThat(SigLexer.tokenize(null).asList()).isEmpty();
        assertThat(SigLexer.tokenize(" \t ").asList()).isEmpty();
    }

    @Test
    void shouldGuardMixedFractionsAndCompoundNumbers_inEnglishAndFrench() {
        // 5e: header and day-range numbers do not merge with a following fraction.
        assertThat(read("Day 1 1/2 tab")).isEqualTo("day 1 1/2 tab");
        assertThat(read("Days 1-3 1/2 tab")).isEqualTo("days 1 - 3 1/2 tab");
        assertThat(read("Day 1 and 1/2 tab")).isEqualTo("day 1 and 1/2 tab");
        // 5e: compound English numbers including hundred/thousand + tens-units.
        assertThat(read("one hundred and twenty-five mg")).isEqualTo("125 mg");
        assertThat(read("two hundred thirty five mg")).isEqualTo("235 mg");
        assertThat(read("one thousand two hundred and fifty mg")).isEqualTo("1250 mg");
        assertThat(read("one hundred thousand units")).isEqualTo("100000 units");

        // 5f: "an" only triggers French mode in year context, never in English remarks.
        assertThat(SigLexer.tokenize("Take 1 tab q8h (an)").isFrench()).isFalse();
        assertThat(SigLexer.tokenize("Take 1 tab an.").isFrench()).isFalse();
        assertThat(SigLexer.tokenize("an 8 mg tab").isFrench()).isFalse();
        assertThat(SigLexer.tokenize("1 tab daily x 1 an").isFrench()).isTrue();
        assertThat(SigLexer.tokenize("1 comprimé par an").isFrench()).isTrue();
        assertThat(SigLexer.tokenize("1/an").isFrench()).isTrue();

        // 5f: French number compounds and fail-closed quatre-vingt*.
        assertThat(read("prendre un - deux comprimés")).isEqualTo("take 1 - 2 tablet");
        assertThat(read("prendre un comprimé vingt-huit jours")).isEqualTo("take 1 tablet 28 days");
        assertThat(read("prendre un comprimé vingt-et-un jours")).isEqualTo("take 1 tablet 21 days");
        assertThat(read("prendre quatre-vingt comprimés")).contains("UNREADABLE_NUMBER:");
        assertThat(read("prendre quatre-vingts comprimés")).contains("UNREADABLE_NUMBER:");
        assertThat(read("prendre quatre-vingt-dix comprimés")).contains("UNREADABLE_NUMBER:");
    }

    private static String read(String written) {
        return SigLexer.tokenize(written).asList().stream().map(SigLexerUnitTest::shown)
                .collect(Collectors.joining(" "));
    }

    private static String shown(SigToken token) {
        return switch (token.kind()) {
            case NUMBER -> decimalOrFraction(token.value());
            case WORD, PUNCTUATION, COMPARISON -> token.word();
            case LINE_BREAK -> "LINE_BREAK";
            case UNREADABLE_NUMBER -> token.kind() + ":" + token.text();
            default -> token.kind() + ":" + token.word();
        };
    }

    private static String decimalOrFraction(ExactAmount value) {
        return value.wholeValue() >= 0 ? String.valueOf(value.wholeValue()) : value.toString();
    }
}
