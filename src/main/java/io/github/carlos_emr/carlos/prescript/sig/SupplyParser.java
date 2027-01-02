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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reads the limits and counts written beside a dose: the most that may be taken, and how many the
 * pharmacy hands out.
 *
 * @since 2026-12-22
 */
final class SupplyParser {

    private static final String[] HANDED_OUT = {"dispense", "dispensed", "disp", "supply"};

    private static final Set<String> MAX_NAMED_WORDS = Set.of("the", "max", "maximum", "total", "daily", "dose",
            "dosage");
    private static final Set<String> MAX_DIRECT_WORDS = Set.of("max", "maximum", "limit");
    private static final Set<String> MAX_NEGATION_WORDS = Set.of("not", "never", "no", "do", "don't");

    /** Words that can open {@link #afterMaximumWords(int)}. */
    static final Set<String> MAX_LEADERS = unionSets(MAX_NAMED_WORDS, MAX_DIRECT_WORDS, MAX_NEGATION_WORDS);

    /** Words that can open {@link #limitedUse(int)}. */
    static final Set<String> LIMITED_USE_LEADERS = Set.of("no", "not", "max", "maximum");

    private static final int HOURS_A_DAY = 24;

    private static Set<String> unionSets(Set<String> first, Set<String> second, Set<String> third) {
        Set<String> merged = new HashSet<>(first);
        merged.addAll(second);
        merged.addAll(third);
        return Set.copyOf(merged);
    }

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;

    /**
     * Reads limits and counts of one direction.
     *
     * @param tokens    SigTokens the direction
     * @param amounts   AmountParser reader of its amounts
     * @param schedules ScheduleParser reader of its schedules
     */
    SupplyParser(SigTokens tokens, AmountParser amounts, ScheduleParser schedules) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.schedules = schedules;
    }

    /**
     * Reads a written maximum: {@code max 4 tabs per day}, {@code not to exceed 4 g/day},
     * {@code up to 6 tabs daily}.
     *
     * @param i int position
     * @return PhraseMatch the maximum, or {@code null}
     */
    PhraseMatch<SigPhrase.Maximum> maximum(int i) {
        // In a postfix limit the count belongs to the cap, never to a new administration.
        if (tokens.isNumber(i) && tokens.is(i + 2, "maximum", "max")) {
            AmountParser.Unit unit = amounts.unit(i + 1);
            if (unit != null && unit.next() == i + 2
                    && (schedules.period(i + 3) != null || siteAt(i + 3) != null || phaseAt(i + 3))) {
                return scopedMaximum(i, i + 3, tokens.at(i).value().times(unit.scale()), unit.unit(), false);
            }
        }
        if (tokens.is(i, "at") && tokens.is(i + 1, "most")) {
            return dosesInTime(i + 2);                                            // "at most twice per day"
        }
        boolean upTo = tokens.is(i, "up") && tokens.is(i + 1, "to");
        int at = upTo ? i + 2 : afterMaximumWords(i);
        AmountParser.Range range = at < 0 ? null : amounts.range(at);
        if (range == null) {
            return upTo || at < 0 ? null : dosesInTime(at);
        }
        AmountParser.Unit unit = amounts.unit(range.next());
        int next = unit == null ? range.next() : unit.next();
        if (unit == null && SigVocabulary.DAYS_IN.containsKey(tokens.at(next).word())) {
            return null;                                                           // "no more than 5 days in a row"
        }
        boolean times = unit == null && tokens.is(next, "times", "time", "x");
        next = afterDrugName(times ? next + 1 : next);
        if (upTo && (schedules.period(next) == null || times || unit != null && unit.unit() == DoseUnit.DOSE)) {
            // "up to 3 times a day" is a schedule, "up to 2 tabs" a dose
            return null;
        }
        ExactAmount amount = unit == null ? range.max() : range.max().times(unit.scale());
        DoseUnit counted = times ? DoseUnit.DOSE : unit == null ? DoseUnit.UNSTATED : unit.unit();
        boolean daily = false;
        for (int k = i; k < at; k++) {
            daily |= tokens.is(k, "daily");
        }
        return scopedMaximum(i, next, amount, counted, daily);
    }

    /** Consume both denominators here so neither becomes a site or schedule of the prescribed dose. */
    private PhraseMatch<SigPhrase.Maximum> scopedMaximum(int start, int next, ExactAmount amount, DoseUnit unit,
                                                         boolean daily) {
        SiteLimit site = siteAt(next);
        int at = site == null ? next : site.next();
        boolean phase = phaseAt(at);
        PhraseMatch<SigPhrase.Maximum> window = phase
                ? new PhraseMatch<>(new SigPhrase.Maximum(amount, unit, 0), at + 2)
                : window(at, amount, unit, daily);
        int end = window.next();
        if (site == null) {
            site = siteAt(end);
            if (site != null) {
                end = site.next();
            }
        }
        if (site == null && !phase) {
            return window;
        }
        SigPhrase.Maximum max = window.phrase();
        var scope = new SigPhrase.Maximum.Scope(site == null ? null : site.organ(), phase, tokens.span(start, end));
        return new PhraseMatch<>(new SigPhrase.Maximum(amount, unit, max.days(), max.perCourse(),
                max.rolling24Hours(), scope), end);
    }

    private record SiteLimit(Site.Organ organ, int next) {
    }

    boolean sitePreposition(int at) {
        return tokens.is(at, "in", "into", "to", "for", "at", "on", "inside");
    }

    /** Only an explicit denominator such as “per eye” or “dans chaque œil” allocates a limit to each site. */
    private SiteLimit siteAt(int at) {
        int denominator = sitePreposition(at) && tokens.is(at + 1, "each") ? at + 1 : at;
        if (!tokens.is(denominator, "per", "each", "/")) {
            return null;
        }
        return switch (tokens.at(denominator + 1).word()) {
            case "eye" -> new SiteLimit(Site.Organ.EYE, denominator + 2);
            case "ear" -> new SiteLimit(Site.Organ.EAR, denominator + 2);
            case "nostril" -> new SiteLimit(Site.Organ.NOSTRIL, denominator + 2);
            default -> null;
        };
    }

    private boolean phaseAt(int at) {
        return tokens.is(at, "per", "each", "/") && tokens.is(at + 1, "phase");
    }

    private PhraseMatch<SigPhrase.Maximum> window(int next, ExactAmount amount, DoseUnit unit, boolean daily) {
        int eachTime = afterEachTime(next);
        if (eachTime > 0) {
            return new PhraseMatch<>(new SigPhrase.Maximum(amount, unit, SigPhrase.Maximum.ONE_DOSE), eachTime);
        }
        if (tokens.is(next, "per") && tokens.is(next + 1, "course", "treatment")) {
            return new PhraseMatch<>(new SigPhrase.Maximum(amount, unit, 0, true), next + 2);
        }
        if (tokens.is(next, "per") && tokens.is(next + 1, "calendar") && tokens.is(next + 2, "day")) {
            return new PhraseMatch<>(new SigPhrase.Maximum(amount, unit, 1), next + 3);
        }
        ScheduleParser.Period period = schedules.period(next);
        return period == null ? new PhraseMatch<>(new SigPhrase.Maximum(amount, unit, daily ? 1 : 0), next)
                : periodicMaximum(amount, unit, period);
    }

    private PhraseMatch<SigPhrase.Maximum> periodicMaximum(ExactAmount amount, DoseUnit unit,
                                                           ScheduleParser.Period period) {
        int end = period.next();
        boolean rolling = tokens.in(end - 1, SigVocabulary.HOUR_WORDS);
        if (tokens.is(end, "for") && tokens.is(end + 1, "all")
                && tokens.is(end + 2, "the") && tokens.is(end + 3, "treatment")) {
            end += 4;
        }
        return new PhraseMatch<>(new SigPhrase.Maximum(amount, unit, period.days(), false, rolling), end);
    }

    /**
     * Reads a limit on each single dose, written after another limit: {@code max 4 tabs/day, 1 tab at a time}.
     *
     * @param i int position
     * @return PhraseMatch the limit, or {@code null}
     */
    PhraseMatch<SigPhrase.Maximum> eachTime(int i) {
        AmountParser.Range range = amounts.range(i);
        AmountParser.Unit unit = range == null ? null : amounts.unit(range.next());
        int next = range == null ? -1 : afterEachTime(unit == null ? range.next() : unit.next());
        return next < 0 ? null : new PhraseMatch<>(
                new SigPhrase.Maximum(unit == null ? range.max() : range.max().times(unit.scale()),
                        unit == null ? DoseUnit.UNSTATED : unit.unit(), SigPhrase.Maximum.ONE_DOSE), next);
    }

    /** {@code 8/24 h}, {@code once a day}, {@code BID}: a limit without a word for what is counted. */
    private PhraseMatch<SigPhrase.Maximum> dosesInTime(int i) {
        List<ExactAmount> ratio = tokens.at(i).kind() == SigToken.Kind.RATIO ? tokens.at(i).ratioParts() : List.of();
        if (ratio.size() == 2 && ratio.getLast().wholeValue() == HOURS_A_DAY
                && tokens.in(i + 1, SigVocabulary.HOUR_WORDS)) {
            return new PhraseMatch<>(new SigPhrase.Maximum(ratio.getFirst(), DoseUnit.UNSTATED, 1), i + 2);
        }
        PhraseMatch<Schedule> often = schedules.single(i);
        boolean counted = often != null && often.phrase().isRate() && often.phrase().moments().isEmpty()
                && often.phrase().doubt() == null && !often.phrase().isHourly();
        return counted ? new PhraseMatch<>(new SigPhrase.Maximum(ExactAmount.of(often.phrase().times()), DoseUnit.DOSE,
                often.phrase().days()), often.next()) : null;
    }

    /** The position after {@code per dose}, {@code at a time}, {@code at once}, or -1. */
    private int afterEachTime(int i) {
        if (tokens.is(i, "per", "each", "/") && tokens.is(i + 1, "dose", "administration", "application", "time")) {
            return i + 2;
        }
        if (SigLexer.isAtOnce(tokens.at(i))) {
            return i + 1;
        }
        if (!tokens.is(i, "at")) {
            return -1;
        }
        return tokens.is(i + 1, "once") ? i + 2
                : tokens.is(i + 1, "a", "one", "any") && tokens.is(tokens.skip(i + 2, "one"), "time")
                ? tokens.skip(i + 2, "one") + 1 : -1;
    }

    /**
     * The position after {@code max daily dose of}, {@code do not take more than},
     * {@code daily dose should not exceed}, or -1.
     */
    int afterMaximumWords(int i) {
        int named = tokens.skip(i, MAX_NAMED_WORDS);
        if (named > i && tokens.is(named, "should", "must", "may", "can", "cannot", "to", "is", "not")) {
            int verb = tokens.skip(named, "should", "must", "may", "can", "cannot", "is", "not", "to", "be");
            if (tokens.is(verb, "exceed", "exceeding")) {
                return verb + 1;
            }
            if (tokens.is(verb, "more") && tokens.is(verb + 1, "than")) {
                return verb + 2;
            }
        }
        if (tokens.in(i, MAX_DIRECT_WORDS)) {
            return tokens.skip(tokens.is(i + 1, ".") ? i + 2 : i + 1, "of", "to", "dose", "daily", "is", ":", "=");
        }
        if (!tokens.in(i, MAX_NEGATION_WORDS)) {
            return -1;
        }
        int at = tokens.skip(i, "not", "never", "no", "do", "don't", "to", "take", "use", "give", "for");
        if (tokens.is(at, "exceed", "exceeding")) {
            return at + 1;
        }
        return tokens.is(at, "more") && tokens.is(at + 1, "than") ? at + 2 : -1;
    }

    /** {@code 4 g of acetaminophen per day}: the name between the amount and the period. */
    private int afterDrugName(int i) {
        int at = tokens.skip(i, "of", "total");
        boolean name = tokens.at(at).isWord() && !SigVocabulary.isKnown(tokens.at(at).word())
                && schedules.period(at + 1) != null;
        return name ? at + 1 : at;
    }

    /**
     * Reads an amount that may be the size of what is handed out: {@code 30 tabs}, {@code 30 g tube},
     * {@code 2 x 30 g tubes}, {@code 2 tubes of 30 g}.
     *
     * @param i int position of the number
     * @return PhraseMatch of Dispensed with the amount in all packages together, or {@code null}
     */
    PhraseMatch<SigPhrase.Dispensed> amountInAll(int i) {
        AmountParser.Range first = amounts.range(i);
        if (first == null || !first.min().sameValue(first.max())) {
            return null;
        }
        boolean several = tokens.is(first.next(), "x");
        boolean held = tokens.in(first.next(), SigVocabulary.CONTAINERS) && tokens.is(first.next() + 1, "of", "x");
        AmountParser.Range each = several ? amounts.range(first.next() + 1)
                : held ? amounts.range(first.next() + 2) : first;
        AmountParser.Unit unit = each == null || !each.min().sameValue(each.max()) ? null : amounts.unit(each.next());
        if (unit == null || !isHandedOut(unit.unit())) {
            return null;
        }
        ExactAmount amount = several || held ? first.max().times(each.max()) : first.max();
        int container = tokens.is(unit.next(), "-") ? unit.next() + 1 : unit.next();
        int next = tokens.in(container, SigVocabulary.CONTAINERS) ? container + 1 : unit.next();
        next = tokens.skip(next, "total", "each");
        ExactAmount all = amount.times(unit.scale());
        return new PhraseMatch<>(new SigPhrase.Dispensed(all, all, unit.unit(), false), next);
    }

    /**
     * Reads what stands behind {@code give}: {@code 12}, {@code 30 tabs}.
     *
     * @param i int position of the number
     * @return PhraseMatch of Dispensed, or {@code null}
     */
    PhraseMatch<SigPhrase.Dispensed> amountToGive(int i) {
        PhraseMatch<SigPhrase.Dispensed> amount = amountInAll(i);
        AmountParser.Range count = amount == null ? amounts.range(i) : null;
        boolean bare = count != null && count.min().sameValue(count.max())
                && (tokens.isEnd(count.next()) || tokens.endsSentence(count.next()));
        return bare ? new PhraseMatch<>(counted(count, null), count.next()) : amount;
    }

    private static boolean isHandedOut(DoseUnit unit) {
        return switch (unit) {
            case GRAM, MILLILITRE -> true;
            case DROP, DOSE, APPLICATION, PUMP, SCOOP -> false;
            default -> unit.isCounted();
        };
    }

    /**
     * How often a medicine may be used at most.
     *
     * @param most SigPhrase.Maximum the limit, in doses
     * @param days boolean whether days were counted, each of which may have more than one dose
     * @param next int position after the words
     */
    record LimitedUse(SigPhrase.Maximum most, boolean days, int next) {
    }

    /**
     * Reads a limit on the days or doses of a week or month: {@code no more than 3 nights per week}.
     *
     * @param i int position
     * @return LimitedUse the limit, or {@code null}
     */
    LimitedUse limitedUse(int i) {
        if (!tokens.in(i, LIMITED_USE_LEADERS)) {
            return null;
        }
        AmountParser.Range count =
                amounts.range(tokens.skip(i + 1, "more", "than", "to", "exceed", "of", "be", "used"));
        if (count == null
                || !tokens.is(count.next(), "day", "days", "night", "nights", "times", "doses", "dose", "x")) {
            return null;
        }
        ScheduleParser.Period period = schedules.period(count.next() + 1);
        return period != null && period.days() >= 7 ? new LimitedUse(
                new SigPhrase.Maximum(count.max(), DoseUnit.DOSE, period.days()),
                tokens.is(count.next(), "day", "days", "night", "nights"), period.next()) : null;
    }

    /**
     * Reads a number of packages for the pharmacy, which says nothing about the number of doses: {@code disp 1 bottle}.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int containers(int i) {
        AmountParser.Range count = supplied(i);
        if (count == null || !tokens.in(count.next(), SigVocabulary.CONTAINERS)) {
            return -1;
        }
        return afterSize(count.next() + 1);
    }

    /**
     * The position after the size of what is handed out: {@code 1 inhaler (200 doses)}, {@code 2 vials (5 mL)}.
     *
     * @param i int position after the container
     * @return int the position after the bracket, or the same one
     */
    int afterSize(int i) {
        AmountParser.Range size = tokens.is(i, "(") ? amounts.range(i + 1) : null;
        AmountParser.Unit unit = size == null ? null : amounts.unit(size.next());
        int end = unit == null ? i : tokens.skip(unit.next(), "each");
        return unit != null && tokens.is(end, ")") ? end + 1 : i;
    }

    private AmountParser.Range supplied(int i) {
        int at = afterSupplyWord(i);
        return at < 0 ? beforeRefills(i) : amounts.range(at);
    }

    /** {@code x 30 days, 30, no refills}: a number of its own before the refills. {@code 3 refills} is none. */
    private AmountParser.Range beforeRefills(int i) {
        AmountParser.Range count = tokens.is(i - 1, ",", ";", "\n", ".") ? amounts.range(i) : null;
        if (count == null) {
            return null;
        }
        AmountParser.Unit unit = amounts.unit(count.next());
        int end = unit == null ? count.next() : unit.next();
        int next = tokens.is(end, ",", ";", "\n", ".") ? end + 1 : end;
        // the dot of "30 tabs. 2 refills" may be that of an abbreviation
        boolean parted = next > end || unit != null;
        next = tokens.is(next, "no", "zero") || parted && tokens.isNumber(next) ? next + 1 : next;
        return (parted || next > end) && tokens.is(next, "refill", "refills", "rf", "rfs", "repeats") ? count : null;
    }

    /**
     * Finds the end of the words that open a count for the pharmacy: {@code mitte}, {@code Qty:}.
     *
     * @param i int position
     * @return int the position after them, or -1
     */
    int afterSupplyWord(int i) {
        boolean mitte = tokens.is(i, "m") && tokens.is(i + 1, ":") && tokens.isNumber(tokens.skip(i + 2, "#"));
        boolean labelHash = tokens.is(i, "#") && tokens.is(i - 1, "regimen", "dose", "cycle", "step", "day", "week",
                "month", "line", "option", "protocol", "lot", "batch", "stage", "phase", "arm", "item", "med",
                "medication", "drug", "product", "course", "treatment", "series", "injection", "infusion", "visit",
                "rx", "order", "number", "no", "pharmacy", "cassette", "pump", "clinic", "ward", "bed", "port",
                "lumen");
        return !labelHash && (mitte || tokens.is(i, "disp", "dispense", "dispensed", "mitte", "qty", "quantity", "#",
                "supply")) ? tokens.skip(i + 1, "/", "mitte", "qty", "quantity", ":", ".", "#", "=", "of") : -1;
    }

    /**
     * A count for the pharmacy.
     *
     * @param count AmountParser.Range the written number or range
     * @param unit  AmountParser.Unit the unit written after it, or {@code null}
     * @return Dispensed the count
     */
    static SigPhrase.Dispensed counted(AmountParser.Range count, AmountParser.Unit unit) {
        return unit == null ? new SigPhrase.Dispensed(count.min(), count.max(), DoseUnit.UNSTATED, false)
                : new SigPhrase.Dispensed(count.min().times(unit.scale()), count.max().times(unit.scale()), unit.unit(),
                        false);
    }

    /**
     * Reads a count for the pharmacy: {@code mitte 30}, {@code disp #60 tabs}. A fraction under a generic
     * label such as {@code Qty: 1/2 tablet} may be the dose. An explicit instruction to dispense a fraction
     * still needs to be checked against the course.
     *
     * @param i int position
     * @return PhraseMatch the count, or {@code null}
     */
    PhraseMatch<SigPhrase.Dispensed> dispensed(int i) {
        PhraseMatch<SigPhrase.Dispensed> packs = packsOf(i);
        if (packs != null) {
            return packs;
        }
        AmountParser.Range count = supplied(i);
        boolean part = count != null && isFractionalDose(tokens, i, count.max());
        if (count == null || part
                || SigVocabulary.DAYS_IN.containsKey(tokens.at(count.next()).word()) || containers(i) > 0) {
            return null;
        }
        AmountParser.Unit unit = amounts.unit(count.next());
        if (tokens.is(i, "quantity") && unit != null && isDoseNotSupply(unit)) {
            return null;                                                           // "Quantity: 1 puff", "Quantity: 1 teaspoon"
        }
        int next = afterUnit(count);
        // "#60 x 3"
        boolean refills = tokens.is(next, "x") && tokens.isNumber(next + 1) && !isMeasured(next + 2);
        return new PhraseMatch<>(counted(count, unit), refills ? next + 2 : next);
    }

    /** A fractional quantity can be the dose itself unless an explicit dispensing verb precedes it. */
    static boolean isFractionalDose(SigTokens tokens, int label, ExactAmount amount) {
        return ExactAmount.ONE.isAbove(amount) && !amount.isZero() && !tokens.is(label, HANDED_OUT);
    }

    /** A drop, puff, spray, spoon or strength after {@code quantity} is one dose, not what the pharmacy hands out. */
    private static boolean isDoseNotSupply(AmountParser.Unit unit) {
        DoseUnit u = unit.unit();
        return u == DoseUnit.DROP || u == DoseUnit.PUFF || u == DoseUnit.SPRAY || u == DoseUnit.DOSE
                || u.isStrength() || u == DoseUnit.MILLILITRE && unit.scale() != 1;
    }

    /** {@code 3 packs of 28}, {@code disp 2 boxes of 30 tabs}: packages with the number of units in each. */
    private PhraseMatch<SigPhrase.Dispensed> packsOf(int i) {
        int supply = afterSupplyWord(i);
        AmountParser.Range packs = amounts.range(supply < 0 ? i : supply);
        boolean each = packs != null && tokens.is(packs.next(), "pack", "packs", "package", "packages", "box", "boxes",
                "card", "cards") && tokens.is(packs.next() + 1, "of");
        AmountParser.Range held = each ? amounts.range(packs.next() + 2) : null;
        if (held == null || !held.min().sameValue(held.max()) || !packs.min().sameValue(packs.max())) {
            return null;
        }
        AmountParser.Unit unit = amounts.unit(held.next());
        if (unit != null && !isHandedOut(unit.unit())) {
            return null;                                                           // "3 boxes of 100 mg" names strength
        }
        int next = unit == null ? held.next() : unit.next();
        ExactAmount all = held.max().times(packs.max()).times(unit == null ? 1 : unit.scale());
        boolean ends = tokens.isEnd(next) || tokens.endsSentence(next) || tokens.is(next, ",", ")");
        DoseUnit counted = unit == null ? DoseUnit.UNSTATED : unit.unit();
        return ends ? new PhraseMatch<>(new SigPhrase.Dispensed(all, all, counted, false), next) : null;
    }

    /**
     * Reads how often a part of the supply is handed out: {@code dispense weekly}, {@code dispense 14 tablets weekly},
     * {@code dispense 7 tablets, every 3 days}.
     *
     * @param i         int position
     * @param scheduled boolean whether the dose has its schedule already, so that one after a comma is not the dose's
     * @return int the position after the schedule, or -1
     */
    int afterParts(int i, boolean scheduled) {
        if (!tokens.is(i, HANDED_OUT)) {
            return -1;
        }
        AmountParser.Range count = supplied(i);
        int next = count == null ? afterSupplyWord(i) : afterUnit(count);
        next = scheduled && tokens.is(next, ",") ? next + 1 : next;
        PhraseMatch<Schedule> often = schedules.schedule(next);
        boolean length = often != null && tokens.is(often.next(), "supply", "supplies", "worth");
        return often == null || length ? -1 : often.next();                        // but "a month's supply"
    }

    /**
     * Whether a count for the pharmacy is only a part of what is supplied: {@code mitte 14 tablets weekly},
     * {@code 7 at a time}, {@code 2 tablets for travel}, {@code 3 x 5 mL}.
     *
     * @param i int position
     * @return boolean {@code true} when the count says nothing about the whole quantity
     */
    boolean isPart(int i) {
        AmountParser.Range count = supplied(i);
        if (count == null) {
            return false;
        }
        int next = afterUnit(count);
        boolean handedOut = tokens.is(i, HANDED_OUT);
        PhraseMatch<Schedule> often = schedules.schedule(next);
        return often != null && often.phrase().days() >= 7
                || tokens.is(next, "per", "each", "a", "/") || tokens.is(next, "at")
                && tokens.is(next + 1, "a", "once", "the")
                || handedOut && tokens.is(next, "for") && !tokens.isNumber(next + 1)
                && !ComplaintWords.contains(tokens.at(next + 1).word())
                || tokens.is(next, "x") && tokens.isNumber(next + 1) && amounts.unit(next + 2) != null;
    }

    private int afterUnit(AmountParser.Range count) {
        AmountParser.Unit unit = amounts.unit(count.next());
        return unit == null ? count.next() : afterSize(unit.next());
    }

    private boolean isMeasured(int i) {
        return amounts.unit(i) != null || SigVocabulary.DAYS_IN.containsKey(tokens.at(i).word());
    }

    /**
     * Finds the end of the words that open a length of supply: {@code mitte}, {@code fill for}, {@code give} before
     * {@code a 3 month supply}, {@code QS} before {@code 30 days}.
     *
     * @param i int position
     * @return int the position after them, or -1
     */
    int afterFillWord(int i) {
        int enough = tokens.skip(i, "fill", "give", "provide", "dispense", "disp", "mitte", "supply", "a", "qty",
                "quantity", ":");
        if (tokens.is(enough, "qs", "enough", "sufficient")) {                     // "dispense QS 30 days"
            return tokens.skip(enough + 1, "quantity", "qty", "amount", "supply", "medication", "to", "last", ":");
        }
        return tokens.is(i, "fill", "give", "provide", "prescribe", "renew") ? i + 1 : afterSupplyWord(i);
    }
}
