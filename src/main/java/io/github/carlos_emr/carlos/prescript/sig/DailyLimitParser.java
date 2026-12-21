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

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Reads the daily dose ceilings written in directions ({@code max 8 tablets per day},
 * {@code do not exceed 4 tabs in 24 hours}) and checks a dose and a frequency against them. A bound
 * written inside a monitoring or supply note ({@code check BP up to twice daily}) is not a ceiling.
 *
 * @since 2026-12-20
 */
public final class DailyLimitParser {

    /** Shared stateless default instance. */
    public static final DailyLimitParser DEFAULT = new DailyLimitParser();

    /**
     * One daily ceiling as written.
     *
     * @param amount String the written amount (digits or a number word), or {@code null} when the
     *               ceiling states no amount a day
     * @param unit   String the word written after the amount, or {@code null} when none is written
     * @param span   TextSpan where the ceiling is written in the text it was read from
     * @since 2026-12-20
     */
    public record DailyLimit(String amount, String unit, TextSpan span) {}

    private static final Pattern NOTE_TEXT = Pattern.compile("(?:" + NON_DOSING_CLAUSE.pattern() + ")[^.,;()\\r\\n]*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOTE_BOUND = Pattern.compile(
            "\\bup\\h++to\\h++(?:once|twice|thrice|" + COUNT + "\\h*+(?:times?|hours?|days?|weeks?|months?))\\b",
            Pattern.CASE_INSENSITIVE);

    /**
     * Returns a matcher over daily dose limit clauses in {@code instructions}, ignoring bounds
     * written inside monitoring or supply notes (such as {@code check BP up to twice daily}). Such a
     * bound is set aside as spaces of its own length, so the matcher's offsets index {@code instructions}.
     *
     * @param instructions String full written directions
     * @return Matcher matcher positioned at the start of normalized text
     */
    private Matcher dailyLimits(String instructions) {
        String text = NOTE_TEXT.matcher(instructions).replaceAll(note ->
                Matcher.quoteReplacement(NOTE_BOUND.matcher(note.group())
                        .replaceAll(bound -> " ".repeat(bound.end() - bound.start()))));
        return DAILY_LIMIT.matcher(text);
    }

    /**
     * Returns the daily dose ceilings {@code written} states, in reading order, ignoring bounds
     * written inside monitoring or supply notes ({@code check BP up to twice daily}).
     *
     * @param written String full written directions
     * @return List&lt;DailyLimit&gt; immutable list of the ceilings; empty when none is written
     */
    public List<DailyLimit> limits(String written) {
        Matcher limit = dailyLimits(written);
        List<DailyLimit> found = new ArrayList<>();
        while (limit.find()) {
            found.add(new DailyLimit(limit.group(1), limit.group(2), new TextSpan(limit.start(), limit.end())));
        }
        return List.copyOf(found);
    }

    /**
     * Returns {@code true} when {@code written} states any daily dose ceiling.
     *
     * @param written String full written directions
     * @return boolean {@code true} if a daily ceiling is present
     */
    public boolean hasLimit(String written) {
        return dailyLimits(written).find();
    }

    /**
     * Returns {@code true} when the daily consumption for {@code dose} at {@code frequency} satisfies
     * every explicit daily ceiling in {@code written}.
     *
     * <p>A ceiling with no amount ({@code do not exceed the stated dose}) or in a unit that is not a
     * counted form ({@code max 4 g/day}) cannot be checked, so it is not satisfied.
     *
     * @param written       String full written directions
     * @param dose          ExactAmount dose per administration (including eye-site multiplier)
     * @param frequencyCode String canonical frequency code
     * @return boolean {@code true} when no ceiling is written or every ceiling can be checked and is
     *         not exceeded; {@code false} when one is exceeded or cannot be checked
     */
    public boolean within(String written, ExactAmount dose, String frequencyCode) {
        for (DailyLimit limit : limits(written)) {
            if (limit.amount() == null) {
                return false;
            }
            String unit = limit.unit();
            if (unit != null && !isCountedForm(unit)) {
                return false;
            }
            ExactAmount daily = DispenseCalculator.exactDispenseTotal(dose, "1", "D", frequencyCode);
            if (daily.compareValueTo(ExactAmount.parse(convertWordToNumerical(limit.amount()))) > 0) {
                return false;
            }
        }
        return true;
    }
}
