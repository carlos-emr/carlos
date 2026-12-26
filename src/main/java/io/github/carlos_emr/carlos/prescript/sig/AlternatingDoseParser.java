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

import java.util.Set;

/**
 * Reads two doses that take turns: {@code 1 tab one day, 2 tabs the next}, {@code alternate 5 mg and 7.5 mg daily}.
 *
 * <p>Something has to say that they take turns. {@code 1 tab and 2 tabs every other day} does not, so its doses are
 * read one by one and nothing is counted.
 *
 * @since 2026-12-23
 */
final class AlternatingDoseParser {

    private static final Set<String> TAKING_TURNS =
            Set.of("alternate", "alternating", "alternated", "alternates", "alternately");
    private static final String[] BETWEEN_DOSES = {",", "and", "then", "&", "+", "/"};

    /** What is said about the days of one of the two doses. */
    private enum Days {
        UNSAID,
        /** {@code daily}, {@code at bedtime}: the two doses together. */
        EVERY_DAY,
        /** {@code one day}. */
        ONE_DAY,
        /** {@code every other day}. */
        EVERY_OTHER_DAY,
        /** {@code the next day}, {@code on the other days}. */
        THE_OTHER_DAYS,
        /** {@code on alternate days}. */
        ALTERNATE_DAYS
    }

    /**
     * Two doses that take turns, day about.
     *
     * @param first   Dose the dose of the first day
     * @param second  Dose the dose of the day after it
     * @param route   Route how they are given, or {@code null}
     * @param ordered boolean whether the wording says which dose comes on day 1
     * @param next    int the position after them
     */
    record Turns(Dose first, Dose second, SigPhrase.Route route, boolean ordered, int next) {
    }

    /** One of the two doses, with what is said about its days. */
    private record Turn(Dose dose, SigPhrase.Route route, Days days, Set<DayMoment> times, int next) {
    }

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;
    private final SiteParser sites;
    private final DoseParser doses;

    /**
     * Creates the reader.
     *
     * @param tokens    SigTokens the direction
     * @param amounts   AmountParser reader of amounts
     * @param schedules ScheduleParser reader of schedules
     * @param sites     SiteParser reader of places and routes
     * @param doses     DoseParser reader of doses
     */
    AlternatingDoseParser(SigTokens tokens, AmountParser amounts, ScheduleParser schedules, SiteParser sites,
            DoseParser doses) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.schedules = schedules;
        this.sites = sites;
        this.doses = doses;
    }

    /**
     * Reads two doses that take turns.
     *
     * @param i int position of the first dose, or of a word such as {@code alternate} before it
     * @return Turns the doses, or {@code null}
     */
    Turns turns(int i) {
        boolean opening = tokens.in(i, TAKING_TURNS);
        Turn first = turn(opening ? tokens.skip(i + 1, "between", "with", "taking", "doses", "of") : i);
        if (first == null) {
            return null;
        }
        int at = tokens.skip(first.next(), BETWEEN_DOSES);
        boolean middle = tokens.in(at, TAKING_TURNS);
        Turn second = turn(middle ? tokens.skip(afterDays(at + 1), "with", "and", "by") : at);
        if (second == null) {
            return null;
        }
        int end = tokens.skip(second.next(), ",");
        boolean closing = second.days() != Days.ALTERNATE_DAYS && tokens.in(end, TAKING_TURNS);
        boolean said = opening || middle || closing ? isDayAbout(first, second) : isImplied(first, second);
        Dose one = inUnitOf(first.dose(), second.dose());
        Dose other = inUnitOf(second.dose(), first.dose());
        boolean comparable = one.unit() == other.unit() && one.unit() != DoseUnit.UNSTATED && !one.sameAmount(other);
        if (!said || !comparable) {
            return null;
        }
        boolean ordered = first.days() == Days.ONE_DAY || first.days() == Days.EVERY_OTHER_DAY;
        return new Turns(one, other, first.route() == null ? second.route() : first.route(), ordered,
                closing ? afterDays(end + 1) : second.next());
    }

    /** With {@code alternating} beside them, the doses only need a day each, and no two times on one day. */
    private static boolean isDayAbout(Turn first, Turn second) {
        boolean sameTime = first.times().isEmpty() || second.times().isEmpty() || first.times().equals(second.times());
        return sameTime && (first.days() != Days.UNSAID || second.days() != Days.UNSAID);
    }

    /** {@code 1 tab one day, 2 tabs the next}, {@code 5 mg and 4 mg on alternate days}. */
    private static boolean isImplied(Turn first, Turn second) {
        return switch (first.days()) {
            case ONE_DAY -> second.days() == Days.THE_OTHER_DAYS;
            case EVERY_OTHER_DAY -> second.days() == Days.THE_OTHER_DAYS || second.days() == Days.ALTERNATE_DAYS;
            case UNSAID -> second.days() == Days.ALTERNATE_DAYS;
            default -> false;
        };
    }

    private static Dose inUnitOf(Dose dose, Dose other) {
        return dose.unit() == DoseUnit.UNSTATED ? Dose.of(dose.min(), dose.max(), other.unit(), false) : dose;
    }

    private Turn turn(int i) {
        PhraseMatch<Dose> dose = dose(i);
        if (dose == null) {
            return null;
        }
        PhraseMatch<SigPhrase.Route> route = sites.route(dose.next());
        return days(dose.phrase(), route == null ? null : route.phrase(), route == null ? dose.next() : route.next());
    }

    /** One amount. {@code 1 tab and 1/2 tab} are two of them here, not one and a half. */
    private PhraseMatch<Dose> dose(int i) {
        AmountParser.Range amount = amounts.range(i);
        if (amount == null || !amount.min().sameValue(amount.max())) {
            return null;
        }
        AmountParser.Unit unit = amounts.unit(amount.next());
        if (unit == null) {
            return new PhraseMatch<>(Dose.of(amount.min(), amount.max(), DoseUnit.UNSTATED, false), amount.next());
        }
        if (unit.unit() == DoseUnit.DOSE || !tokens.is(unit.next(), "and", "&", "+", "/")) {
            return doses.dose(i);
        }
        ExactAmount value = amount.max().times(unit.scale());
        return new PhraseMatch<>(Dose.of(value, value, unit.unit(), false), unit.next());
    }

    private Turn days(Dose dose, SigPhrase.Route route, int i) {
        int at = tokens.skip(i, "on", "the");
        if (tokens.at(at).isWordOne() && tokens.is(at + 1, "day")) {
            return new Turn(dose, route, Days.ONE_DAY, Set.of(), at + 2);
        }
        boolean days = tokens.is(at + 1, "day", "days");
        if (days && tokens.is(at, "alternate", "alternating", "alternative")) {
            return new Turn(dose, route, Days.ALTERNATE_DAYS, Set.of(), at + 2);
        }
        boolean others = tokens.is(at, "next", "other", "following", "remaining", "opposite");
        if (others && (days || tokens.is(at - 1, "the"))) {
            return new Turn(dose, route, Days.THE_OTHER_DAYS, Set.of(), days ? at + 2 : at + 1);
        }
        PhraseMatch<Schedule> often = schedules.schedule(i);
        if (often != null && often.phrase().isOnceADay()) {
            return new Turn(dose, route, Days.EVERY_DAY, often.phrase().moments(), often.next());
        }
        boolean everyOther = often != null && often.phrase().isEveryFewDays() && often.phrase().days() == 2;
        return new Turn(dose, route, everyOther ? Days.EVERY_OTHER_DAY : Days.UNSAID, Set.of(),
                everyOther ? often.next() : i);
    }

    /** The position after {@code every other day} or {@code daily}, which may stand beside {@code alternating}. */
    private int afterDays(int i) {
        return days(null, null, tokens.skip(i, "days")).next();
    }
}
