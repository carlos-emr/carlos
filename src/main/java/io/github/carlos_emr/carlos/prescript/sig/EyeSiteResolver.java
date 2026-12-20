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

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Resolves ophthalmic administration context, eye-site routes ({@code OD}/{@code OS}/{@code OU}),
 * bilateral site multipliers ({@code 1}, {@code 2}, or {@code 0} on conflict), allocated totals,
 * opposite-eye exclusions, course drop summaries, and route inheritance across taper steps.
 *
 * @since 2026-12-15
 */
public final class EyeSiteResolver {

    /** Shared stateless default resolver instance. */
    public static final EyeSiteResolver DEFAULT = new EyeSiteResolver(SigClauseSplitter.DEFAULT);

    /** Outcome of analyzing two separately named eye doses in one step. */
    public enum EyePair {
        /** Single site or no separate-eye pair written. */
        NONE,
        /** Equal dose explicitly directed to right and left eyes (combinable as {@code OU}, multiplier {@code 2}). */
        EQUAL,
        /** Unequal doses, conflicting sites, or excluded-eye code that requires prescriber clarification. */
        UNSUPPORTED
    }

    /**
     * Ophthalmic dose clause with any trailing parenthesized course drop total extracted for validation.
     *
     * @param text        String dosing text without trailing course drop count or opposite-eye warning
     * @param courseCount String trailing course drop count digits, or {@code null} when absent
     * @since 2026-12-15
     */
    public record EyeDoseClause(String text, String courseCount) {}

    private static final Pattern EYE_DIRECTION =
            Pattern.compile("\\b(?:eyes?|ophthalmic|ocular|drops?|gtts?|instill)\\b", Pattern.CASE_INSENSITIVE);
    // The eye-site codes OU, OS, O.U. and O.S. in capitals only: case-sensitive on purpose (see isEyeDirection).
    private static final Pattern CAPITAL_EYE_ABBREVIATION = Pattern.compile("(?<![\\w.])O\\.?[SU]\\.?(?![\\w.])");
    static final Pattern WRITTEN_EYE = Pattern.compile(
            "\\b(right|left|both|each|per|r(?:t)?\\.?|l(?:t)?\\.?)\\s++eyes?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSPECIFIED_EYE = Pattern.compile(
            "\\b(?:one|other|affected|either|single|operated|treated)\\s++eye\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern OMITTED_EYE_NOUN = Pattern.compile(
            "\\b(?:in|into|to)\\s++(?:the\\s++)?(right|left|[rl]t?\\.?)\\b(?=\\s|[,;.]|$)", Pattern.CASE_INSENSITIVE);

    private static final String BOTH_EYES = "(?:both\\s++eyes\\b|o\\.?u\\b\\.?)";
    private static final String PER_EYE_SITE = "(?:(?:each|per)\\s++eye\\b|" + BOTH_EYES + ")";
    private static final Pattern PER_EYE = Pattern.compile("\\b" + PER_EYE_SITE, Pattern.CASE_INSENSITIVE);
    private static final String DROP_COUNT =
            "(?:[\\d./-]++|one|two|three|four|five|six|seven|eight|nine|ten)\\s*+(?:drops?|gtts?)\\b";
    private static final String DROP_TOTAL_PREFIX = "(?:a\\s++)?total(?:\\s++of)?\\s++";
    private static final Pattern SUPPLY_LABEL = Pattern.compile(
            "(?:\\b" + SUPPLY + "|#)\\h*+(?:" + DROP_TOTAL_PREFIX + ")?$", Pattern.CASE_INSENSITIVE);
    static final Pattern LEADING_DROP_TOTAL = Pattern.compile(
            DROP_TOTAL_PREFIX + "(?=" + DROP_COUNT + ")", Pattern.CASE_INSENSITIVE);

    private static final String ALLOCATION_SEPARATOR = "[\\s,(:;\\u2013\\u2014-]*+";
    private static final String SHARED_DOSE = "(?:in\\s++)?total"
            + "|(?:(?:to\\s++be\\s++)?(?:split|divided)(?:\\s++(?:evenly|equally))?\\s++)?(?:between|across)"
            + "|(?:split|divided)\\s++(?:(?:evenly|equally)\\s++)?(?:into|to|for)\\s++" + BOTH_EYES
            + "|(?:(?:in|into|for|to)\\s++)?" + BOTH_EYES + ALLOCATION_SEPARATOR + "(?:(?:in\\s++)?total|combined)";
    private static final Pattern TOTAL_DROPS = Pattern.compile("(?<![\\w./-])(?:" + DROP_COUNT
            + ALLOCATION_SEPARATOR + "(?:" + SHARED_DOSE + ")\\b"
            + "|total(?:\\s++of)?\\s++" + DROP_COUNT + ")", Pattern.CASE_INSENSITIVE);

    private static final String ALLOCATION_WORDS = "(?:(?:split|divided)(?:\\s++(?:evenly|equally))?"
            + "(?:\\s++(?:as|into|between\\s++(?:the\\s++)?eyes))?|giving|with|as)\\b";
    private static final Pattern ALLOCATED_DROPS = Pattern.compile(
            "(?<![\\w./-])(?:" + DROP_TOTAL_PREFIX + ")?(" + COUNT + ")\\s*+(?:drops?|gtts?)\\b(?:\\s++(?:in\\s++)?total)?"
                    + ALLOCATION_SEPARATOR + "(?:" + ALLOCATION_WORDS + ALLOCATION_SEPARATOR + ")?"
                    + "(" + COUNT + ")\\b(?:\\s++(?:drops?|gtts?))?(?:\\s++(?:in|into|to|for))?\\s++" + PER_EYE_SITE,
            Pattern.CASE_INSENSITIVE);
    // Groups: 1 a leading "total of", 2 the count, 3 a trailing "total", 4 a per-eye site.
    private static final Pattern LATER_DROP_COUNT = Pattern.compile(
            "(?<![\\w./-])(" + DROP_TOTAL_PREFIX + ")?(" + COUNT + ")\\s*+(?:drops?|gtts?)\\b"
                    + "(\\s++(?:in\\s++)?total\\b)?(?:(?:\\s++(?:in|into|to|for))?\\s++(" + PER_EYE_SITE + "))?",
            Pattern.CASE_INSENSITIVE);
    // The "total" that closes one drop count ("2 drops total, 3 drops") does not label the next one.
    private static final Pattern TRAILING_DROP_TOTAL = Pattern.compile(
            "(?:drops?|gtts?)\\s++(?:in\\s++)?total" + ALLOCATION_SEPARATOR + "$", Pattern.CASE_INSENSITIVE);
    private static final int TRAILING_DROP_TOTAL_WINDOW = 48;
    private static final Pattern PER_EYE_WITH_TOTAL = Pattern.compile(
            "(?<![\\w./-])(" + COUNT + ")\\s*+(?:drops?|gtts?)\\b(?:\\s++(?:in|into|to|for))?\\s++"
                    + PER_EYE_SITE + ALLOCATION_SEPARATOR + "(?:" + DROP_TOTAL_PREFIX + "(" + COUNT + ")\\s*+(?:drops?|gtts?)\\b"
                    + "|(" + COUNT + ")\\s*+(?:drops?|gtts?)\\s++(?:in\\s++)?total\\b)", Pattern.CASE_INSENSITIVE);

    private static final Pattern EXCLUDED_EYE_CODE = Pattern.compile(
            "\\bdo\\s++not\\s++(?:use|instill|apply)\\s++(?:in|into|to)\\s++(?:the\\s++)?o\\.?[dsu]\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXCLUDED_EYE = Pattern.compile(
            "\\bdo\\s++not\\s++(?:use|instill|apply)\\s++(?:in|into|to)\\s++(?:the\\s++)?(right|left)\\s++eye[.\\s]*+$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern COURSE_DROP_COUNT = Pattern.compile(
            "\\bx?[0-9]++\\s*+(?:days?|weeks?|months?|mo|[dwm]|/\\s*+(?:7|52|12))\\s*+"
                    + "(\\(\\s*+(?:" + DROP_TOTAL_PREFIX + ")?([0-9]++)\\s*+(?:drops?|gtts?)\\b"
                    + "(?:\\s++(?:in\\s++)?total)?\\s*+\\))[.\\s]*+$", Pattern.CASE_INSENSITIVE);

    private static final Pattern EYE_SITE_MENTION = Pattern.compile(
            "\\b(?:right|left|rt|lt|re|le|[rl]|(?:both|each|per)\\s++eyes?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAIRED_SIDES = Pattern.compile(
            "\\b(?:right|left)(?:\\s++eyes?)?\\s*+(?:and\\b|[&/])\\s*+(?:the\\s++)?(?:right|left)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAMED_EYE_DOSE = Pattern.compile(
            "(?:instill\\s++)?(" + COUNT + ")(?:\\s*+(drops?|gtts?))?\\s++(?:(?:in|into|to|for)\\s++)?"
                    + "(?:the\\s++)?(right|left)\\b(?:\\s++(eye)\\b)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern EYE_AMOUNT = Pattern.compile(
            "(?<![\\w./-])" + COUNT + "\\s*+(?:drops?|gtts?|(?:(?:in|into|to|for)\\s++)?"
                    + "(?:the\\s++)?(?:right|left|other|rt|lt|re|le|[rl]|o\\.?[dsu]|(?:each|per)\\s++eye))\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern EYE_DOSE_JOIN = Pattern.compile("\\s*+(?:and\\b|,|&)\\s*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern DROP_UNIT = Pattern.compile("(?<![a-z])(?:drops?|gtts?)\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern NON_EYE_PAIR = Pattern.compile("\\b(?:per|each)\\s++(?:ear|nostril)\\b", Pattern.CASE_INSENSITIVE);

    private final SigClauseSplitter splitter;

    /**
     * Creates an ophthalmic resolver backed by {@code splitter}.
     *
     * @param splitter SigClauseSplitter clause splitter for isolating dosing steps
     */
    public EyeSiteResolver(SigClauseSplitter splitter) {
        this.splitter = splitter == null ? SigClauseSplitter.DEFAULT : splitter;
    }

    /**
     * Returns {@code true} when either {@code drugForm} or any dosing step in {@code instructions}
     * identifies an ophthalmic direction. Eye wording ({@code eye}, {@code drops}, {@code instill})
     * decides in any capitalization and on any product. An {@code OU}, {@code OS}, {@code O.U.} or
     * {@code O.S.} abbreviation with no eye wording decides only when it is written in capitals and
     * {@code drugForm} is blank ({@code null}, empty or whitespace): on a named product that is not
     * an eye product, and in lower case, {@code ou} is French "or" and {@code os} is "mouth" (the
     * base parser never counted the abbreviation alone as an eye direction).
     *
     * @param instructions String administration text
     * @param drugForm     String product dosage form, possibly {@code null}
     * @return boolean {@code true} when ophthalmic rules apply
     */
    public boolean isEyeDirection(String instructions, String drugForm) {
        if (drugForm != null && EYE_DIRECTION.matcher(drugForm).find()) {
            return true;
        }
        if (instructions == null || instructions.isEmpty()) {
            return false;
        }
        boolean abbreviationDecides = drugForm == null || drugForm.isBlank();
        if (!EYE_DIRECTION.matcher(instructions).find()
                && !(abbreviationDecides && hasCapitalEyeAbbreviation(instructions))) {
            return false;
        }
        for (String step : splitter.splitTaperSteps(instructions)) {
            String dosing = splitter.dosingClause(step);
            if (EYE_DIRECTION.matcher(dosing).find()
                    || (abbreviationDecides && hasCapitalEyeAbbreviation(dosing))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Rewrites every French numeric alternative ({@code 1 ou 2 comprimes}) in {@code instructions}
     * as {@code or} before any site is resolved, so an oral direction is never read as the
     * both-eyes site {@code OU}. A lowercase {@code ou} between two amounts is always the
     * alternative. {@code OU} in any other capitalization is the alternative only when neither
     * {@code drugForm} nor the wording of {@code instructions} is ophthalmic, and the second amount
     * is not an administration count ({@code 1 OU 2 times daily} keeps its eye site).
     *
     * @param instructions String administration text, possibly {@code null}
     * @param drugForm     String product dosage form, possibly {@code null}
     * @return String text of the same length with the alternatives written as {@code or}
     */
    public String resolveNumericAlternatives(String instructions, String drugForm) {
        if (instructions == null || instructions.isEmpty()) {
            return instructions;
        }
        boolean ophthalmic = (drugForm != null && EYE_DIRECTION.matcher(drugForm).find())
                || EYE_DIRECTION.matcher(instructions).find();
        return frenchAlternativesAsOr(instructions, !ophthalmic);
    }

    /**
     * Returns {@code true} when {@code route} is an ophthalmic site ({@code OD}, {@code OS},
     * {@code OU}, dotted forms, or {@code "each eye"}).
     *
     * @param route String route string
     * @return boolean {@code true} for ophthalmic site routes
     */
    public boolean isEyeSite(String route) {
        if (route == null || route.isEmpty()) {
            return false;
        }
        return "each eye".equals(route)
                || OD_ABBREVIATION.matcher(route).matches()
                || OTHER_EYE_ABBREVIATION.matcher(route).matches();
    }

    /**
     * Extracts the route token from route-normalized text (excluding ambiguous {@code OD}, which
     * {@link ScheduleParser} resolves).
     *
     * @param routeText String route-normalized dosing text
     * @return String parsed route or {@code ""}
     */
    public String readRoute(String routeText) {
        Matcher endCandidate = ROUTE_END_PATTERN.matcher(routeText);
        if (endCandidate.find() && !OD_ABBREVIATION.matcher(endCandidate.group(1)).matches()) {
            return endCandidate.group(1);
        }
        Matcher spaceCandidate = ROUTE_SPACE_PATTERN.matcher(routeText);
        while (spaceCandidate.find()) {
            if (!OD_ABBREVIATION.matcher(spaceCandidate.group(1)).matches()) {
                return spaceCandidate.group(1);
            }
        }
        String written = writtenEyeSite(routeText);
        if (!written.isEmpty()) {
            return written;
        }
        Matcher site = OTHER_EYE_ABBREVIATION.matcher(routeText);
        if (!site.find()) {
            return "";
        }
        String route = site.group();
        return site.find() ? "" : route;
    }

    /**
     * Maps written eye site wording ({@code right eye}, {@code left eye}, {@code both eyes},
     * {@code each eye}) to {@code OD}, {@code OS}, or {@code OU}.
     *
     * @param text String text to inspect
     * @return String {@code "OD"}, {@code "OS"}, {@code "OU"}, or {@code ""}
     */
    public String writtenEyeSite(String text) {
        Matcher site = WRITTEN_EYE.matcher(text);
        if (!site.find()) {
            return "";
        }
        return switch (Character.toLowerCase(site.group(1).charAt(0))) {
            case 'r' -> "OD";
            case 'l' -> "OS";
            default -> "OU";
        };
    }

    /**
     * Returns {@code true} when multiple incompatible eye site abbreviations appear in {@code routeText}.
     *
     * @param routeText String route-normalized text
     * @param pair      EyePair already-analyzed separate-eye pair state
     * @return boolean {@code true} when conflicting eye sites exist
     */
    public boolean conflictingEyeSites(String routeText, EyePair pair) {
        String site = pair == EyePair.EQUAL ? "OU" : writtenEyeSite(routeText);
        Matcher abbreviations = OTHER_EYE_ABBREVIATION.matcher(routeText);
        while (abbreviations.find()) {
            String code = abbreviations.group().replace(".", "").toUpperCase(Locale.ROOT);
            if (!site.isEmpty() && !site.equals(code)) {
                return true;
            }
            site = code;
        }
        return false;
    }

    /**
     * Isolates one ophthalmic dosing step, setting aside an opposite-eye warning and capturing
     * any trailing parenthesized course drop total for validation.
     *
     * @param instructions String administration text
     * @return EyeDoseClause cleaned ophthalmic clause and optional course drop count
     */
    public EyeDoseClause eyeDoseClause(String instructions) {
        Matcher nextStep = TAPER_SEPARATOR.matcher(instructions);
        String dosing = splitter.dosingClause(nextStep.find() ? instructions.substring(0, nextStep.start()) : instructions);
        dosing = stripEndSeparators(dosing);
        Matcher warning = EXCLUDED_EYE.matcher(dosing);
        if (warning.find()) {
            String dose = dosing.substring(0, warning.start()).stripTrailing();
            if (treatsOppositeEye(dose, warning.group(1))) {
                dosing = dose;
            }
        }
        Matcher course = COURSE_DROP_COUNT.matcher(dosing);
        return course.find()
                ? new EyeDoseClause(dosing.substring(0, course.start(1)), course.group(2))
                : new EyeDoseClause(dosing, null);
    }

    /**
     * Analyzes whether {@code dosing} states two separate eye doses that can be combined as
     * equal bilateral doses ({@link EyePair#EQUAL}) or conflict ({@link EyePair#UNSUPPORTED}).
     *
     * @param dosing String ophthalmic dosing clause
     * @return EyePair separate-eye dose classification
     */
    public EyePair separateEyeDoses(String dosing) {
        if (EXCLUDED_EYE.matcher(dosing).find() || EXCLUDED_EYE_CODE.matcher(dosing).find()) {
            return EyePair.UNSUPPORTED;
        }
        Matcher amounts = EYE_AMOUNT.matcher(dosing);
        if (!amounts.find() || !amounts.find()) {
            return multipleEyeSites(dosing) ? EyePair.UNSUPPORTED : EyePair.NONE;
        }
        Matcher sites = EYE_SITE_MENTION.matcher(dosing);
        if (!sites.find() || !sites.find()) {
            return PER_EYE.matcher(dosing).find() ? EyePair.NONE : EyePair.UNSUPPORTED;
        }
        String direction = dosing.stripLeading();
        Matcher dose = NAMED_EYE_DOSE.matcher(direction);
        if (!dose.lookingAt() || dose.group(2) == null) {
            return EyePair.UNSUPPORTED;
        }
        String first = dose.group(1);
        String side = dose.group(3);
        boolean firstNamesEye = dose.group(4) != null;
        Matcher join = EYE_DOSE_JOIN.matcher(direction).region(dose.end(), direction.length());
        if (!join.lookingAt() || !dose.region(join.end(), direction.length()).lookingAt()) {
            return EyePair.UNSUPPORTED;
        }
        if (side.equalsIgnoreCase(dose.group(3)) || sites.find() || DROP_UNIT.matcher(direction).find(dose.end())) {
            return EyePair.UNSUPPORTED;
        }
        if (dose.group(4) == null && (!firstNamesEye
                || !EXPLICIT_FREQUENCY.matcher(direction.substring(dose.end()).stripLeading()).lookingAt())) {
            return EyePair.UNSUPPORTED;
        }
        ExactAmount firstDose = ExactAmount.parse(convertWordToNumerical(first));
        ExactAmount other = ExactAmount.parse(convertWordToNumerical(dose.group(1)));
        return firstDose.compareValueTo(other) == 0 ? EyePair.EQUAL : EyePair.UNSUPPORTED;
    }

    /**
     * Returns the number of administration sites to multiply by: {@code 2} for a per-eye bilateral
     * dose, {@code 1} for unilateral or allocated-total doses, or {@code 0} when amounts conflict
     * or a non-eye pair ({@code each ear}, {@code each nostril}) is written.
     *
     * @param directions String administration directions
     * @param eyeContext boolean {@code true} when ophthalmic rules apply
     * @return int {@code 0}, {@code 1}, or {@code 2}
     */
    public int dispensingSites(String directions, boolean eyeContext) {
        if (directions == null) {
            return 1;
        }
        String dosing = eyeDoseClause(directions).text();
        if (NON_EYE_PAIR.matcher(dosing).find()) {
            return 0;
        }
        if (!eyeContext) {
            return 1;
        }
        EyePair pair = separateEyeDoses(dosing);
        if (pair == EyePair.EQUAL) {
            return 2;
        }
        if (pair == EyePair.UNSUPPORTED) {
            return 0;
        }
        Matcher perEye = PER_EYE.matcher(dosing);
        if (!perEye.find()) {
            return 1;
        }
        Matcher allocation = ALLOCATED_DROPS.matcher(dosing).region(0, perEye.end());
        if (allocation.find() && !DoseParser.isLabelledNotADose(dosing, allocation.start())) {
            return consistentDropCounts(allocation.group(1), allocation.group(2))
                    && !hasOtherDropCountAfter(dosing, allocation.end(), allocation.group(1), allocation.group(2))
                    ? 1 : 0;
        }
        Matcher breakdown = PER_EYE_WITH_TOTAL.matcher(dosing);
        if (breakdown.find() && !DoseParser.isLabelledNotADose(dosing, breakdown.start())) {
            String total = Objects.requireNonNullElse(breakdown.group(2), breakdown.group(3));
            return consistentDropCounts(total, breakdown.group(1))
                    && !hasOtherDropCountAfter(dosing, breakdown.end(), total, breakdown.group(1)) ? 2 : 0;
        }
        Matcher amounts = EYE_AMOUNT.matcher(dosing);
        if (amounts.find() && amounts.find() && !SUPPLY_LABEL.matcher(dosing).region(0, amounts.start()).find()) {
            return 0;
        }
        Matcher total = TOTAL_DROPS.matcher(dosing);
        while (total.find()) {
            if (!DoseParser.isLabelledNotADose(dosing, total.start())) {
                return 1;
            }
        }
        return 2;
    }

    /**
     * Propagates the preceding taper step's method and route/eye site to a follow-on segment when
     * that segment omits them, returning {@code null} when an eye-site taper introduces an
     * unspecified eye ({@code one eye}) or ambiguous shortened side.
     *
     * @param segment String taper step text
     * @param method  String method from the first step
     * @param route   String route or {@code "each eye"} from the previous step
     * @return String context-enriched step text, or {@code null} when inheritance is unsafe
     */
    public String inheritTaperContext(String segment, String method, String route) {
        boolean eyeSite = isEyeSite(route);
        String dosing = eyeSite ? splitter.dosingClause(segment) : segment;
        if (namesRoute(dosing)) {
            return segment;
        }
        if (eyeSite) {
            if (UNSPECIFIED_EYE.matcher(dosing).find()) {
                return null;
            }
            Matcher side = OMITTED_EYE_NOUN.matcher(dosing);
            if (side.find()) {
                String rest = dosing.substring(side.end()).stripLeading();
                if (!rest.isEmpty() && ",.;".indexOf(rest.charAt(0)) < 0
                        && !EXPLICIT_FREQUENCY.matcher(rest).lookingAt()
                        && !COURSE.matcher(rest).lookingAt()
                        && !rest.toLowerCase(Locale.ROOT).startsWith("for ")) {
                    return null;
                }
                return segment.substring(0, side.end()) + " eye" + segment.substring(side.end());
            }
        }
        boolean hasMethod = matchesAny(METHOD_PATTERNS, dosing);
        if (hasMethod && !(eyeSite && INSTILL_METHOD.matcher(dosing).find())) {
            return segment;
        }
        String text = hasMethod || method.isEmpty() ? dosing : method + " " + dosing;
        Matcher frequency = EXPLICIT_FREQUENCY.matcher(text.replace('(', ' ').replace(')', ' '));
        int site = eyeSite && frequency.find() ? frequency.end() : text.length();
        if (!route.isEmpty()) {
            text = text.substring(0, site) + " " + route + text.substring(site);
        }
        return text + segment.substring(dosing.length());
    }

    /**
     * Returns {@code true} when {@code instructions} explicitly states a route token or route word.
     *
     * @param instructions String step text
     * @return boolean {@code true} if a route is named
     */
    public boolean namesRoute(String instructions) {
        return ROUTE_END_PATTERN.matcher(instructions).find()
                || ROUTE_SPACE_PATTERN.matcher(instructions).find()
                || WRITTEN_EYE.matcher(instructions).find()
                || OD_ABBREVIATION.matcher(instructions).find()
                || OTHER_EYE_ABBREVIATION.matcher(instructions).find()
                || hasNonOralWord(instructions)
                || ORAL_CONTEXT.matcher(instructions).find()
                || hasTopicalWording(instructions)
                || wordsOf(instructions).stream().anyMatch(OTHER_ROUTE_WORDS::contains);
    }

    private static boolean hasCapitalEyeAbbreviation(String text) {
        if (!CAPITAL_EYE_ABBREVIATION.matcher(text).find()) {
            return false;
        }
        // "1 OU 2 tabs" alone is the French alternative, never the evidence that makes a direction ophthalmic.
        String cleaned = frenchAlternativesAsOr(PER_OS_ROUTE.matcher(text).replaceAll(" "), true);
        return CAPITAL_EYE_ABBREVIATION.matcher(cleaned).find();
    }

    private boolean treatsOppositeEye(String dose, String excluded) {
        Matcher sites = EYE_SITE_MENTION.matcher(dose);
        if (sites.find() && sites.find()) {
            return false;
        }
        String route = readRoute(dose);
        if (route.isEmpty() && OD_ABBREVIATION.matcher(dose).find()) {
            route = "OD";
        }
        return ("left".equals(lowerCase(excluded)) ? "OD" : "OS").equals(route);
    }

    private static boolean multipleEyeSites(String dosing) {
        if (PAIRED_SIDES.matcher(dosing).find()) {
            return true;
        }
        Matcher written = WRITTEN_EYE.matcher(dosing);
        if (written.find() && written.find()) {
            return true;
        }
        Matcher frequency = EXPLICIT_FREQUENCY.matcher(dosing);
        Matcher sites = EYE_SITE_MENTION.matcher(dosing);
        if (frequency.find()) {
            sites.region(0, frequency.start());
        }
        return sites.find() && sites.find();
    }

    /**
     * Returns {@code true} when the step states another drop count after an allocation that
     * contradicts it ({@code 2 drops total, 1 drop each eye, 3 drops total}). A later count written
     * as a total must equal the allocated total, and one written for each eye must equal the per-eye
     * amount, so {@code 2 drops total, 1 drop each eye, 1 drop total} is a conflict although
     * {@code 1} is the per-eye amount. A count that says neither may restate either amount, and a
     * labelled supply or ceiling ({@code max 6 drops}) is not a dose.
     *
     * @param dosing      String dosing clause
     * @param from        int offset where the allocation ends
     * @param totalText   String allocated total for both eyes
     * @param perEyeText  String amount for each eye
     * @return boolean {@code true} when a later drop count contradicts the allocation
     */
    private static boolean hasOtherDropCountAfter(String dosing, int from, String totalText, String perEyeText) {
        ExactAmount total = ExactAmount.parse(convertWordToNumerical(totalText));
        ExactAmount perEye = ExactAmount.parse(convertWordToNumerical(perEyeText));
        Matcher later = LATER_DROP_COUNT.matcher(dosing).region(from, dosing.length());
        while (later.find()) {
            ExactAmount amount = ExactAmount.parse(convertWordToNumerical(later.group(2)));
            boolean writtenAsTotal = later.group(1) != null || later.group(3) != null;
            // "2 drops total in both eyes" is still a total.
            boolean writtenPerEye = !writtenAsTotal && later.group(4) != null;
            boolean restatesTotal = !writtenPerEye && amount.compareValueTo(total) == 0;
            boolean restatesPerEye = !writtenAsTotal && amount.compareValueTo(perEye) == 0;
            if (!restatesTotal && !restatesPerEye && !isLabelledSupply(dosing, later.start())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLabelledSupply(String dosing, int amountStart) {
        return DoseParser.isLabelledNotADose(dosing, amountStart)
                && !TRAILING_DROP_TOTAL.matcher(dosing)
                        .region(Math.max(0, amountStart - TRAILING_DROP_TOTAL_WINDOW), amountStart).find();
    }

    private static boolean consistentDropCounts(String total, String each) {
        ExactAmount dose = ExactAmount.parse(convertWordToNumerical(total));
        ExactAmount perEye = ExactAmount.parse(convertWordToNumerical(each));
        return dose.compareValueTo(perEye.times(2)) == 0;
    }

    private static String stripEndSeparators(String text) {
        int end = text.length();
        while (end > 0) {
            char ch = text.charAt(end - 1);
            if (ch == ' ' || ch == ',' || ch == ';' || ch == '\t' || ch == '\r' || ch == '\n') {
                end--;
            } else {
                break;
            }
        }
        return text.substring(0, end);
    }
}
