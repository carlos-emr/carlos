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

import static io.github.carlos_emr.carlos.prescript.sig.SigPhraseScan.NOT_MINE;

import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Spec;
import io.github.carlos_emr.carlos.prescript.sig.ScanState.Mode;

import java.util.Set;

/**
 * Rules for doses that belong to an event: {@code 1 tab the night before surgery}, {@code the day after methotrexate}.
 *
 * @since 2026-12-23
 */
final class EventRules {

    private static final String[] STARTS_OR_ENDS = {"starting", "start", "begin", "beginning", "from", "until", "till",
        "stop", "last"};
    private static final Set<String> EVENT_DAY_WORDS = Set.of("day", "days", "week", "night", "morning", "evening");

    static final Spec SERIES_OF_DOSES_SPEC = PhraseRuleTable.specAny("EventRules.seriesOfDoses",
            EventRules::seriesOfDoses);
    static final Spec DOSES_FOR_AN_EVENT_SPEC = PhraseRuleTable.specAny("EventRules.dosesForAnEvent",
            EventRules::dosesForAnEvent);
    static final Spec DAY_BESIDE_AN_EVENT_SPEC = PhraseRuleTable.specWords("EventRules.dayBesideAnEvent",
            EventRules::dayBesideAnEvent, PhraseRuleTable.union(EVENT_DAY_WORDS, "on", "the"));

    private EventRules() {
    }

    /**
     * {@code 1 tab the night before and 1 tab the morning of surgery}, {@code 50 mg 13 h, 7 h and 1 h before CT}: one
     * dose at each moment. {@code 1 tab BID the day before surgery} is a course of one day.
     */
    static int dosesForAnEvent(SigPhraseScan scan, int i) {
        int once = scan.tokens.is(i, "once") ? i + 1 : i;                          // "once the night before surgery"
        Dose untimed = scan.untimedDose();
        Schedule often = scan.last(Schedule.class);
        boolean comma = scan.tokens.is(i - 1, ",");
        boolean timed = (comma ? scan.lastBeforeJoint() : scan.last()) instanceof Schedule
                && scan.isRightAfterDosing(comma ? i - 1 : i);
        boolean known = often != null && often.isForAnEvent();
        EventDoseParser.Moments found = untimed == null && !timed || scan.tokens.is(i - 1, STARTS_OR_ENDS) ? null
                : scan.events.moments(once, known);
        boolean named = found != null && timed && found.count() == 1
                && (often.isOnceADayAtANamedTime() || often.isOnce());
        // "1 tab qhs the night before surgery" keeps the code, "... and 1 tab in the morning" makes it wrong
        boolean code = scan.tokens.in(comma ? i - 2 : i - 1, SigVocabulary.SCHEDULE_CODES) && found != null
                && isLast(scan.tokens, found.next())
                && scan.phrases().stream().noneMatch(phrase -> phrase instanceof Schedule each && each.isForAnEvent());
        if (found == null || timed && !named && !found.days()) {
            return NOT_MINE;
        }
        if (isPatchChangedLater(scan, found.next())) {
            return found.next();
        }
        if (timed && comma) {
            scan.dropJoint();
        }
        if (named && !code && isOnlyDose(scan)) {
            scan.replaceLast(Schedule.onceForAnEvent());                           // "at 6 pm the day before"
        } else if (timed) {
            scan.add(Course.of(ExactAmount.of(found.count()), 1));
        } else {
            boolean mayBeOneOfThem = often != null && !often.isOnce() && !scan.isAfterThen() && !scan.isAddedDose();
            if (mayBeOneOfThem) {
                scan.doubt(SigDoubt.LENGTH_OPEN, i);                               // "BID x 5 days. 1 tab the day of"
            }
            scan.add(Schedule.onceForAnEvent());
        }
        for (int more = 1; untimed != null && more < found.count(); more++) {
            scan.join(SigPhrase.Link.AND);
            scan.add(untimed);
            scan.add(Schedule.onceForAnEvent());
        }
        if (found.repeats()) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);
        }
        scan.enter(Mode.DOSING);
        return found.next();
    }

    /** {@code 0.5 mL IM at 0, 2 and 6 months}, {@code 1 injection now, then at 1 and 6 months}: three doses. */
    static int seriesOfDoses(SigPhraseScan scan, int i) {
        Schedule often = scan.last(Schedule.class);
        boolean now = often != null && often.isOnce();
        boolean single = scan.isPrescribed() && scan.hasOneDose() && (often == null || now)
                && !scan.has(Course.class) && !scan.isAfterThen();
        int at = now ? scan.tokens.skip(i, "then", "repeat", "again") : i;
        EventDoseParser.Series series = single ? scan.events.series(at, now) : null;
        if (series == null) {
            return NOT_MINE;
        }
        int count = now && !series.fromStart() ? series.count() + 1 : series.count();
        SigPhrase.DoseCount stated = scan.last(SigPhrase.DoseCount.class);
        scan.dropJoint();
        if (stated != null && stated.count() != count) {
            scan.doubt(SigDoubt.LENGTHS_DIFFER, i);                                // "x 2 doses at 0, 1 and 6 months"
        } else if (stated == null && now) {
            scan.replace(often, new SigPhrase.DoseCount(count, true));
        } else if (stated == null) {
            scan.add(new SigPhrase.DoseCount(count, true));
        }
        scan.enter(Mode.DOSING);
        return series.next();
    }

    private static boolean isLast(SigTokens tokens, int next) {
        return tokens.isEnd(next) || tokens.endsSentence(next);
    }

    /** {@code 1 patch 4 hours before travel, change every 3 days}: that is how often a patch is used. */
    private static boolean isPatchChangedLater(SigPhraseScan scan, int next) {
        return PlaceRules.patchChange(scan, scan.tokens.skip(next, ",", ".", "and", "then")) != null;
    }

    /** Whether no other dose stands before the last one, as it does in {@code 2 tabs at 2 pm and 2 tabs at 8 pm}. */
    private static boolean isOnlyDose(SigPhraseScan scan) {
        return scan.phrases().stream().filter(Schedule.class::isInstance).map(Schedule.class::cast)
                .filter(often -> !often.isForAnEvent()).count() == 1;
    }

    /**
     * {@code once weekly, the day after methotrexate}: which day, for a schedule that is already known.
     * {@code 1 tab BID the day before the injection} is not taken every day, and {@code starting the day before
     * surgery} it is.
     */
    static int dayBesideAnEvent(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.skip(i, "on", "the");
        boolean beside = tokens.in(at, EVENT_DAY_WORDS)
                && tokens.is(at + 1, "after", "before", "following", "prior") && scan.has(Schedule.class);
        // "in the morning and evening after meals", "morning and evening before bed": a time of its own.
        boolean everyDay = tokens.is(at, "night", "morning", "evening")
                && (at == i && scan.isAfterJoint() || SigVocabulary.DAY_PARTS.containsKey(tokens.at(at + 2).word())
                || tokens.is(at + 2, "meal", "meals", "food", "eating", "each", "every"));
        if (!beside || everyDay) {
            return NOT_MINE;
        }
        Schedule often = scan.last(Schedule.class);
        Course length = scan.last(Course.class);
        boolean someDays = tokens.is(at, "day", "days") && often.days() == 1 && !often.isOnce()
                && (length == null || length.days().isAbove(ExactAmount.ONE))
                && !tokens.is(i - 1, "starting", "start", "begin", "beginning", "from", "until", "till", "stop",
                        "last");
        if (someDays) {
            scan.doubt(SigDoubt.DAYS_OFF, i);
        }
        scan.enterOpenRemark();
        return at + 2;
    }
}
