/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins the shipped form of the qualifier pattern the passage-boundary code uses after a sentence end (SpotBugs REDOS
 * finding on the pull request): possessive repetitions, with the optional prefix written as a group whose last
 * alternative is empty rather than as a quantified group (the first possessive form still drew the finding). It must
 * answer exactly as the original pattern did, and a hostile run of digits or blanks must cost one pass, not one
 * backtrack per character. The original text is copied here as the oracle.
 */
@Tag("unit")
class ChartUpdateSuffixQualifierPatternUnitTest {
    private static final Pattern ORIGINAL = Pattern.compile(
            "(?i)(?:[-*•][ \\t]*|[0-9]+[.)][ \\t]+)?(?:ruled out|not confirmed|resolved|cancelled|if\\b|unless\\b|when\\b)");

    private static Pattern shipped() throws Exception {
        var field = Class.forName(ChartUpdateProposals.class.getName() + "$PassageBoundaries").getDeclaredField("SUFFIX_QUALIFIER");
        field.setAccessible(true);
        return (Pattern) field.get(null);
    }

    @Test
    void shouldAnswerAsTheOriginalPatternDid_forEveryShapeOfPrefixAndQualifier() throws Exception {
        Pattern shipped = shipped();
        List<String> corpus = List.of(
                "ruled out", "Ruled Out", "not confirmed", "resolved", "cancelled", "if", "if ", "iffy", "unless", "when", "whenever",
                "- ruled out", "-ruled out", "*   resolved", "• cancelled", "•cancelled", "1. resolved", "12) not confirmed",
                "1.resolved", "1 . resolved", "1.   unless", "- ", "-", "1.", "1. ", "123", "", " ruled out", "x resolved",
                "-- resolved", "1.2. resolved", "1)\tif x", "-\t\tif", "10.  when needed", "resolve", "cancel", "not  confirmed",
                "1" + "0".repeat(5000) + ". resolved", "1" + "0".repeat(5000) + "x resolved", "-" + " ".repeat(5000) + "if",
                "-" + " ".repeat(5000) + "x", "1." + " ".repeat(5000) + "when", "1." + " ".repeat(5000));
        for (String text : corpus) {
            assertThat(shipped.matcher(text).lookingAt()).as("lookingAt on %.40s (%d chars)", text, text.length())
                    .isEqualTo(ORIGINAL.matcher(text).lookingAt());
        }
    }

    /** The caller applies the pattern with a region inside the whole text, so prefix-like text sits mid-string. */
    @Test
    void shouldAnswerAsTheOriginalPatternDid_atEveryStartOffsetOfAWholeText() throws Exception {
        Pattern shipped = shipped();
        List<String> texts = List.of(
                "Pneumonia. - ruled out on imaging. 2. resolved by May; 3) not confirmed. * if worse, call. • cancelled",
                "Dose 12. 1. unless told otherwise, 10) when needed -  resolved -- if  1.2. cancelled",
                "No prefix here: resolved, ruled out, if, unless, when. Only a prefix: - * • 1. 22) \t",
                "ends on a prefix 1.", "ends on a bullet -", "1" + "0".repeat(300) + ". resolved " + "-" + " ".repeat(300) + "if");
        for (String text : texts) {
            for (int start = 0; start <= text.length(); start++) {
                assertThat(shipped.matcher(text).region(start, text.length()).lookingAt())
                        .as("region lookingAt at offset %d of %.30s", start, text)
                        .isEqualTo(ORIGINAL.matcher(text).region(start, text.length()).lookingAt());
            }
        }
    }

    @Test
    void shouldFinishInOnePass_whenTheTextIsAHostileRunOfDigitsOrBlanks() throws Exception {
        Pattern shipped = shipped();
        for (String hostile : List.of("1".repeat(2_000_000), "-" + " ".repeat(2_000_000), "1." + " ".repeat(2_000_000),
                "1".repeat(2_000_000) + ".")) {
            long started = System.nanoTime();
            assertThat(shipped.matcher(hostile).lookingAt()).isFalse();
            long millis = (System.nanoTime() - started) / 1_000_000;
            // One pass over two million characters takes a few milliseconds; the bound is generous so a loaded machine is not flaky.
            assertThat(millis).as("time for %.8s... of %d chars", hostile, hostile.length()).isLessThan(2_000L);
        }
    }
}
