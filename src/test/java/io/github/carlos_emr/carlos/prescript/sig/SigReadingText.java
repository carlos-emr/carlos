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
import java.util.stream.Collectors;

/**
 * Writes a {@link SigReading} as short text, so that a test can show in one line what the steps of a direction are.
 *
 * <p>Steps are separated by {@code |} and the doses of one step by {@code +}: {@code 2 tablet OD 3 days | 1 tablet
 * OD 4 days}. What holds for the whole direction follows after a semicolon.
 *
 * @since 2026-12-22
 */
final class SigReadingText {

    private SigReadingText() {
    }

    /**
     * Reads a direction and writes what it comes to, before the product is looked at.
     *
     * @param written String the direction
     * @param form    String the product's form, possibly empty
     * @return String the steps, then what holds for all of them
     */
    static String of(String written, String form) {
        SigTokens tokens = SigLexer.tokenize(SigText.of(written).text());
        return of(SigStepComposer.compose(SigPhraseParser.parse(tokens, ProductForm.of(form))));
    }

    private static String of(SigReading reading) {
        List<String> parts = new ArrayList<>();
        parts.add(reading.steps().stream().map(SigReadingText::step).collect(Collectors.joining(" | ")));
        if (reading.onBody()) {
            parts.add("on the body");
        }
        if (reading.asNeeded()) {
            parts.add("as needed");
        }
        if (reading.onOccasion()) {
            parts.add("each time");
        }
        if (reading.cycles() > 0) {
            parts.add(reading.cycles() + " cycles");
        }
        if (reading.daysOff() > 0) {
            parts.add(reading.daysOff() + " days off");
        }
        if (reading.again()) {
            parts.add("once more");
        }
        reading.maxima().forEach(maximum -> parts.add(SigPhraseText.of(maximum)));
        if (reading.dispensed() != null) {
            parts.add(SigPhraseText.of(reading.dispensed()));
        }
        reading.doubts().forEach(doubt -> parts.add(SigPhraseText.of(doubt)));
        return String.join("; ", parts);
    }

    private static String step(SigReading.Step step) {
        List<String> parts = new ArrayList<>();
        if (step.alongside()) {
            parts.add("and");
        }
        parts.add(step.doses().stream().map(SigReadingText::dose).collect(Collectors.joining(" + ")));
        if (step.course() != null) {
            parts.add(SigPhraseText.of(step.course()));
        }
        if (step.startDay() != null) {
            parts.add(SigPhraseText.of(new SigPhrase.StartDay(step.startDay())));
        }
        if (step.doseCount() > 0) {
            parts.add(step.doseCount() + " doses");
        }
        if (step.counted() != null) {
            parts.add("(" + SigPhraseText.of(step.counted()) + ")");
        }
        return parts.stream().filter(part -> !part.isEmpty()).collect(Collectors.joining(" "));
    }

    private static String dose(SigReading.TimedDose dose) {
        List<String> parts = new ArrayList<>();
        parts.add(dose.dose() == null ? "?" : SigPhraseText.of(dose.dose()));
        if (dose.schedule() != null) {
            parts.add(SigPhraseText.of(dose.schedule()));
        }
        if (dose.site() != null) {
            parts.add(SigPhraseText.of(dose.site()));
        }
        if (dose.wholeDose()) {
            parts.add("in total");
        }
        return String.join(" ", parts);
    }
}
