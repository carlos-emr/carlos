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
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Link;

import java.util.Set;

/**
 * Rules for the verb of a direction, the route and the place on the body.
 *
 * <p>A number that no rule can use leaves a {@link SigDoubt}, and so does a word that could change the amount: nothing
 * in a dosing clause is passed over in silence.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class PlaceRules {

    /** Verbs that prepare a dose and open one when an amount follows: {@code crush 1 tablet}. */
    private static final Set<String> PREPARING = Set.of("crush", "measure", "drink", "wear",
            "remove", "dissolve", "wash", "mix", "dilute");
    private static final Set<String> PATCH_CHANGE_VERBS = Set.of("change", "changed", "replace", "replaced", "reapply");
    private static final Set<String> ONE_PATCH_VERBS = Set.of("change", "replace", "apply", "use", "wear",
            "place", "put");
    private static final Set<String> ALTERNATING_WORDS = Set.of("alternate", "alternating");
    private static final Set<String> BODY_PART_PREPOSITIONS = Set.of("to", "on", "onto", "over");

    static final Spec WORN_EVERY_DAY_SPEC = PhraseRuleTable.specAny("PlaceRules.wornEveryDay",
            PlaceRules::wornEveryDay);
    static final Spec BETWEEN_TWO_TIMES_SPEC = PhraseRuleTable.specAny("PlaceRules.betweenTwoTimes",
            PlaceRules::betweenTwoTimes);
    static final Spec PATCH_CHANGED_SPEC = PhraseRuleTable.specWords("PlaceRules.patchChanged",
            PlaceRules::patchChanged, PhraseRuleTable.union(PATCH_CHANGE_VERBS, "remove"));
    static final Spec ONE_PATCH_SPEC = PhraseRuleTable.specWords("PlaceRules.onePatch",
            PlaceRules::onePatch, PhraseRuleTable.union(ONE_PATCH_VERBS, "patch"));
    static final Spec METHOD_SPEC = PhraseRuleTable.specWords("PlaceRules.method",
            PlaceRules::method, SigVocabulary.METHODS);
    static final Spec PREPARATION_SPEC = PhraseRuleTable.specWords("PlaceRules.preparation",
            PlaceRules::preparation, PREPARING);
    static final Spec NEXT_STEP_AFTER_SPEC = PhraseRuleTable.specWords("PlaceRules.nextStepAfter",
            PlaceRules::nextStepAfter, "after");
    static final Spec TAKING_TURNS_SPEC = PhraseRuleTable.specAny("PlaceRules.takingTurns", PlaceRules::takingTurns);
    static final Spec ALTERNATING_SITES_SPEC = PhraseRuleTable.specWords("PlaceRules.alternatingSites",
            PlaceRules::alternatingSites, ALTERNATING_WORDS);
    static final Spec RIGHT_EYE_SPEC = PhraseRuleTable.specWords("PlaceRules.rightEye", PlaceRules::rightEye, "od");
    static final Spec PLACE_OF_COMPLAINT_SPEC = PhraseRuleTable.specAny("PlaceRules.placeOfComplaint",
            PlaceRules::placeOfComplaint);
    static final Spec SITE_SPEC = PhraseRuleTable.specAny("PlaceRules.site", PlaceRules::site);
    static final Spec OTHER_SIDE_SPEC = PhraseRuleTable.specWords("PlaceRules.otherSide",
            PlaceRules::otherSide, "left", "right", "l", "r", "lt", "rt");
    static final Spec BODY_PART_SPEC = PhraseRuleTable.specWords("PlaceRules.bodyPart",
            PlaceRules::bodyPart, BODY_PART_PREPOSITIONS);
    static final Spec ROUTE_SPEC = PhraseRuleTable.specAny("PlaceRules.route", PlaceRules::route);

    private static final String[] SITES_OF_DROPS = {"eye", "eyes", "eyelid", "eyelids", "ear",
            "ears", "nose", "nostril",
            "nostrils"};

    private PlaceRules() {
    }

    /** {@code take}, {@code apply}: an amount is expected next. */
    static int method(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean drinking = tokens.is(i, "drink") && !scan.hasStarted() && scan.doses.dose(i + 1) == null;
        boolean unit = tokens.is(i, "spray") && scan.mode() == Mode.DOSING;
        if (!tokens.in(i, SigVocabulary.METHODS) || tokens.is(i, "dose") || drinking || unit) {
            return NOT_MINE;
        }
        int next = tokens.is(i + 1, "up") && tokens.is(i + 2, "to") ? i + 3
                : tokens.is(i + 1, "max", "maximum") && !scan.has(Dose.class) && scan.doses.dose(i + 2) != null
                ? i + 2 : i + 1;
        if (tokens.is(i, "took")) {
            scan.doubt(SigDoubt.UNKNOWN_WORD, i);                                  // a report, not an instruction
        }
        // "gargle with 15 mL"
        next = tokens.in(i, SigVocabulary.TECHNIQUES) && tokens.is(i + 1, "with") && scan.doses.dose(i + 2) != null
                ? i + 2 : next;
        return verb(scan, i, next);
    }

    /**
     * {@code crush 1 tablet}, {@code mix contents of 1 packet}: a verb of preparation with an amount opens the dose.
     */
    static int preparation(SigPhraseScan scan, int i) {
        int dose = scan.tokens.skip(i + 1, "the", "contents", "of");
        boolean opens = scan.isIn(Mode.OPENING, Mode.CONTINUING) && !scan.hasStarted() && scan.tokens.in(i, PREPARING)
                && scan.doses.dose(dose) != null;
        return opens ? verb(scan, i, dose) : NOT_MINE;
    }

    private static int verb(SigPhraseScan scan, int i, int next) {
        scan.expectDoseAt(next);
        return scan.dosing(SigPhrase.Method.of(scan.tokens.at(i)), next);
    }

    /** {@code 1 tab daily, after 1 week 2 tabs daily}: so long for this step, and then the next one. */
    static int nextStepAfter(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        PhraseMatch<Course> length = tokens.is(i, "after") && scan.isScheduled() && !scan.hasLength()
                ? scan.courses.plainLength(i + 1) : null;
        if (length == null) {
            return NOT_MINE;
        }
        int at = tokens.skip(length.next(), ",", "increase", "increased", "change", "decrease", "reduce", "go", "up",
                "down", "take", "to");
        if (!scan.doses.opensDose(at)) {
            return NOT_MINE;
        }
        scan.dropJoint();
        scan.add(length.phrase());
        scan.startNextStep(i);
        return tokens.skip(length.next(), ",");
    }

    /** {@code 1 tab one day, 2 tabs the next}: two doses that take turns. */
    static int takingTurns(SigPhraseScan scan, int i) {
        AlternatingDoseParser.Turns turns = !scan.has(Dose.class) || scan.isAfterThen()
                ? scan.alternatingDoses.turns(i) : null;
        if (turns == null) {
            return NOT_MINE;
        }
        if (turns.route() != null) {
            scan.add(turns.route());
        }
        scan.endThen();
        scan.add(turns.first());
        scan.add(Schedule.everyDays(2));
        scan.join(Link.AND);
        scan.add(turns.second());
        return scan.dosing(Schedule.daysBetween(turns.ordered()), turns.next());
    }

    /** {@code alternating nostrils}. */
    static int alternatingSites(SigPhraseScan scan, int i) {
        if (!scan.tokens.in(i, ALTERNATING_WORDS)) {
            return NOT_MINE;
        }
        PhraseMatch<Site> place = scan.sites.site(i);
        if (place == null && !scan.tokens.is(i + 1, "between")) {
            return NOT_MINE;
        }
        if (place != null) {
            scan.add(place.phrase());
        }
        scan.enter(Mode.REMARK);
        return place == null ? i + 2 : place.next();
    }

    /**
     * {@code OD} as the right eye. In {@code 1 OD x 7 days} for a solution, which may be eye drops, neither {@code 1}
     * nor {@code OD} says what it means.
     */
    static int rightEye(SigPhraseScan scan, int i) {
        SiteParser.Od od = scan.sites.od(i);
        boolean bare = od == SiteParser.Od.ONCE_DAILY && scan.product.is(ProductForm.Trait.LIQUID)
                && !scan.product.is(ProductForm.Trait.ORAL) && !scan.has(SigPhrase.Method.class)
                && scan.last() instanceof Dose dose && dose.unit() == DoseUnit.UNSTATED;
        if (bare) {
            scan.doubt(SigDoubt.UNIT_MISSING, i);
        }
        return switch (od) {
            case RIGHT_EYE -> endsTaper(scan, i)
                    ? scan.dosing(Schedule.rate(1, 1).withFromOd(), i + 1) : scan.dosing(scan.sites.site(i));
            case EITHER -> {
                if (endsTaper(scan, i)) {
                    yield scan.dosing(Schedule.rate(1, 1).withFromOd(), i + 1);
                }
                scan.doubt(SigDoubt.RIGHT_EYE_OR_DAILY, i);
                scan.enter(Mode.DOSING);
                yield i + 1;
            }
            case ONCE_DAILY, OTHER_WORD -> NOT_MINE;
        };
    }

    /**
     * {@code QID x 7 days, TID x 7 days, BID x 7 days, OD x 7 days}: after two steps or more that fall from one to the
     * next, {@code OD} with a length is once a day. {@code 1 drop OD x 7 days} may still name the eye.
     */
    private static boolean endsTaper(SigPhraseScan scan, int i) {
        if (scan.last() instanceof Dose || scan.last() instanceof Site) {
            return false;
        }
        Schedule open = null;
        int last = Integer.MAX_VALUE;
        int steps = 0;
        for (SigPhrase phrase : scan.phrases()) {
            if (phrase instanceof Schedule schedule) {
                open = schedule;
            } else if (phrase instanceof Course && open != null) {
                if (!open.isDailyRate() || open.times() >= last) {
                    return false;
                }
                last = open.times();
                open = null;
                steps++;
            }
        }
        return steps > 1 && last > 1 && open == null && scan.courses.course(i + 1, true) != null;
    }

    /**
     * The place of a complaint beside a dose that is swallowed: {@code 1 tab BID for left ear infection},
     * {@code 1 tab BID (right knee)}. {@code 1 tab in both eyes} is a mistake and left to the next rule.
     */
    static int placeOfComplaint(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean posture = tokens.is(i, "on") && tokens.is(i - 1, "lie", "lay", "lying", "sleep", "sleeping", "stay");
        boolean reason = posture || scan.isAfterPreposition() || scan.hasUnexplained() || isBesideReason(tokens, i);
        boolean goesThere = scan.last() instanceof Dose || tokens.is(i, "to", "in", "into", "on", "onto");
        if (!reason && goesThere) {
            return NOT_MINE;
        }
        int at = tokens.is(i, "for", "of", "to", "in", "into", "on", "onto") ? i + 1 : i;
        int next = ComplaintWords.partOfBody(tokens, at);
        PhraseMatch<Site> site = scan.sites.site(i);
        boolean ofDrops = next < 0 || tokens.is(next - 1, SITES_OF_DROPS) || tokens.is(next - 2, SITES_OF_DROPS);
        if (next < 0 && site == null || !posture && !isSwallowed(scan, ofDrops)) {
            return NOT_MINE;
        }
        if (!reason && ofDrops && site != null && (next < 0 || tokens.is(at, "both", "each", "bilateral"))) {
            scan.doubt(SigDoubt.SITE_OF_AN_ORAL_PRODUCT, i);                    // "1 cap q6h OU", "1 tab BID both eyes"
            return scan.dosing(site);
        }
        if (reason) {
            scan.enterOpenRemark();
        } else {
            scan.enter(Mode.REMARK);
        }
        return next < 0 ? site.next() : next;
    }

    /** {@code for infected toe}, {@code conjunctivitis OU}, {@code pain (both ears)}. */
    private static boolean isBesideReason(SigTokens tokens, int i) {
        int before = tokens.is(i - 1, "(") ? i - 2 : i - 1;
        return tokens.is(i, "for", "of") || tokens.is(i - 1, "for", "of")
                || ComplaintWords.contains(tokens.at(before).word());
    }

    /** {@code 12 hours on, 12 hours off}: a patch that is worn for a part of every day. */
    static int wornEveryDay(SigPhraseScan scan, int i) {
        boolean open = scan.product.is(ProductForm.Trait.PATCH) && scan.hasStarted() && !scan.isScheduled();
        return scan.dosing(Schedule.rate(1, 1), open ? scan.asides.partsOfADay(i) : NOT_MINE);
    }

    /**
     * {@code 8 am - 8 pm}: a patch is worn that long. A tablet may be taken at both times, or at any time between them.
     */
    static int betweenTwoTimes(SigPhraseScan scan, int i) {
        int next = scan.hasStarted() ? scan.schedules.dayTimes.fromTo(i) : NOT_MINE;
        Schedule often = scan.last(Schedule.class);
        if (next < 0 || often != null && often.isDailyRate() && often.times() > 1) {
            return NOT_MINE;                                                      // "BID, 8 am - 8 pm", "every 4 hours"
        }
        if (!scan.product.is(ProductForm.Trait.PATCH)) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);
        } else if (often == null) {
            return scan.dosing(Schedule.rate(1, 1), next);
        }
        scan.enter(Mode.DOSING);
        return next;
    }

    /** {@code 1 patch, change every 72 hours}, {@code remove and replace weekly}: a new patch is put on that often. */
    static int patchChanged(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        PhraseMatch<Schedule> often = patchChange(scan, i);
        Schedule known = scan.isAwaitingSchedule() ? null : scan.last(Schedule.class);
        if (often == null || often.phrase().isOnce() || known != null && !known.sameRate(often.phrase())) {
            return NOT_MINE;
        }
        if (known != null && !tokens.is(i, "remove") && known.isBeside(often.phrase(), false)) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                // "at bedtime, change in the morning"
            return often.next();
        }
        scan.dropJoint();
        return scan.dosing(known == null ? often.phrase() : known, often.next());
    }

    /** How often a patch is changed, or {@code null}. */
    static PhraseMatch<Schedule> patchChange(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int verb = tokens.is(i, "remove") ? tokens.skip(i + 1, "it", "the", "old", "patch", "and", "&", "then") : i;
        if (!scan.product.is(ProductForm.Trait.PATCH) || !scan.has(Dose.class)
                || !tokens.in(verb, PATCH_CHANGE_VERBS)) {
            return null;
        }
        return scan.schedules.schedule(tokens.skip(verb + 1, "it", "the", "your", "patch", "with", "by", "a", "new",
                "one"));
    }

    /** {@code change patch every 72 hours}, {@code apply patch weekly}: one patch each time. */
    static int onePatch(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean verb = scan.product.is(ProductForm.Trait.PATCH) && !scan.hasStarted()
                && tokens.in(i, ONE_PATCH_VERBS);
        int patch = verb ? tokens.skip(i + 1, "the", "your", "a", "new", "one") : i;
        boolean on = scan.product.is(ProductForm.Trait.PATCH) && !scan.hasStarted() && scan.mode() == Mode.OPENING
                && tokens.is(i, "patch") && tokens.is(i + 1, "on");                // "patch on at 0800, off at 2000"
        if (!on && patch == i || !tokens.is(patch, "patch")) {
            return NOT_MINE;
        }
        return scan.dosing(Dose.of(ExactAmount.ONE, ExactAmount.ONE, DoseUnit.PATCH, false), patch + 1);
    }

    /** {@code in both eyes}, {@code to the left ear}, but not the complaint in {@code for dry eyes}. */
    static int site(SigPhraseScan scan, int i) {
        PhraseMatch<Site> site = scan.sites.site(i);
        if (site != null && scan.has(Schedule.class) && scan.tokens.is(site.next(), "syringing", "irrigation", "flush",
                "appointment", "exam", "surgery", "cleaning")) {
            scan.enter(Mode.REMARK);
            return site.next() + 1;                                                // "before your ear syringing"
        }
        boolean reason = scan.isAfterPreposition() || scan.hasUnexplained() || scan.tokens.is(i - 1, "dry")
                || ComplaintWords.contains(scan.tokens.at(i - 1).word());          // "(dry eyes)", "itchy eyes"
        boolean complaint = site != null && reason && site.phrase().side() == Site.Side.UNSTATED
                && site.next() == i + 1;
        if (complaint || site == null) {
            if (scan.tokens.is(i, "eyes") && goesIntoAnEye(scan) && !namesAnEye(scan)) {
                scan.doubt(SigDoubt.SITES_UNKNOWN, i);                             // "1 drop BID for dry eyes"
            } else if (scan.hasStarted() && scan.tokens.is(i, "in", "into", "to")
                    && scan.isUnknownWord(i + 1) && scan.tokens.is(i + 2, SITES_OF_DROPS)
                    && !isSwallowed(scan, true)) {
                scan.doubt(SigDoubt.SITES_UNKNOWN, i + 1);                         // "1 spray in ech nostril"
                return i + 3;
            }
            return NOT_MINE;
        }
        // "1 ou 2 times daily": both eyes, or the French "or"
        boolean either = scan.tokens.at(i).text().equals("ou") && scan.tokens.isNumber(i - 1)
                && scan.tokens.isNumber(i + 1) && scan.tokens.is(i + 2, "times", "x");
        if (either) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);
        }
        if (site.phrase().side() == Site.Side.EITHER && hasDisjunctiveOr(scan.tokens, i, site.next())) {
            scan.doubt(SigDoubt.SITES_DIFFER, i);
        }
        if (sharesAVial(scan, site.phrase())) {
            if (scan.tokens.is(i, "for")) {
                scan.add(new SigPhrase.WholeDose(false));                          // "1 vial for both eyes"
            } else {
                scan.doubt(SigDoubt.NUMBER_UNCLEAR, i);                            // "1 vial OU": one for both, or two
            }
        }
        return scan.dosing(site);
    }

    /** Whether a site phrase span uses a disjunctive {@code or} between sides: {@code left or right eye}. */
    private static boolean hasDisjunctiveOr(SigTokens tokens, int from, int to) {
        for (int at = from; at < to; at++) {
            if (tokens.is(at, "or")) {
                return true;
            }
        }
        return false;
    }

    /** Whether one vial of drops goes into two eyes, and nothing said yet whether each eye gets its own. */
    private static boolean sharesAVial(SigPhraseScan scan, Site site) {
        Dose dose = scan.last(Dose.class);
        return dose != null && dose.unit() == DoseUnit.VIAL && site.places() == 2 && site.side() != Site.Side.EACH
                && !scan.has(SigPhrase.WholeDose.class);
    }

    private static boolean goesIntoAnEye(SigPhraseScan scan) {
        Dose dose = scan.last(Dose.class);
        return dose != null && (dose.unit() == DoseUnit.DROP || scan.product.is(ProductForm.Trait.EYE));
    }

    /** Whether the direction says anywhere into which eye the drops go: {@code OU}, {@code in the eyes}. */
    private static boolean namesAnEye(SigPhraseScan scan) {
        for (int at = 0; at < scan.tokens.size(); at++) {
            PhraseMatch<Site> site = scan.sites.site(at);
            if (site != null && site.phrase().organ() == Site.Organ.EYE
                    && (site.phrase().side() != Site.Side.UNSTATED || site.next() > at + 1)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the dose is swallowed, so that a place in the reason for it is not where it goes.
     *
     * @param scan    SigPhraseScan the reader
     * @param ofDrops boolean whether drops or sprays could go to the place, so that a bare {@code 1} may be one of them
     */
    private static boolean isSwallowed(SigPhraseScan scan, boolean ofDrops) {
        boolean solid = scan.product.is(ProductForm.Trait.ORAL_SOLID);
        boolean local = scan.product.is(ProductForm.Trait.EYE) || scan.product.is(ProductForm.Trait.EAR)
                || scan.product.is(ProductForm.Trait.DROPS) || scan.product.is(ProductForm.Trait.TOPICAL)
                || scan.product.is(ProductForm.Trait.PATCH);
        Dose before = local ? null : scan.last(Dose.class);
        Dose dose = local || before != null ? before : scan.firstDose();
        SigPhrase.Method method = scan.last(SigPhrase.Method.class);
        if (dose == null) {
            return solid;
        }
        return switch (dose.unit()) {
            case TABLET, CAPSULE, MILLILITRE, MILLIGRAM, MICROGRAM, INTERNATIONAL_UNIT, MILLIEQUIVALENT,
                    MILLIMOLE -> true;
            case UNSTATED -> solid || (method == null ? !ofDrops : method.verb().equals("take"));
            case GRAM, DOSE, LOZENGE, SACHET, VIAL, APPLICATOR, APPLICATION, PIECE -> solid;
            default -> false;                                                      // drops, sprays, patches
        };
    }

    /** {@code left eye and one drop right}, or the same dose in {@code the left eye and the right}. */
    static int otherSide(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "left", "right", "l", "r", "lt", "rt")) {
            return NOT_MINE;
        }
        int link = tokens.is(i - 1, "the") ? i - 2 : i - 1;
        if (tokens.is(link, "in", "into", "to")) {
            link--;
        }
        Site first = null;
        if (scan.last() instanceof Dose && tokens.is(i, "left", "right")) {
            first = scan.last(Site.class);
        } else if (tokens.is(link, "and", "&", "+", "or") && scan.isRightAfterDosing(link)
                && scan.last() instanceof SigPhrase.Joint && scan.lastBeforeJoint() instanceof Site site
                && (site.organ() == Site.Organ.EYE || site.organ() == Site.Organ.EAR)) {
            first = site;
        }
        Site.Side side = tokens.is(i, "left", "l", "lt") ? Site.Side.LEFT : Site.Side.RIGHT;
        Site other = first == null ? null : new Site(first.organ(), 1, side);
        boolean ends = scan.tokens.isEnd(i + 1) || scan.tokens.endsSentence(i + 1) || scan.tokens.is(i + 1, ",", ")")
                || scan.schedules.schedule(i + 1) != null || scan.courses.course(i + 1, false) != null
                || first != null && !scan.has(Dose.class) && scan.doses.dose(i + 1) != null;
        return other != null && ends && first.isOtherSideOf(other) ? scan.dosing(other, i + 1) : NOT_MINE;
    }

    /**
     * {@code to the affected area}, {@code to the knees}: the dose is put on the body. {@code 2 g to the knees} may be
     * for both together or for each of them.
     */
    static int bodyPart(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.in(i, BODY_PART_PREPOSITIONS) && scan.mode() != Mode.OPENING
                ? tokens.skip(i + 1, "the", "your", "both", "each", "affected") : i;
        if (at == i || !tokens.in(at, SigVocabulary.SKIN) && !tokens.in(at, SigVocabulary.LIMBS)
                || tokens.is(at + 1, "effect", "effects")) {
            return NOT_MINE;
        }
        // "for pain on the left side" and "sleep on your side" say nothing about where the dose goes.
        if (!scan.isAfterPreposition() && !scan.hasUnexplained()) {
            Dose dose = scan.last(Dose.class);
            boolean eachOrAll = dose != null && SigVocabulary.isSeveralLimbs(tokens.at(at).word())
                    && (dose.unit().isStrength() || dose.unit() == DoseUnit.PATCH);
            scan.add(eachOrAll ? new Site(Site.Organ.ELSEWHERE, Site.UNKNOWN, Site.Side.UNSTATED)
                    : new SigPhrase.OnBody());
        }
        scan.enterOpenRemark();
        return at + 1;
    }

    /** {@code PO}, {@code by mouth}. */
    static int route(SigPhraseScan scan, int i) {
        return scan.dosing(scan.sites.route(i));
    }
}
