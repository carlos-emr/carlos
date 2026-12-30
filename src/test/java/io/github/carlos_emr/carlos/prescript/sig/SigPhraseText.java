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
import java.util.Locale;

/**
 * Writes {@link SigPhrase}s as short text, so that a test can show in one line what a direction was read as.
 *
 * @since 2026-12-22
 */
final class SigPhraseText {

    private SigPhraseText() {
    }

    /**
     * Reads a direction and writes its phrases.
     *
     * @param written String the direction
     * @param form    String the product's form, possibly empty
     * @return String the phrases in written order, separated by {@code ;}
     */
    static String of(String written, String form) {
        List<String> phrases = new ArrayList<>();
        SigTokens tokens = SigLexer.tokenize(SigText.of(written).text());
        for (SigPhrase phrase : SigPhraseParser.parse(tokens, ProductForm.of(form))) {
            phrases.add(of(phrase));
        }
        return String.join("; ", phrases);
    }

    /**
     * Writes one phrase.
     *
     * @param phrase SigPhrase the phrase
     * @return String such as {@code 1-2 tablet}, {@code BID}, {@code 7 days} or {@code DOSE_CHANGE "increase"}
     */
    static String of(SigPhrase phrase) {
        return switch (phrase) {
            case Dose dose -> dose(dose);
            case Schedule schedule -> schedule(schedule);
            case Course course -> course.days() + (course.nights() ? " nights" : " days") + (course.eachDay() ? " each" : "");
            case Site site -> name(site.side()) + " " + name(site.organ()) + " x" + site.places();
            case SigPhrase.StartDay start -> "starting " + name(start.day());
            case SigPhrase.Method method -> method.verb();
            case SigPhrase.Route route -> "route " + route.code();
            case SigPhrase.DoseCount count -> count.count() + " doses";
            case SigPhrase.AsNeeded _ -> "as needed";
            case SigPhrase.OnCondition _ -> "on a condition";
            case SigPhrase.OnOccasion _ -> "each time";
            case SigPhrase.Maximum maximum -> "max " + maximum.amount() + " " + name(maximum.unit()) + period(maximum.days());
            case SigPhrase.Dispensed count -> "dispense " + count.amount() + " " + name(count.unit());
            case SigPhrase.Joint joint -> name(joint.link());
            case SigPhrase.Doubtful doubt -> doubt.why() + (doubt.text().isEmpty() ? "" : " \"" + doubt.text() + "\"");
            case SigPhrase.Stop _ -> "stop here";
            case SigPhrase.WithMeals meals -> meals.each() ? "at every meal" : "with meals";
            case SigPhrase.DaysOff off -> off.days() + " days off";
            case SigPhrase.RepeatedCourse repeated -> of(repeated.course()) + " in every period";
            case SigPhrase.Cycles cycles -> cycles.count() + " cycles";
            case SigPhrase.DayHeader header -> "for " + of(header.course());
            case SigPhrase.Again _ -> "once more";
            case SigPhrase.StepDown down -> "less " + down.by() + " " + name(down.unit()) + " every " + down.everyDays() + " days";
            case SigPhrase.ExcludedFrequency rate -> "not " + rate.times() + "/" + rate.days() + rate.moments();
            case SigPhrase.ExcludedSite excluded -> "not " + of(excluded.site());
            case SigPhrase.WholeDose whole -> whole.ofNext() ? "in total:" : "in total";
            case SigPhrase.WakingHours _ -> "while awake";
            case SigPhrase.Divided split -> "divided " + split.division().dailyTotal() + " "
                    + split.division().unit() + " into " + split.division().portions()
                    + (split.division().frequency().isEmpty() ? "" : " " + split.division().frequency());
            case SigPhrase.SingleDose single -> single.loading() ? "loading dose" : "single dose";
            case SigPhrase.OnBody _ -> "on the body";
            case SigPhrase.Supply supply -> "supply for " + of(supply.course());
            case SigPhrase.ForSleep _ -> "for sleep";
        };
    }

    private static String dose(Dose dose) {
        String amount = number(dose.min());
        amount = dose.min().sameValue(dose.max()) ? amount : amount + "-" + number(dose.max());
        String unit = dose.unit() == DoseUnit.UNSTATED ? "" : " " + name(dose.unit());
        String second = dose.second() == null ? "" : "/" + dose.second();
        String strength = dose.strength() == null ? "" : " of " + dose.strength().amount() + " "
                + name(dose.strength().unit()) + " (" + name(dose.strength().scope()) + ")";
        return amount + second + unit + strength + (dose.reversed() ? " reversed" : "");
    }

    /** An amount keeps the fraction it came from: 1500 mg in three doses is {@code 1500/3}, printed as 500. */
    private static String number(ExactAmount amount) {
        return amount.wholeValue() < 0 ? amount.toString() : String.valueOf(amount.wholeValue());
    }

    private static String schedule(Schedule schedule) {
        String doubt = schedule.doubt() == null ? "" : " " + schedule.doubt();
        return (schedule.code().isEmpty() ? name(schedule.basis()) : schedule.code()) + doubt;
    }

    private static String period(int days) {
        return switch (days) {
            case SigPhrase.Maximum.ONE_DOSE -> " a dose";
            case 0 -> "";
            case 1 -> " a day";
            default -> " in " + days + " days";
        };
    }

    private static String name(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
