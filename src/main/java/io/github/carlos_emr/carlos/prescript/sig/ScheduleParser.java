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

import io.github.carlos_emr.carlos.prescript.sig.DispenseCalculator.PeriodicFrequency;
import io.github.carlos_emr.carlos.prescript.sig.EyeSiteResolver.EyePair;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.IntermittentCourse;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigScan.*;
import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Parses administration route, frequency schedule, intermittent treatment cycles, daytime-hourly
 * restrictions, {@code OD} disambiguation, and course duration (standard units and Canadian
 * {@code n/7}, {@code n/52}, {@code n/12} shorthand).
 *
 * @since 2026-12-15
 */
public final class ScheduleParser {

    /** Shared stateless default schedule parser instance. */
    public static final ScheduleParser DEFAULT = new ScheduleParser(
            DoseConditionParser.DEFAULT, EyeSiteResolver.DEFAULT, RouteResolver.DEFAULT);

    /**
     * Resolved schedule, route, and optional intermittent cycle for one dosing step.
     *
     * <p>Spans are offsets in the dosing text the schedule was read from: the step's dosing clause,
     * or its eye-dose clause in an ophthalmic context ({@link SigStep#scheduleDosing(boolean)}).
     * Both are prefixes of the step's text, with parenthesised supply notes blanked to spaces, so a
     * span also indexes the step's text.
     *
     * @param route             String resolved route or ophthalmic site
     * @param frequencySpan     TextSpan where the saved frequency is written, or {@code null} when no
     *                          frequency was read
     * @param frequencyCode     String canonical frequency code (e.g. {@code "BID"}, {@code "OD"}, {@code "Q6H"}), or {@code ""}
     * @param clarification     SigClarification question the schedule raises, or {@code null}
     * @param intermittent      IntermittentCourse exact intermittent cycle if matched, or {@code null}
     * @param doseRoute         String the route as written, which the dose is read against; equal to
     *                          {@code route} unless the schedule is withheld
     * @param doseFrequencySpan TextSpan where the written frequency is, which the dose is read against,
     *                          or {@code null}; equal to {@code frequencySpan} unless the schedule is withheld
     * @param doseFrequencyCode String canonical code of the written frequency, or {@code ""}; equal to
     *                          {@code frequencyCode} unless the schedule is withheld
     * @param frequencyRangeSpan TextSpan where a range of frequencies ({@code Q4-6H},
     *                          {@code 1-2 times daily}) is written that was read and withholds the
     *                          frequency, or {@code null}
     * @since 2026-12-15
     */
    public record ScheduleResult(
            String route,
            TextSpan frequencySpan,
            String frequencyCode,
            SigClarification clarification,
            IntermittentCourse intermittent,
            String doseRoute,
            TextSpan doseFrequencySpan,
            String doseFrequencyCode,
            TextSpan frequencyRangeSpan) {

        ScheduleResult(String route, TextSpan frequencySpan, String frequencyCode, SigClarification clarification) {
            this(route, frequencySpan, frequencyCode, clarification, null);
        }

        ScheduleResult(String route, TextSpan frequencySpan, String frequencyCode, SigClarification clarification,
                IntermittentCourse intermittent) {
            this(route, frequencySpan, frequencyCode, clarification, intermittent, route, frequencySpan, frequencyCode,
                    null);
        }

        /**
         * A schedule withheld by a hold or a dose change: no route, frequency or course is saved, but
         * the dose is still read where the directions write it, against the route and frequency of
         * {@code written}, as the base parser read it.
         */
        static ScheduleResult withheld(SigClarification clarification, ScheduleResult written) {
            return withheld("", clarification, written);
        }

        /**
         * A withheld schedule that still saves {@code route}: no frequency or course is saved, but the
         * dose is read against the route and frequency of {@code written}, so that a dose written in a
         * later sentence or clause is never taken for the first one.
         */
        static ScheduleResult withheld(String route, SigClarification clarification, ScheduleResult written) {
            return new ScheduleResult(route, null, "", clarification, null,
                    written.route(), written.frequencySpan(), written.frequencyCode(), written.frequencyRangeSpan());
        }
    }

    /**
     * Parsed course duration and unit for one dosing step.
     *
     * @param duration          String duration value text ({@code "0"} when omitted or alternate)
     * @param durationUnit      String unit code ({@code D}, {@code W}, {@code M}, or {@code ""})
     * @param alternateDuration boolean {@code true} when a range of durations (e.g. {@code 5-7 days}) was written
     * @param span              TextSpan where the course that was read is written (the course, the
     *                          {@code n/7} shorthand, the range of durations, or the intermittent
     *                          course), in the dosing text it was read from; {@code null} when none was read
     * @since 2026-12-15
     */
    public record DurationResult(String duration, String durationUnit, boolean alternateDuration, TextSpan span) {}

    private static final String CLOCK_TIME =
            "(?:[0-9]{1,2}(?::[0-9]{2})?\\h*+[ap]\\.?m\\.?|[0-9]{1,2}:[0-9]{2}|[0-2][0-9][0-5][0-9])";
    private static final String CLOCK_START = "(?:" + CLOCK_TIME + "|[0-9]{1,2})";
    private static final String CLOCK_WINDOW = CLOCK_START + "\\h*+(?:[-\\u2013\\u2014]|to|until|through)\\h*+" + CLOCK_TIME
            + "|between\\h++" + CLOCK_START + "\\h*+(?:and|&)\\h*+" + CLOCK_TIME
            + "|(?:from|between)\\h++[0-9]{1,2}\\h++(?:to|and)\\h++(?:1[3-9]|2[0-4])";

    /** The {@link ProductContext.StrengthMeasure} whose unit also counts doses ({@code 10 units SC}). */
    private static final String DOSE_COUNTING_MEASURE = "iu";
    private static final String UNIT_WORD = "(international\\h++units?|[a-z\u00b5\u03bc]++)";
    /**
     * A single amount and its unit, ending just before a parenthesis: {@code 10} and {@code mg} in
     * {@code Take 10 mg (}. The upper bound of a range ({@code 5-10 mg (}) does not match.
     */
    private static final Pattern AMOUNT_BEFORE_PARENTHESIS = Pattern.compile(
            "(?<![\\w.,/\u2013-])([0-9]++(?:\\.[0-9]++)?|\\.[0-9]++)\\h*+" + UNIT_WORD + "\\h*+\\z",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /**
     * The first amount inside a parenthesis (a count, a fraction, or a whole number and a
     * fraction) and the unit written after it, when there is one.
     */
    private static final Pattern AMOUNT_IN_PARENTHESIS = Pattern.compile(
            "(?<![\\w.,/])(" + COUNT + "\\b(?:/[0-9]++)?)(?:\\h++([0-9]++/[0-9]++))?\\h*+" + UNIT_WORD + "?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** A solid unit counted in whole or part units, the only one a mass can be restated in unchecked. */
    private static final Pattern COUNTED_SOLID = Pattern.compile(
            "(?:tab(?:let)?s?|caps?(?:ules?)?|caplets?|pills?|lozenges?)", Pattern.CASE_INSENSITIVE);

    private static final Pattern NON_SCHEDULE_DAY = Pattern.compile(
            "\\b(?:(?:start(?:s|ing)?|begin(?:s|ning)?)(?:\\h++on)?\\h++" + WEEKDAY
                    + "|(?:avoid|the)\\h++sun|sun\\h++exposure)\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern VARIABLE_SCHEDULE = Pattern.compile(
            "\\b(?:(?:while|when)\\s++awake|waking\\s++hours|except|weekdays?|weekends?"
                    + "|" + WEEKDAY + "s?|m\\h*+[-\\u2013\\u2014]\\h*+f|m/?w/?f"
                    + "|" + CLOCK_WINDOW
                    + "|(?:alternate|alternating|odd|even)[\\s-]++(?:days|weeks)|on\\s++days?\\s++[0-9]++"
                    + "|every[\\s-]++(?:other|second|third|fourth|fifth|sixth|seventh|[0-9]++(?:st|nd|rd|th))[\\s-]++(?:day|week)"
                    + "|(?:and|plus)\\s++(?:take\\s++)?(?:an?\\s++extra\\s++|(?:" + COUNT + "|1/2|half)\\s*+)"
                    + "(?:tab(?:let)?s?|caps?(?:ules?)?|puffs?|ml|units?|at\\s++(?:night|bedtime)))\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern DAYTIME_RESTRICTION = Pattern.compile(
            "\\b(?:during\\s++(?:the\\s++)?day(?:time)?|daytime(?:\\s++(?:hours|only))?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOURLY_FREQUENCY_CODE = Pattern.compile("^Q[0-9]+(?:-[0-9]+)?H$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ALTERNATE_DURATION = Pattern.compile(
            "\\b[0-9]++(?:\\s*+(?:days?|weeks?|months?|[dwm]))?\\s*+(?:to|or|[-\\u2013\\u2014])\\s*+[0-9]++\\s*+(?:days?|weeks?|months?|[dwm])\\b",
            Pattern.CASE_INSENSITIVE);

    private static final String WEEKLY_DAY_UNIT = "(?:days?|d)\\h*+(?:(?:a|each|per|every)\\h++|/\\h*+)(?:week|wk)";
    private static final Pattern DAYS_PER_WEEK = Pattern.compile("(?<![a-z])" + WEEKLY_DAY_UNIT + "\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEEKLY_COURSE = Pattern.compile(
            "\\s*+[,;]?\\s*+(?:for\\s++)?([1-7]|one|two|three|four|five|six|seven)\\h*+" + WEEKLY_DAY_UNIT
                    + "\\s++(?:for\\s++|[x\\u00d7]\\s*+)([1-9][0-9]*+)\\h*+(weeks?|w)[.,;\\s]*+", Pattern.CASE_INSENSITIVE);

    private static final String CYCLE_AMOUNT = "(?:[0-9]++|one|two|three|four|five|six|seven|eight|nine|ten)";
    private static final String CYCLE_UNIT = "(?:days?|d|weeks?|wks?|w)";
    /**
     * The "on" half of an on/off cycle: {@code 3 weeks on, 1 week off}. After a course "on" is
     * usually a preposition ({@code x 7 days on an empty stomach}), so it opens a cycle only when
     * it ends its phrase or an "off" half follows in the same sentence.
     */
    private static final Pattern ON_OFF_MARKER = Pattern.compile(
            "\\b" + CYCLE_AMOUNT + "\\h*+" + CYCLE_UNIT + "\\h++on\\b"
                    + "(?=\\h*+(?:[,;/.)]|\\z)"
                    + "|[^.;\\r\\n]{0,40}?\\b(?:" + CYCLE_AMOUNT + "|an?)(?:\\h*+" + CYCLE_UNIT + ")?\\h++off\\b)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ON_OFF_COURSE = Pattern.compile(
            "\\s*+[,;]?\\s*+(?:for\\s++)?(" + CYCLE_AMOUNT + ")\\h*+(days?|d|weeks?|wks?|w)\\h++on"
                    + "\\h*+(?:[,;/]|\\band\\b)?\\h*+(" + CYCLE_AMOUNT + ")\\h*+(days?|d|weeks?|wks?|w)\\h++off"
                    + "(?:\\s*+[,;]?\\s*+(?:for\\s++|[x\\u00d7]\\s*+)([1-9][0-9]*+)\\h*+(days?|weeks?|months?|mo|[dwm]))[.,;\\s]*+",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern EVERY_OTHER_WEEK_MARKER = Pattern.compile(
            "\\b(?:every[\\s-]++other[\\s-]++week|(?:alternate|alternating)[\\s-]++weeks)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern EVERY_OTHER_WEEK_COURSE = Pattern.compile(
            "\\s*+[,;]?\\s*+(?:on\\s++)?(?:every[\\s-]++other[\\s-]++week|(?:alternate|alternating)[\\s-]++weeks)"
                    + "(?:\\s++|[,;]\\s*+)(?:for\\s++|[x\\u00d7]\\s*+)([1-9][0-9]*+)\\h*+(days?|weeks?|w|d)[.,;\\s]*+",
            Pattern.CASE_INSENSITIVE);

    private final DoseConditionParser doseConditions;
    private final EyeSiteResolver eyeResolver;
    private final RouteResolver routeResolver;

    /**
     * Creates a schedule parser backed by {@code doseConditions}, {@code eyeResolver} and
     * {@code routeResolver}. The parser splits no text: the steps, their dosing clauses and the
     * sentence boundary it needs come from the clause splitter through its caller.
     *
     * @param doseConditions DoseConditionParser holds, dose changes and thresholds that withhold a schedule
     * @param eyeResolver    EyeSiteResolver ophthalmic site resolver
     * @param routeResolver  RouteResolver written-route resolver
     * @throws NullPointerException when any component is {@code null}
     */
    public ScheduleParser(DoseConditionParser doseConditions, EyeSiteResolver eyeResolver, RouteResolver routeResolver) {
        this.doseConditions = Objects.requireNonNull(doseConditions, "doseConditions");
        this.eyeResolver = Objects.requireNonNull(eyeResolver, "eyeResolver");
        this.routeResolver = Objects.requireNonNull(routeResolver, "routeResolver");
    }

    /**
     * Reads route, frequency, intermittent cycle, and any clarification for {@code step}, from the
     * clause its schedule is read from ({@link SigStep#scheduleDosing(boolean)}).
     *
     * <p>Where the first sentence of that clause ends is the document's answer, carried on the step
     * ({@link SigStep#scheduleSentenceBreak(boolean)}): this parser asks no boundary again.
     *
     * @param step       SigStep the step, with the dosing clauses and sentence breaks its document derived
     * @param eyeContext boolean {@code true} when ophthalmic rules apply
     * @return ScheduleResult resolved schedule; its spans index {@code step.scheduleDosing(eyeContext)}
     */
    public ScheduleResult readSchedule(SigStep step, boolean eyeContext) {
        String instructions = step.text();
        String dosing = step.scheduleDosing(eyeContext);
        if (doseConditions.hasDoseModification(instructions, 0, instructions.length())
                || doseConditions.hasHoldOnNamedDays(instructions)) {
            return ScheduleResult.withheld(eyeContext ? SigClarification.FREQUENCY : null,
                    readWrittenSchedule(step, dosing, eyeContext));
        }
        TextSpan condition = doseConditions.findMeasurementCondition(dosing);
        int afterDose = condition != null && hasSchedule(dosing.substring(0, condition.start()))
                ? condition.end() : dosing.length();
        if ((afterDose < dosing.length() && hasSchedule(dosing.substring(afterDose)))
                || doseConditions.hasConditionalRate(instructions, dosing.length(), instructions.length())
                || doseConditions.findAdditionalDose(instructions, afterDose, instructions.length()) != null) {
            return new ScheduleResult("", null, "", eyeContext ? SigClarification.FREQUENCY : null);
        }
        if (step.scheduleHasLaterSentenceDose(eyeContext)) {
            // Two sentences, two schedules: no single frequency can be multiplied. The route the
            // first sentence names still applies to the course, as the base parser saved it, and the
            // dose is read against the first sentence's frequency, never from the later sentence.
            String firstSentence = dosing.substring(0, step.scheduleSentenceBreak(eyeContext));
            ScheduleResult first = readAdministration(step, firstSentence, eyeContext);
            return ScheduleResult.withheld(first.route(), eyeContext ? SigClarification.FREQUENCY : null, first);
        }
        return readWrittenSchedule(step, dosing, eyeContext);
    }

    /** Reads the written route and frequency of {@code dosing}, intermittent cycles included. */
    private ScheduleResult readWrittenSchedule(SigStep step, String dosing, boolean eyeContext) {
        ScheduleResult intermittent = readIntermittentSchedule(step, dosing, eyeContext);
        return intermittent != null ? intermittent : readAdministration(step, dosing, eyeContext);
    }

    /**
     * Returns {@code true} when a parenthesized dose is written separately from an outer supply
     * count (e.g. {@code 7 tablets (1 PO OD)}), preventing the outer supply count from becoming the dose.
     * A strength restated in product units ({@code 10 mg (1 tablet PO BID)}) is one dose, not a
     * supply count, unless the known product strength contradicts it.
     *
     * @param step     SigStep the step, whose dosing clause the schedule's spans index
     * @param schedule ScheduleResult parsed schedule
     * @param product  ProductContext staged product, whose strength checks a restated dose
     * @return boolean {@code true} when a separate parenthesized dose is detected
     */
    public boolean hasSeparateParenthesizedDose(SigStep step, ScheduleResult schedule, ProductContext product) {
        if (step.text().indexOf('(') < 0 || schedule.frequencySpan() == null
                || eyeResolver.isEyeSite(schedule.route())) {
            return false;
        }
        String dosing = step.dosing();
        if (hasDoseInParentheses(dosing, schedule.frequencySpan(), product)) {
            return true;
        }
        Matcher od = OD_ABBREVIATION.matcher(dosing);
        return od.find() && hasDoseInParentheses(dosing, new TextSpan(od.start(), od.end()), product);
    }

    /**
     * Extracts the course duration and unit from {@code dosing} (or returns the intermittent
     * course's calendar length when present).
     *
     * @param dosing         String dosing clause starting from the end of the matched frequency
     * @param frequencyCode  String resolved canonical frequency code
     * @param frequencyStart int frequency start offset, or {@code -1}
     * @param frequencyEnd   int frequency end offset, or {@code -1}
     * @param intermittent   IntermittentCourse matched intermittent cycle, or {@code null}
     * @return DurationResult parsed duration, unit, and alternate-duration flag
     */
    public DurationResult readDuration(String dosing, String frequencyCode,
            int frequencyStart, int frequencyEnd, IntermittentCourse intermittent) {
        String duration = "0";
        String durationUnit = "";
        String durationUnitSpec = "";
        TextSpan span = null;
        if (intermittent != null) {
            duration = intermittent.duration();
            durationUnit = intermittent.durationUnit();
            span = intermittent.span();
        } else {
            Matcher course = COURSE.matcher(dosing);
            while (course.find()) {
                if (course.start() >= frequencyStart && course.start() < frequencyEnd) {
                    continue;
                }
                if (DAYS_PER_WEEK.matcher(dosing).region(course.start(2), dosing.length()).lookingAt()) {
                    continue;
                }
                if (isTimingInterval(dosing, course.start())) {
                    continue;
                }
                String amount = course.group(1);
                duration = amount.startsWith(".") ? "0" + amount : amount;
                durationUnitSpec = course.group(2);
                span = new TextSpan(course.start(), course.end());
                break;
            }
            if (durationUnitSpec.isEmpty()) {
                Matcher shorthand = SHORTHAND_DURATION.matcher(dosing);
                while (shorthand.find()) {
                    boolean introduced = shorthand.group(1) != null;
                    boolean afterFrequency = frequencyStart >= 0 && shorthand.start(2) > frequencyStart;
                    boolean dated = !introduced && DATE_WORDS.contains(lowerCase(wordBefore(dosing, shorthand.start(2))));
                    if ((introduced || afterFrequency) && !dated && !isTimingInterval(dosing, shorthand.start(2))) {
                        duration = shorthand.group(2);
                        span = new TextSpan(shorthand.start(2), shorthand.end());
                        durationUnitSpec = switch (shorthand.group(3)) {
                            case "7" -> "days";
                            case "52" -> "weeks";
                            default -> "months";
                        };
                        break;
                    }
                }
            }
            if (durationUnitSpec.isEmpty()) {
                if (frequencyCode != null && !frequencyCode.isEmpty()) {
                    PeriodicFrequency period = DispenseCalculator.periodicFrequency(frequencyCode);
                    durationUnit = period == null ? "D" : period.durationUnit();
                }
            } else {
                durationUnit = String.valueOf(Character.toUpperCase(durationUnitSpec.charAt(0)));
            }
        }
        Matcher alternate = ALTERNATE_DURATION.matcher(dosing);
        boolean alternateDuration = alternate.find();
        if (alternateDuration) {
            duration = "0";
            span = new TextSpan(alternate.start(), alternate.end());
        }
        return new DurationResult(duration, durationUnit, alternateDuration, span);
    }

    /**
     * Returns {@code true} when {@code dosing} contains a variable, non-uniform, or alternate-duration
     * schedule marker that must not be auto-suggested from a card quantity edit.
     *
     * @param dosing String dosing clause text
     * @return boolean {@code true} when variable/intermittent/alternate-duration markers exist
     */
    public boolean hasNonUniformSuggestionMarker(String dosing) {
        return hasVariableSchedule(dosing)
                || DAYS_PER_WEEK.matcher(dosing).find()
                || ON_OFF_MARKER.matcher(dosing).find()
                || EVERY_OTHER_WEEK_MARKER.matcher(dosing).find()
                || ALTERNATE_DURATION.matcher(dosing).find();
    }

    /**
     * Converts a matched frequency phrase into CARLOS's canonical frequency code.
     *
     * @param phrase  String matched frequency phrase
     * @param eyeOrOd boolean {@code true} when ophthalmic or {@code OD} context restricts nonstandard rates
     * @return String canonical frequency code, or {@code ""} when unsupported
     */
    public static String frequencyCodeForPhrase(String phrase, boolean eyeOrOd) {
        String trimmed = phrase.trim();
        if (OD_ABBREVIATION.matcher(trimmed).matches()) {
            return "OD";
        }
        Matcher count = WRITTEN_FREQUENCY.matcher(trimmed);
        if (!count.matches()) {
            Matcher interval = INTERVAL.matcher(trimmed);
            if (interval.matches()) {
                return intervalCode(interval);
            }
            return switch (trimmed.toLowerCase(Locale.ROOT)) {
                case "daily" -> "OD";
                case "weekly" -> FREQ_WEEKLY;
                case "monthly" -> "Q1Month";
                default -> trimmed.contains(".") ? trimmed.replace(".", "").toUpperCase(Locale.ROOT) : trimmed;
            };
        }
        int doses = doseCount(count.group(1), count.group(2));
        if (doses == 0) {
            return "";
        }
        char unit = periodUnit(count.group(3));
        String standard = switch (unit) {
            case 'W' -> switch (doses) {
                case 1 -> FREQ_WEEKLY;
                case 2 -> TWICE_WEEKLY;
                default -> "";
            };
            case 'M' -> doses == 1 ? "Q1Month" : "";
            default -> switch (doses) {
                case 1 -> "OD";
                case 2 -> "BID";
                case 3 -> "TID";
                case 4 -> "QID";
                default -> "";
            };
        };
        if (!standard.isEmpty() || eyeOrOd) {
            return standard;
        }
        return doses + " times " + switch (unit) {
            case 'W' -> "weekly";
            case 'M' -> "monthly";
            default -> "daily";
        };
    }

    private ScheduleResult readIntermittentSchedule(SigStep step, String dosing, boolean eyeContext) {
        Matcher days = DAYS_PER_WEEK.matcher(dosing);
        if (days.find()) {
            return readDaysPerWeekSchedule(step, dosing, days, eyeContext);
        }
        if (ON_OFF_MARKER.matcher(dosing).find()) {
            return readOnOffSchedule(step, dosing, eyeContext);
        }
        if (EVERY_OTHER_WEEK_MARKER.matcher(dosing).find()) {
            return readEveryOtherWeekSchedule(step, dosing, eyeContext);
        }
        return null;
    }

    private ScheduleResult readDaysPerWeekSchedule(SigStep step, String dosing, Matcher days, boolean eyeContext) {
        String withoutDayUnit = days.replaceAll(match -> " ".repeat(match.group().length()));
        ScheduleResult schedule = readAdministration(step, withoutDayUnit, eyeContext);
        if (schedule.clarification() != null) {
            return schedule;
        }
        TextSpan rate = schedule.frequencySpan();
        Matcher weekly = WEEKLY_COURSE.matcher(dosing);
        if (rate != null && weekly.region(rate.end(), dosing.length()).matches()
                && isDailyRate(schedule.frequencyCode())
                && !COURSE.matcher(dosing).region(0, rate.start()).find()) {
            int daysPerWeek = Integer.parseInt(convertWordToNumerical(weekly.group(1)));
            String weeks = weekly.group(2);
            BigDecimal treatmentDays = new BigDecimal(weeks).multiply(BigDecimal.valueOf(daysPerWeek));
            return new ScheduleResult(schedule.route(), rate, schedule.frequencyCode(), null,
                    new IntermittentCourse(weeks, "W", treatmentDays, new TextSpan(weekly.start(), weekly.end())));
        }
        return clarifyIntermittent(dosing, schedule.route(), eyeContext);
    }

    private ScheduleResult readOnOffSchedule(SigStep step, String dosing, boolean eyeContext) {
        Matcher onOff = ON_OFF_COURSE.matcher(dosing);
        String withoutOnOff = onOff.find() ? replaceRegionWithSpaces(dosing, onOff.start(), onOff.end()) : dosing;
        ScheduleResult schedule = readAdministration(step, withoutOnOff, eyeContext);
        if (schedule.clarification() != null) {
            return schedule;
        }
        TextSpan rate = schedule.frequencySpan();
        if (rate != null && onOff.region(rate.end(), dosing.length()).matches()
                && isDailyRate(schedule.frequencyCode())
                && !COURSE.matcher(dosing).region(0, rate.start()).find()) {
            long onDays = intermittentUnitDays(onOff.group(1), onOff.group(2));
            long offDays = intermittentUnitDays(onOff.group(3), onOff.group(4));
            String courseAmount = onOff.group(5);
            String courseUnit = String.valueOf(Character.toUpperCase(onOff.group(6).charAt(0)));
            long unitDays = (long) DispenseCalculator.findNDays(courseUnit);
            if (onDays > 0 && offDays > 0 && unitDays > 0) {
                BigInteger courseDays = new BigInteger(courseAmount).multiply(BigInteger.valueOf(unitDays));
                BigInteger[] cycles = courseDays.divideAndRemainder(BigInteger.valueOf(onDays + offDays));
                if (cycles[0].signum() > 0 && cycles[1].signum() == 0) {
                    BigDecimal treatmentDays = new BigDecimal(cycles[0].multiply(BigInteger.valueOf(onDays)));
                    return new ScheduleResult(schedule.route(), rate, schedule.frequencyCode(), null,
                            new IntermittentCourse(courseAmount, courseUnit, treatmentDays,
                                    new TextSpan(onOff.start(), onOff.end())));
                }
            }
        }
        return clarifyIntermittent(dosing, schedule.route(), eyeContext);
    }

    private ScheduleResult readEveryOtherWeekSchedule(SigStep step, String dosing, boolean eyeContext) {
        String withoutMarker = EVERY_OTHER_WEEK_MARKER.matcher(dosing)
                .replaceAll(match -> " ".repeat(match.group().length()));
        ScheduleResult schedule = readAdministration(step, withoutMarker, eyeContext);
        if (schedule.clarification() != null) {
            return schedule;
        }
        TextSpan rate = schedule.frequencySpan();
        Matcher alternate = EVERY_OTHER_WEEK_COURSE.matcher(dosing);
        if (rate != null && alternate.region(rate.end(), dosing.length()).matches()
                && isDailyRate(schedule.frequencyCode())
                && !COURSE.matcher(dosing).region(0, rate.start()).find()) {
            String courseAmount = alternate.group(1);
            String courseUnit = String.valueOf(Character.toUpperCase(alternate.group(2).charAt(0)));
            long unitDays = (long) DispenseCalculator.findNDays(courseUnit);
            if (unitDays > 0) {
                BigInteger courseDays = new BigInteger(courseAmount).multiply(BigInteger.valueOf(unitDays));
                BigInteger[] cycles = courseDays.divideAndRemainder(BigInteger.valueOf(14));
                if (cycles[0].signum() > 0 && cycles[1].signum() == 0) {
                    BigDecimal treatmentDays = new BigDecimal(cycles[0].multiply(BigInteger.valueOf(7)));
                    return new ScheduleResult(schedule.route(), rate, schedule.frequencyCode(), null,
                            new IntermittentCourse(courseAmount, courseUnit, treatmentDays,
                                    new TextSpan(alternate.start(), alternate.end())));
                }
            }
        }
        return clarifyIntermittent(dosing, schedule.route(), eyeContext);
    }

    /**
     * The eye sites the route reading sees: {@code sites} without those the lexer reads as the French
     * "or" in the bracket-blanked {@code routeText} ({@link SigLexer#isFrenchOrInRouteText}).
     */
    private static List<SigToken> routeSites(List<SigToken> sites, String routeText, boolean eyeContext) {
        List<SigToken> kept = new ArrayList<>(sites.size());
        for (SigToken site : sites) {
            if (!SigLexer.isFrenchOrInRouteText(routeText, site, eyeContext)) {
                kept.add(site);
            }
        }
        return kept.size() == sites.size() ? sites : kept;
    }

    private ScheduleResult readAdministration(SigStep step, String dosing, boolean eyeContext) {
        EyePair pair = eyeContext ? eyeResolver.separateEyeDoses(dosing) : EyePair.NONE;
        if (pair == EyePair.UNSUPPORTED) {
            return new ScheduleResult("", null, "", SigClarification.SEPARATE_EYES);
        }
        dosing = dosing.replace('(', ' ').replace(')', ' ').replace('\u00d7', 'x');
        Matcher od = OD_ABBREVIATION.matcher(dosing);
        boolean hasOd = od.find();
        // The oral wording is read as the code PO, padded to its own length so that routeText keeps
        // the offsets of dosing, which the lexer's eye sites index. The route's eye sites are the
        // ones that stand in routeText, not in dosing: the base parser read them from this text, so a
        // site with a full stop written against the wording ("OS.per os") stands once it is " PO".
        String routeText = (hasOd ? ORAL_CONTEXT : PER_OS_ROUTE).matcher(dosing)
                .replaceAll(oral -> " PO" + " ".repeat(Math.max(1, oral.group().length() - 3)));
        List<SigToken> eyeSites = routeSites(step.eyeSitesIn(routeText), routeText, eyeContext);
        String route = routeResolver.resolve(routeText, eyeSites);
        if (eyeContext && eyeResolver.conflictingEyeSites(routeText, pair, eyeSites)) {
            return new ScheduleResult("", null, "", SigClarification.SEPARATE_EYES);
        }
        if (NON_EYE_PAIR.matcher(dosing).find()) {
            return new ScheduleResult(route, null, "", null);
        }
        if (pair == EyePair.EQUAL) {
            route = "OU";
        } else if (eyeContext && eyeResolver.dispensingSites(step.eyeDose(), true) == 0) {
            return new ScheduleResult(route, null, "", SigClarification.ALLOCATION);
        }
        boolean eyeOrOd = hasOd || eyeContext || eyeResolver.isEyeSite(route);
        Matcher range = FREQUENCY_RANGE.matcher(dosing);
        if (range.find()) {
            return new ScheduleResult(route, null, "", eyeOrOd ? SigClarification.FREQUENCY : null, null,
                    route, null, "", new TextSpan(range.start(), range.end()));
        }
        if (hasVariableSchedule(dosing)) {
            return new ScheduleResult(route, null, "", eyeOrOd ? SigClarification.FREQUENCY : null);
        }
        Matcher ceiling = DAILY_LIMIT.matcher(dosing);
        if (ceiling.find() && EXPLICIT_FREQUENCY.matcher(dosing.substring(0, ceiling.start())).find()) {
            dosing = replaceRegionWithSpaces(dosing, ceiling.start(), ceiling.end());
        }
        Matcher schedule = EXPLICIT_FREQUENCY.matcher(dosing);
        TextSpan frequency = schedule.find() ? new TextSpan(schedule.start(), schedule.end()) : null;
        String code = frequency == null ? null : frequencyCodeForPhrase(schedule.group().trim(), eyeOrOd);
        if ("".equals(code)) {
            return new ScheduleResult(route, null, "", eyeOrOd ? SigClarification.FREQUENCY : null);
        }
        if (code != null && HOURLY_FREQUENCY_CODE.matcher(code).matches() && DAYTIME_RESTRICTION.matcher(dosing).find()) {
            return new ScheduleResult(route, null, "", eyeOrOd ? SigClarification.FREQUENCY : null);
        }
        if (code != null) {
            int previousEnd = frequency.end();
            while (schedule.find()) {
                if (!code.equalsIgnoreCase(frequencyCodeForPhrase(schedule.group().trim(), eyeOrOd))
                        || wordsOf(dosing.substring(previousEnd, schedule.start())).contains("and")) {
                    SigClarification conflict = hasOd ? SigClarification.OD : SigClarification.FREQUENCY;
                    return new ScheduleResult(route, null, "", eyeOrOd ? conflict : null);
                }
                previousEnd = schedule.end();
            }
        }
        if (!hasOd) {
            return new ScheduleResult(route, frequency, code == null ? "" : code, null);
        }
        return resolveOdAbbreviation(dosing, eyeSites, route, frequency, code, od, eyeContext);
    }

    private ScheduleResult resolveOdAbbreviation(String dosing, List<SigToken> eyeSites, String route,
            TextSpan frequency, String code, Matcher od, boolean eyeContext) {
        TextSpan odToken = new TextSpan(od.start(), od.end());
        if (od.find()) {
            return new ScheduleResult(route, null, "", SigClarification.OD);
        }
        boolean canMeanRightEye = eyeContext && (route.isEmpty() || "OD".equals(route));
        if (frequency == null) {
            return new ScheduleResult(route, canMeanRightEye ? null : odToken,
                    canMeanRightEye ? "" : "OD", canMeanRightEye ? SigClarification.OD : null);
        }
        boolean namedEye = WRITTEN_EYE.matcher(dosing).find() || !eyeSites.isEmpty();
        if ("OD".equals(code) && !namedEye && (!eyeContext || "PO".equalsIgnoreCase(route))) {
            return new ScheduleResult(route, frequency, code, null);
        }
        if (canMeanRightEye) {
            return new ScheduleResult("OD", frequency, code, null);
        }
        return new ScheduleResult(route, null, "", SigClarification.OD);
    }

    private ScheduleResult clarifyIntermittent(String dosing, String route, boolean eyeContext) {
        boolean clarify = eyeContext || OD_ABBREVIATION.matcher(dosing).find() || eyeResolver.isEyeSite(route);
        return new ScheduleResult(route, null, "", clarify ? SigClarification.FREQUENCY : null);
    }

    private static boolean hasVariableSchedule(String dosing) {
        String cleaned = NON_SCHEDULE_DAY.matcher(dosing).replaceAll(" ");
        cleaned = MIXED_FRACTION.matcher(cleaned).replaceAll(" ");
        return VARIABLE_SCHEDULE.matcher(cleaned).find();
    }

    /**
     * Returns {@code true} when {@code frequencyCode}, the code of a frequency that was read, is a
     * daily rate rather than a weekly or monthly one.
     */
    private static boolean isDailyRate(String frequencyCode) {
        return DispenseCalculator.periodicFrequency(frequencyCode) == null;
    }

    private static long intermittentUnitDays(String amountText, String unitText) {
        String number = convertWordToNumerical(amountText);
        if (!isPlainInteger(number) || number.length() > 6) {
            return 0;
        }
        long count = Long.parseLong(number);
        return count <= 0 ? 0 : count * (Character.toUpperCase(unitText.charAt(0)) == 'W' ? 7L : 1L);
    }

    private static boolean hasDoseInParentheses(String instructions, TextSpan frequency, ProductContext product) {
        int open = instructions.lastIndexOf('(', frequency.start());
        if (open <= instructions.lastIndexOf(')', frequency.start())) {
            return false;
        }
        Matcher number = DOSE_NUMBER.matcher(instructions);
        if (!number.region(0, open).find() || restatesStrengthInProductUnits(instructions, open, product)) {
            return false;
        }
        if (frequency.start() > open && number.region(open + 1, frequency.start()).find()) {
            return true;
        }
        int close = instructions.indexOf(')', frequency.end());
        String tail = instructions.substring(frequency.end(), close < 0 ? instructions.length() : close);
        String withoutCourse = COURSE.matcher(tail).replaceAll(" ");
        return DOSE_NUMBER.matcher(SHORTHAND_DURATION.matcher(withoutCourse).replaceAll(" ")).find();
    }

    /**
     * Returns {@code true} when the amount before the parenthesis at {@code open} is a strength and
     * the parenthesis restates it in product units: {@code 10 mg (1 tablet PO BID)} is one dose
     * written twice, not a supply count with its dose.
     *
     * <p>The outer amount stays a supply count when the parenthesis measures its amount the same
     * way ({@code 30 g (apply 1 g BID)}), when the unit also counts doses ({@code 300 units}), and
     * when the product strength is known and the two amounts disagree ({@code 10 mg (2 tablets}
     * of a 10 mg tablet): a direction that contradicts itself gets no frequency and no dose.
     */
    private static boolean restatesStrengthInProductUnits(String instructions, int open, ProductContext product) {
        Matcher outer = AMOUNT_BEFORE_PARENTHESIS.matcher(instructions).region(0, open);
        if (!outer.find()) {
            return false;
        }
        ProductContext.StrengthMeasure stated = ProductContext.StrengthMeasure.of(outer.group(2));
        if (stated == null || DOSE_COUNTING_MEASURE.equals(stated.measure())) {
            return false;
        }
        int close = instructions.indexOf(')', open);
        Matcher inner = AMOUNT_IN_PARENTHESIS.matcher(instructions)
                .region(open + 1, close < 0 ? instructions.length() : close);
        if (!inner.find() || ProductContext.StrengthMeasure.of(inner.group(3)) != null) {
            return false;
        }
        ExactAmount restated = countInParenthesis(inner);
        if (restated == null) {
            return false;
        }
        ProductContext.ProductStrength strength = product.singleStrength();
        if (strength == null || !strength.measure().measure().equals(stated.measure())) {
            // Nothing says how the two amounts compare. Only a mass beside a counted solid unit is
            // read as one dose; "30 g (1 pump BID)" is a supply or a package beside its dose.
            return inner.group(3) != null && COUNTED_SOLID.matcher(inner.group(3)).matches();
        }
        ExactAmount converted = ExactAmount.parse(product.unitsPerDose(outer.group(1), outer.group(1), outer.group(2))[0]);
        return !converted.isZero() && converted.compareValueTo(restated) == 0;
    }

    /**
     * Returns the count a parenthesis writes ({@code 1}, {@code 1/2}, {@code 1 1/2}), or {@code null}
     * when it is not an amount: a zero numerator or denominator, or a whole number beside a fraction
     * that is not below one ({@code 1 3/2}).
     */
    private static ExactAmount countInParenthesis(Matcher inner) {
        String count = inner.group(1);
        ExactAmount whole = ExactAmount.parse(WORD_NUMBERS.getOrDefault(count.toLowerCase(Locale.ROOT), count));
        if (whole.isZero()) {
            return null;
        }
        if (inner.group(2) == null) {
            return whole;
        }
        ExactAmount part = ExactAmount.parse(inner.group(2));
        if (count.indexOf('/') >= 0 || part.isZero() || part.compareValueTo(ExactAmount.parse("1")) >= 0) {
            return null;
        }
        return whole.plus(part);
    }

    private static String intervalCode(Matcher interval) {
        if (interval.group(1) != null && !"once".equalsIgnoreCase(interval.group(1))) {
            return "";
        }
        String amount = Objects.toString(interval.group(2), "1").toLowerCase(Locale.ROOT);
        String count = switch (amount) {
            case "twelve" -> "12";
            case "twenty-four" -> "24";
            default -> convertWordToNumerical(amount);
        };
        return switch (Character.toLowerCase(interval.group(3).charAt(0))) {
            case 'h' -> switch (count) {
                case "1", "2", "4", "6", "8", "12" -> "Q" + count + "H";
                case "24" -> "OD";
                default -> "";
            };
            case 'd' -> switch (count) {
                case "1" -> "OD";
                case "7" -> FREQ_WEEKLY;
                case "14" -> "Q2Week";
                default -> "";
            };
            case 'w' -> switch (count) {
                case "1", "2" -> "Q" + count + "Week";
                default -> "";
            };
            default -> switch (count) {
                case "1", "3" -> "Q" + count + "Month";
                default -> "";
            };
        };
    }
}
