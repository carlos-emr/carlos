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
package io.github.carlos_emr.carlos.prescript.sig;


import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Finds the numbers in a direction's dosing clause that no parser read (rule R8, owner decision D2):
 * while one is left, no quantity is suggested, because the quantity would be computed from a
 * reading that set a number the prescriber wrote aside ({@code Take 1 tab 2 BID x 7 days}).
 *
 * <p>The validator reads no text of its own: it takes the numeric tokens the lexer read in the
 * document's administration text ({@link SigDocument#tokens()}), keeps those inside the dosing
 * clause the schedule and dose parsers were given, and sets aside every one that lies in a span a
 * parser reports it consumed or that is prose. The spans are the frequency (with a frequency range
 * the schedule read and withheld), the course or intermittent cycle, the dose with the strength or
 * concentration it was read by, a time read before the dose, every amount the dose parser set aside
 * as not a dose (a strength, a vehicle, a ceiling, a dispensing count, a date, a compared
 * threshold), every daily ceiling, the measurement condition and the drop counts of an eye
 * direction. Prose is judged from the neighbouring tokens only: a number beside a prose word
 * ({@code type 2 diabetes}, {@code Repeats: 2}), the tail of a name ({@code A1C}), a wait or
 * contact time ({@code for 30 seconds}), a time set against an event ({@code 30 min before
 * breakfast}), a clock time ({@code 8 AM}) or a cycle length ({@code on a 28 day cycle}).
 *
 * <p>A number in a clause the parsers were never given (a supply note, a labelled note set aside
 * from the dosing clause) is outside the validator's text and is never reported; so is one in a
 * later note sentence the caller wrote as spaces (see {@code SigParser}).
 *
 * <p>The consumed spans are sorted once and swept with the tokens, so the work is linear in the
 * number of tokens and spans apart from that one sort.
 *
 * @since 2026-12-20
 */
public final class ResidualNumberValidator {

    /** Shared stateless default instance. */
    public static final ResidualNumberValidator DEFAULT = new ResidualNumberValidator();

    /**
     * Words that, written directly before or after a number, make it prose rather than a dose:
     * {@code type 2}, {@code stage 3}, {@code room 4}, {@code age 65}, {@code 10 years}, and the
     * labels of a prescription's codes and refills ({@code LU Code: 123}, {@code Repeats: 2}), which
     * never set a dose.
     */
    private static final Set<String> NON_DOSING_PROSE_PREFIXES = Set.of(
            "type", "stage", "grade", "class", "level", "phase", "step", "tier", "ext", "extension",
            "room", "suite", "floor", "line", "call", "dial", "age", "years", "year",
            "code", "repeat", "repeats", "refill", "refills");

    /** Units of a wait or contact time, never of a course: {@code for 30 minutes}, {@code for 10 seconds}. */
    private static final Set<String> SHORT_TIME_UNITS = Set.of(
            "sec", "secs", "second", "seconds", "min", "mins", "minute", "minutes");

    /** Units of a time written before or after an event ({@code 30 min before breakfast}). */
    private static final Set<String> TIME_UNITS = Set.of(
            "sec", "secs", "second", "seconds", "min", "mins", "minute", "minutes", "h", "hr", "hrs", "hour", "hours");

    /** The words that set a time against an event rather than repeat it. */
    private static final Set<String> EVENT_WORDS = Set.of("before", "after", "prior");

    /** The words that make a time a rate ({@code every 30 minutes}). */
    private static final Set<String> RATE_WORDS = Set.of("every", "q", "each", "per");

    /** The words written after a clock time. */
    private static final Set<String> CLOCK_WORDS = Set.of("am", "pm", "a.m.", "p.m.", "o'clock", "h00");

    /** The words a treatment cycle is named by, and the units its length is written in. */
    private static final Set<String> CYCLE_WORDS = Set.of("cycle", "cycles");
    private static final Set<String> CYCLE_UNITS = Set.of("day", "days", "week", "weeks", "-day", "-week");

    private static final Comparator<TextSpan> BY_START = Comparator.comparingInt(TextSpan::start);

    /**
     * Returns the numbers of {@code document}'s dosing clause that no consumed span explains.
     *
     * @param document SigDocument the document the parsers read; its tokens index its administration text
     * @param dosing   String the dosing clause the schedule and dose parsers were given: a prefix of
     *                 the administration text, with any region set aside from it written as spaces
     * @param consumed List&lt;TextSpan&gt; the spans the parsers report they read, as offsets in the
     *                 administration text; {@code null} entries are ignored
     * @return List&lt;SigToken&gt; the unexplained numeric tokens, in reading order; empty when every
     *         number was read
     * @throws NullPointerException when any argument is {@code null}
     */
    public List<SigToken> unexplainedNumbers(SigDocument document, String dosing, List<TextSpan> consumed) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(dosing, "dosing");
        List<TextSpan> spans = new ArrayList<>(consumed.size());
        for (TextSpan span : consumed) {
            if (span != null && span.end() > span.start()) {
                spans.add(span);
            }
        }
        spans.sort(BY_START);
        String administration = document.administration();
        List<SigToken> tokens = document.tokens();
        List<SigToken> unexplained = new ArrayList<>();
        int next = 0;
        int reach = -1;
        for (int i = 0; i < tokens.size(); i++) {
            SigToken token = tokens.get(i);
            if (!token.isNumeric() || !given(token, dosing, administration)) {
                continue;
            }
            // Every span that starts before the token ends has been seen; reach is how far they run.
            while (next < spans.size() && spans.get(next).start() < token.end()) {
                reach = Math.max(reach, spans.get(next).end());
                next++;
            }
            boolean consumedHere = reach > token.start();
            if (!consumedHere && !isPartOfAName(token, administration) && !isBenignProse(tokens, i)) {
                unexplained.add(token);
            }
        }
        return List.copyOf(unexplained);
    }

    /**
     * Whether {@code token} stands in {@code dosing} as it does in the administration text: inside
     * the clause, and not in a region the clause sets aside.
     */
    private static boolean given(SigToken token, String dosing, String administration) {
        return token.end() <= dosing.length()
                && dosing.regionMatches(token.start(), administration, token.start(), token.length());
    }

    /** The index of the first token after {@code index} that is not punctuation ({@code Repeats: 2}). */
    private static int wordAfter(List<SigToken> tokens, int index) {
        int next = index + 1;
        while (next < tokens.size() && tokens.get(next).kind() == SigToken.Kind.PUNCTUATION) {
            next++;
        }
        return next;
    }

    private static String lowerAt(List<SigToken> tokens, int index) {
        return index < tokens.size() ? tokens.get(index).lower() : "";
    }

    /**
     * Whether {@code token} is the tail of a name, written against the letter before it
     * ({@code A1C}, {@code B12}, {@code m2}), not a number of its own. A lone {@code x} before a
     * number multiplies it ({@code x7 days}), so the number stays a number.
     */
    private static boolean isPartOfAName(SigToken token, String administration) {
        int before = token.start() - 1;
        if (before < 0 || !Character.isLetter(administration.charAt(before))) {
            return false;
        }
        char letter = administration.charAt(before);
        boolean loneX = (letter == 'x' || letter == 'X') && (before == 0 || !Character.isLetter(administration.charAt(before - 1)));
        return !loneX;
    }

    /**
     * Whether the number at {@code index} is prose, judged from the nearest tokens that are not
     * punctuation on each side: written beside a prose word ({@code type 2},
     * {@code 10 years}); a wait or contact time ({@code for 30 minutes}, {@code for 10 seconds}); a
     * time before or after an event ({@code 30 minutes before breakfast}) or a clock time
     * ({@code at 8 AM}), which say when a dose is taken, not how many; or the length of a treatment
     * cycle ({@code on a 28 day cycle}), which the course beside it, not the cycle, sets the
     * quantity by. A time after {@code every} or {@code q} is a rate and is never prose here.
     */
    private static boolean isBenignProse(List<SigToken> tokens, int index) {
        int previous = index - 1;
        while (previous >= 0 && tokens.get(previous).kind() == SigToken.Kind.PUNCTUATION) {
            previous--;
        }
        int next = wordAfter(tokens, index);
        String before = previous >= 0 ? tokens.get(previous).lower() : "";
        String after = next < tokens.size() ? tokens.get(next).lower() : "";
        String afterNext = next < tokens.size() ? lowerAt(tokens, wordAfter(tokens, next)) : "";
        return NON_DOSING_PROSE_PREFIXES.contains(before) || NON_DOSING_PROSE_PREFIXES.contains(after)
                || ("for".equals(before) && SHORT_TIME_UNITS.contains(after))
                || (!RATE_WORDS.contains(before) && TIME_UNITS.contains(after) && EVENT_WORDS.contains(afterNext))
                || CLOCK_WORDS.contains(after)
                || CYCLE_WORDS.contains(after)
                || (CYCLE_UNITS.contains(after) && CYCLE_WORDS.contains(afterNext));
    }
}
