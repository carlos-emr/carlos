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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link MisspeltWords}: which misspelt words are read as the dosing word that was meant. A word that
 * could be two of them is not guessed at, and neither is a number.
 *
 * @since 2026-12-23
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("MisspeltWords: mended only when one word is possible")
class MisspeltWordsUnitTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "take 1 tabelt dialy x 4 weks          | take 1 tablet daily x 4 weeks",
        "2 tablts twcie daily                  | 2 tablets twice daily",
        "1 capusle evry morining               | 1 capsule every morning",
        "2 pufs at bedtme                      | 2 puff at bedtime",
        "1 spray in each nostirl               | 1 spray in each nostril",
        "1 tab nite                            | 1 tab night",
        "2 inhalers pls                        | 2 inhalers please",
        "1 tab with bkfst                      | 1 tab with breakfast",
        "1 tab befroe suppr as neded           | 1 tab before supper as needed",
        "swish and swalow regulary             | swish and swallow regularly"})
    void shouldReadTheWordThatWasMeant_forOneSlip(String written, String read) {
        assertThat(words(written)).isEqualTo(read);
    }

    /** A unit or a period counts something. Without a number before it, the word may be anything. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"take tabelt daily", "for weks", "drosp of it"})
    void shouldLeaveAUnitAlone_withoutANumberBeforeIt(String written) {
        assertThat(words(written)).isEqualTo(written);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "1 tab weeky",                         // weekly or week
        "1 tab dairy", "as strong as ever",    // words of their own
        "tow tabs daily", "1 tab for sevn d",  // numbers
        "1 tab dly", "1 tab wkl",              // too short to be sure
        "1 tab faily",                         // the first letter is never wrong
        "1 tab xdaily"})
    void shouldLeaveTheWordUnread_whenItMayBeAnotherOne(String written) {
        assertThat(words(written)).isEqualTo(written);
    }

    /** The notice on the card quotes what was typed. */
    @ParameterizedTest(name = "{0}")
    @CsvSource({"dialy, daily", "Bedtme, bedtime"})
    void shouldKeepWhatWasTyped_asTheTextOfAMendedToken(String typed, String word) {
        SigToken token = MisspeltWords.mended(SigLexer.tokenize("1 tab " + typed)).at(2);

        assertThat(token.word()).isEqualTo(word);
        assertThat(token.text()).isEqualTo(typed);
    }

    private static String words(String written) {
        SigTokens tokens = MisspeltWords.mended(SigLexer.tokenize(written));
        List<String> words = new ArrayList<>();
        for (int i = 0; !tokens.isEnd(i); i++) {
            words.add(tokens.at(i).word());
        }
        return String.join(" ", words);
    }
}
