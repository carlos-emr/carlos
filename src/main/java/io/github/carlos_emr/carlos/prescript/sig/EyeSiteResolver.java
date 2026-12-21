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
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigScan.*;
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
    public static final EyeSiteResolver DEFAULT = new EyeSiteResolver(RouteResolver.DEFAULT);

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
     * @param spans       List&lt;TextSpan&gt; where the drop counts the eye reading reads are written: the
     *                    trailing course drop count, two equal per-eye doses, and a drop total or its
     *                    allocation between the eyes; offsets in the dosing clause the clause was read from
     * @since 2026-12-15
     */
    public record EyeDoseClause(String text, String courseCount, List<TextSpan> spans) {

        /** Copies {@code spans}. */
        public EyeDoseClause {
            spans = List.copyOf(spans);
        }
    }

    private static final Pattern EYE_DIRECTION =
            Pattern.compile("\\b(?:eyes?|ophthalmic|ocular|drops?|gtts?|instill)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSPECIFIED_EYE = Pattern.compile(
            "\\b(?:one|other|affected|either|single|operated|treated)\\s++eye\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern OMITTED_EYE_NOUN = Pattern.compile(
            "\\b(?:in|into|to)\\s++(?:the\\s++)?(right|left|[rl]t?\\.?)\\b(?=\\s|[,;.]|$)", Pattern.CASE_INSENSITIVE);

    private static final String BOTH_EYES = "(?:both\\s++eyes\\b|o\\.?u\\b\\.?)";
    private static final String PER_EYE_SITE = "(?:(?:each|per)\\s++eye\\b|" + BOTH_EYES + ")";
    private static final Pattern PER_EYE = Pattern.compile("\\b" + PER_EYE_SITE, Pattern.CASE_INSENSITIVE);
    private static final Pattern SUPPLY_LABEL = Pattern.compile(
            "(?:\\b" + SUPPLY + "|#)\\h*+(?:" + DROP_TOTAL_PREFIX + ")?$", Pattern.CASE_INSENSITIVE);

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

    private final RouteResolver routeResolver;

    /**
     * Creates an ophthalmic resolver backed by {@code routeResolver}. The resolver splits no text:
     * the steps and dosing clauses it reads come from the {@link SigDocument} of the parse.
     *
     * @param routeResolver RouteResolver written-route resolver
     * @throws NullPointerException when {@code routeResolver} is {@code null}
     */
    public EyeSiteResolver(RouteResolver routeResolver) {
        this.routeResolver = Objects.requireNonNull(routeResolver, "routeResolver");
    }

    /**
     * Returns {@code true} when {@code drugForm} names an eye product ({@code OPHTHALMIC SOLUTION},
     * {@code EYE DROPS}).
     *
     * @param drugForm String product dosage form, possibly {@code null}
     * @return boolean {@code true} for an eye product
     */
    public boolean isEyeProduct(String drugForm) {
        return drugForm != null && EYE_DIRECTION.matcher(drugForm).find();
    }

    /**
     * Returns {@code true} when {@code text} has eye wording ({@code eye}, {@code ophthalmic},
     * {@code ocular}, {@code drops}, {@code gtts}, {@code instill}) in any capitalization.
     *
     * @param text String directions
     * @return boolean {@code true} when eye wording is written
     */
    public boolean hasEyeWording(String text) {
        return EYE_DIRECTION.matcher(text).find();
    }

    /**
     * Returns {@code true} when either {@code drugForm} or the dosing clause of any step of the
     * administration text {@code whole} identifies an ophthalmic direction. Eye wording
     * ({@code eye}, {@code drops}, {@code instill}) decides in any capitalization and on any
     * product. An eye site with no eye wording ({@link SigStep#eyeSites()}: the lexer has read the
     * two letters as a site, not the French "or" of {@code 1 OU 2 tabs}) decides only when it is
     * written in capitals ({@code OU}, {@code O.S.}) and {@code drugForm} is blank ({@code null},
     * empty or whitespace): the base parser never counted the abbreviation alone as an eye direction.
     * That capital site is asked with the oral route wording set aside, as the base parser asked it:
     * a capital {@code OU} it leaves between two amounts ({@code 1 OU per os 2 BID}) does not decide.
     *
     * <p>The whole text is asked first: a step's dosing clause decides only when the whole text has
     * eye wording or, where it decides, a capital eye site.
     *
     * @param whole    SigStep the administration text as written, read as one step
     * @param steps    List&lt;SigStep&gt; the taper steps of {@code whole}
     * @param drugForm String product dosage form, possibly {@code null}
     * @return boolean {@code true} when ophthalmic rules apply
     */
    public boolean isEyeDirection(SigStep whole, List<SigStep> steps, String drugForm) {
        if (isEyeProduct(drugForm)) {
            return true;
        }
        String instructions = whole.text();
        if (instructions.isEmpty()) {
            return false;
        }
        boolean siteDecides = drugForm == null || drugForm.isBlank();
        if (!hasEyeWording(instructions) && !(siteDecides && hasCapitalSite(whole, instructions))) {
            return false;
        }
        for (SigStep step : steps) {
            String dosing = step.dosing();
            if (hasEyeWording(dosing) || (siteDecides && hasCapitalSite(step, dosing))) {
                return true;
            }
        }
        return false;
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
     * Returns {@code true} when {@code routeText} names two different eyes: two different eye sites,
     * or an eye site that differs from the written eye wording ({@code right eye}) or from an equal
     * pair of separate-eye doses.
     *
     * @param routeText String route-normalized text
     * @param pair      EyePair already-analyzed separate-eye pair state
     * @param eyeSites  List&lt;SigToken&gt; the {@link SigToken.Kind#EYE_SITE} tokens of {@code routeText}
     * @return boolean {@code true} when conflicting eye sites exist
     */
    public boolean conflictingEyeSites(String routeText, EyePair pair, List<SigToken> eyeSites) {
        String site = pair == EyePair.EQUAL ? "OU" : routeResolver.writtenEyeSite(routeText);
        for (SigToken written : eyeSites) {
            String code = written.normalized();
            if (!site.isEmpty() && !site.equals(code)) {
                return true;
            }
            site = code;
        }
        return false;
    }

    /**
     * Isolates one ophthalmic dosing step from the dosing clause of a text's first taper segment,
     * setting aside an opposite-eye warning and capturing any trailing parenthesized course drop
     * total for validation. {@code SigParser} reads it once per step ({@link SigStep#eyeDose()}).
     *
     * @param firstStepDosing String the dosing clause of the first taper segment of the text
     * @param eyeSites        List&lt;SigToken&gt; the {@link SigToken.Kind#EYE_SITE} tokens of the text,
     *                        whose spans index {@code firstStepDosing}
     * @return EyeDoseClause cleaned ophthalmic clause and optional course drop count
     */
    public EyeDoseClause eyeDoseClause(String firstStepDosing, List<SigToken> eyeSites) {
        String dosing = stripEndSeparators(firstStepDosing);
        Matcher warning = EXCLUDED_EYE.matcher(dosing);
        if (warning.find()) {
            String dose = dosing.substring(0, warning.start()).stripTrailing();
            if (treatsOppositeEye(dose, warning.group(1), SigToken.standingIn(eyeSites, dose))) {
                dosing = dose;
            }
        }
        Matcher course = COURSE_DROP_COUNT.matcher(dosing);
        if (!course.find()) {
            return new EyeDoseClause(dosing, null, dropCountSpans(dosing));
        }
        String text = dosing.substring(0, course.start(1));
        List<TextSpan> spans = new ArrayList<>(dropCountSpans(text));
        spans.add(new TextSpan(course.start(1), course.end(1)));
        return new EyeDoseClause(text, course.group(2), spans);
    }

    /**
     * Where the drop counts {@link #dispensingSites} reads in {@code dosing} are written: two equal
     * per-eye doses ({@code 1 drop right eye and 1 drop left eye}), a total allocated between the eyes
     * or broken down per eye, the drop counts written after either that are checked against it, and
     * a drop total. Each is read only to count sites, so its span is
     * reported whichever answer the count gives.
     */
    private List<TextSpan> dropCountSpans(String dosing) {
        List<TextSpan> spans = new ArrayList<>();
        if (separateEyeDoses(dosing) == EyePair.EQUAL) {
            Matcher amounts = EYE_AMOUNT.matcher(dosing);
            while (amounts.find()) {
                spans.add(new TextSpan(amounts.start(), amounts.end()));
            }
        }
        int laterFrom = -1;
        for (Pattern counted : List.of(ALLOCATED_DROPS, PER_EYE_WITH_TOTAL, TOTAL_DROPS)) {
            Matcher found = counted.matcher(dosing);
            while (found.find()) {
                spans.add(new TextSpan(found.start(), found.end()));
                if (counted != TOTAL_DROPS && laterFrom < 0) {
                    laterFrom = found.end();
                }
            }
        }
        if (laterFrom >= 0) {
            // The drop counts written after an allocation or a per-eye breakdown are each read to
            // check they restate it (hasOtherDropCountAfter): "4 drops total, 2 drops each eye,
            // 2 drops OU".
            Matcher later = LATER_DROP_COUNT.matcher(dosing).region(laterFrom, dosing.length());
            while (later.find()) {
                spans.add(new TextSpan(later.start(), later.end()));
            }
        }
        return List.copyOf(spans);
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
     * @param eyeDose    EyeDoseClause the eye-dose clause of the step ({@link SigStep#eyeDose()})
     * @param eyeContext boolean {@code true} when ophthalmic rules apply
     * @return int {@code 0}, {@code 1}, or {@code 2}
     */
    public int dispensingSites(EyeDoseClause eyeDose, boolean eyeContext) {
        String dosing = eyeDose.text();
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
     * @param segment       String the taper step's text, its surrounding blanks and trailing commas set aside
     * @param segmentDosing String the dosing clause of {@code segment}
     * @param eyeSites      List&lt;SigToken&gt; the lexer's eye sites of {@code segment}, their spans indexing it
     * @param method        String method from the first step
     * @param route         String route or {@code "each eye"} from the previous step
     * @return String context-enriched step text, or {@code null} when inheritance is unsafe
     */
    public String inheritTaperContext(String segment, String segmentDosing, List<SigToken> eyeSites,
            String method, String route) {
        boolean eyeSite = isEyeSite(route);
        String dosing = eyeSite ? segmentDosing : segment;
        if (routeResolver.namesRoute(dosing, SigToken.standingIn(eyeSites, dosing))) {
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
        boolean hasMethod = hasMethodWord(dosing);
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
     * Whether {@code text}, a clause of {@code step}, has an eye site written in capitals that
     * decides a blank form's eye context, as the base parser asked it: a capital site stands in the
     * text as written, and one still stands once the oral route wording ({@code per os},
     * {@code p.o.}) is set aside and every {@code OU} between two amounts is read as the French
     * "or", whatever else the direction says. So a capital {@code OU} that is between two amounts
     * without the wording does not decide: {@code 1 OU per os 2 BID}, or {@code 1 OU 2 tabs} in a
     * step's dosing clause when eye wording elsewhere in the administration text kept the lexer from
     * reading "or". It stays an eye site for every other reading. Only this decision sets the
     * wording aside.
     */
    private static boolean hasCapitalSite(SigStep step, String text) {
        List<SigToken> written = step.eyeSitesIn(text);
        if (written.stream().noneMatch(EyeSiteResolver::isCapital)) {
            return false;
        }
        String withoutOralRoute = blankedOralRoute(text);
        List<SigToken> sites = withoutOralRoute.equals(text) ? written : step.eyeSitesIn(withoutOralRoute);
        for (SigToken site : sites) {
            if (isCapital(site)
                    && !(site.text().equals("OU") && SigLexer.isFrenchOrInRouteText(withoutOralRoute, site, false))) {
                return true;
            }
        }
        return false;
    }

    /** Whether {@code site} is written in capitals ({@code OU}, {@code O.S.}), not {@code Ou} or {@code o.s.}. */
    private static boolean isCapital(SigToken site) {
        return site.text().equals(site.text().toUpperCase(Locale.ROOT));
    }

    /** {@code text} with each oral route wording written as spaces of its length, so offsets are kept. */
    private static String blankedOralRoute(String text) {
        Matcher oral = PER_OS_ROUTE.matcher(text);
        if (!oral.find()) {
            return text;
        }
        StringBuilder blanked = new StringBuilder(text);
        do {
            for (int i = oral.start(); i < oral.end(); i++) {
                blanked.setCharAt(i, ' ');
            }
        } while (oral.find());
        return blanked.toString();
    }

    private boolean treatsOppositeEye(String dose, String excluded, List<SigToken> eyeSites) {
        Matcher sites = EYE_SITE_MENTION.matcher(dose);
        if (sites.find() && sites.find()) {
            return false;
        }
        String route = routeResolver.resolve(dose, eyeSites);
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
