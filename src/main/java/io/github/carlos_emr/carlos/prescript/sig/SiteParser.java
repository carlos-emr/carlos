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

import io.github.carlos_emr.carlos.prescript.sig.Site.Organ;
import io.github.carlos_emr.carlos.prescript.sig.Site.Side;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads where a dose goes and by which route: {@code in both eyes}, {@code OU}, {@code each nostril},
 * {@code PO}, {@code under the tongue}.
 *
 * <p>{@code OD} is {@code once daily} unless the product or the words are about an eye. Then it can be either of the
 * two, and what else stands in the same part of the direction decides ({@link #od}).
 *
 * @since 2026-12-22
 */
final class SiteParser {

    private static final Map<String, String> ROUTES = buildRoutes();
    private static final Map<String, Side> SIDES = Map.ofEntries(
            Map.entry("right", Side.RIGHT), Map.entry("r", Side.RIGHT), Map.entry("rt", Side.RIGHT),
            Map.entry("left", Side.LEFT), Map.entry("l", Side.LEFT), Map.entry("lt", Side.LEFT),
            Map.entry("both", Side.BOTH), Map.entry("each", Side.EACH), Map.entry("ea", Side.EACH),
            Map.entry("either", Side.EITHER), Map.entry("affected", Side.AFFECTED), Map.entry("one", Side.ONE));
    private static final Map<String, Organ> ORGANS = Map.of(
            "eye", Organ.EYE, "eyes", Organ.EYE,
            "ear", Organ.EAR, "ears", Organ.EAR,
            "nostril", Organ.NOSTRIL, "nostrils", Organ.NOSTRIL,
            "nare", Organ.NOSTRIL, "nares", Organ.NOSTRIL);

    /** What the word {@code OD} means where it stands. */
    enum Od {
        /** The right eye. */
        RIGHT_EYE,
        /** Once a day. */
        ONCE_DAILY,
        /** Either of them; nothing in the direction decides it. */
        EITHER,
        /** Another word stands there. */
        OTHER_WORD
    }

    /** Words for the one eye or ear that is treated: {@code in the operated eye}. */
    private static final Set<String> TREATED = Set.of("affected", "treated", "operated", "operative",
            "surgical", "infected",
            "involved", "injured", "sore", "painful", "same", "other", "opposite");

    /** Words that turn {@code as} and {@code ad} back into ordinary words. */
    private static final Set<String> AFTER_AS = Set.of("needed", "directed", "required", "per", "a", "an", "bedtime");

    private static Map<String, String> buildRoutes() {
        Map<String, String> map = new HashMap<>();
        routes(map, "PO", "po vo orally oral");
        routes(map, "SL", "sl sublingually");
        routes(map, "IM", "im intramuscularly intramuscular");
        routes(map, "SC", "sc sq subq subcut subcutaneously subcutaneous");
        routes(map, "IV", "iv intravenously");
        routes(map, "INH", "inh inhaled");
        routes(map, "PR", "pr rectally");
        routes(map, "PV", "pv vaginally intravaginally");
        routes(map, "TOP.", "top topically topical");
        routes(map, "NAS", "nasally intranasally");
        routes(map, "TD", "td transdermal transdermally");
        return Map.copyOf(map);
    }

    private final SigTokens tokens;
    private final ProductForm product;
    private final ScheduleParser schedules;
    private final CourseParser courses;
    private final int firstDrop;
    /** Whether the dose is swallowed. {@code OS} is then Latin for "by mouth" ({@code per os}) and not the left eye. */
    private final boolean swallowed;
    /** For each clause of the direction, by its first position, what decides the meaning of {@code OD} in its parts. */
    private final Map<Integer, List<PartClues>> cluesByClause = new HashMap<>();
    /** Position whose clause was looked for last, and where that clause begins. */
    private int clauseSearched;
    private int clauseStart;

    /**
     * What decides the meaning of {@code OD} in one part of a clause. {@code QID x 7 days, OD x 7 days} has two parts,
     * because each has a length of its own.
     *
     * @param from      int position of the first token
     * @param next      int position after the last token
     * @param schedules List of int[] first and next position of each schedule that is complete without {@code once
     *                  daily}
     * @param onlyDaily boolean whether each of them is no more than {@code once daily}
     * @param byMouth   boolean whether the drug is taken by mouth
     * @param measured  boolean whether the dose is a volume or an amount of drug, which nobody puts into an eye
     * @param elsewhere boolean whether a route or site places the dose elsewhere
     */
    private record PartClues(int from, int next, List<int[]> schedules, boolean onlyDaily, boolean byMouth,
            boolean measured, boolean elsewhere) {
    }

    /** How far from {@code OD} the eye of the same dose is looked for. */
    private static final int REACH = 12;

    /**
     * Reads places and routes of one direction.
     *
     * @param tokens    SigTokens the direction
     * @param product   ProductForm the product's form
     * @param schedules ScheduleParser reader of its schedules, needed to tell the two meanings of {@code OD} apart
     * @param courses   CourseParser reader of its lengths, needed for the same
     */
    SiteParser(SigTokens tokens, ProductForm product, ScheduleParser schedules, CourseParser courses) {
        this.tokens = tokens;
        this.product = product;
        this.schedules = schedules;
        this.courses = courses;
        int drop = 0;
        while (!tokens.isEnd(drop) && !isDrop(tokens.at(drop).word()) && !tokens.is(drop, "instill")) {
            drop++;
        }
        firstDrop = drop;
        swallowed = tokens.isEnd(drop) && !isEyeOrDrops()
                && (product.is(ProductForm.Trait.ORAL_SOLID) || tokens.asList().stream().anyMatch(this::isSwallowed));
    }

    /** A tablet or a capsule, and a volume or an amount of drug that is taken; an eye can be injected with those. */
    private boolean isSwallowed(SigToken token) {
        DoseUnit.Written unit = DoseUnit.of(token.word());
        if (unit == null) {
            return false;
        }
        return switch (unit.unit()) {
            case TABLET, CAPSULE -> true;
            case MILLILITRE, MILLIGRAM, MICROGRAM -> tokens.is(0, "take");
            default -> false;
        };
    }

    private static boolean isDrop(String word) {
        DoseUnit.Written unit = DoseUnit.of(word);
        return unit != null && unit.unit() == DoseUnit.DROP;
    }

    private static void routes(Map<String, String> target, String code, String words) {
        for (String word : words.split(" ")) {
            target.put(word, code);
        }
    }

    /**
     * Reads a route.
     *
     * @param i int position
     * @return PhraseMatch the route, or {@code null}
     */
    PhraseMatch<SigPhrase.Route> route(int i) {
        String code = ROUTES.get(tokens.at(i).word());
        if (code != null) {
            return route(code, i + 1);
        }
        int at = tokens.is(i + 1, "the", "your") ? i + 2 : i + 1;
        if (tokens.is(i, "by", "per", "via") && tokens.is(at, "mouth")) {
            return route("PO", at + 1);
        }
        if (swallowed && tokens.is(i, "os")) {
            return route("PO", i + 1);
        }
        if (tokens.is(i, "by") && tokens.is(at, "inhalation")) {
            return route("INH", at + 1);
        }
        return tokens.is(i, "under") && tokens.is(at, "tongue") ? route("SL", at + 1) : null;
    }

    private static PhraseMatch<SigPhrase.Route> route(String code, int next) {
        return new PhraseMatch<>(new SigPhrase.Route(code), next);
    }

    /**
     * Reads a place.
     *
     * @param i int position
     * @return PhraseMatch the place, or {@code null}
     */
    PhraseMatch<Site> site(int i) {
        PhraseMatch<Site> abbreviation = abbreviation(i);
        if (abbreviation != null) {
            return abbreviation;
        }
        int at = tokens.is(i, "in", "into", "to", "on", "per", "for", "inside", "/") ? i + 1 : i;
        at = tokens.skip(at, "the", "your");
        if (tokens.is(at, "alternate", "alternating")) {
            return alternating(at + 1);
        }
        if (tokens.is(i, "for") && ORGANS.containsKey(tokens.at(at).word()) && !isEndOfPlace(at + 1)) {
            return null;                                                           // "for eye infection": the reason
        }
        Side side = SIDES.get(tokens.at(at).word());
        if (side == Side.ONE && tokens.is(at + 1, "-")) {
            return null;
        }
        if (side != null) {
            return siteAfterExplicitSide(i, at, side);
        }
        return siteWithoutLeadingSide(i, at);
    }

    /**
     * Before a dose, the drug name and the site may still be part of the same note. A French
     * adjective can follow the organ directly, or share it in "l'œil gauche et le droit".
     *
     * @param i int start of the site
     * @param previous Organ named before a conjunction, or null for the first site
     * @return PhraseMatch the place, or null if there is none
     */
    PhraseMatch<Site> siteInName(int i, Organ previous) {
        PhraseMatch<Site> place = site(i);
        Organ organ = place == null ? previous : place.phrase().organ();
        if (organ != Organ.EYE && organ != Organ.EAR || place != null && place.phrase().side() != Side.UNSTATED) {
            return place;
        }
        int at = place == null ? tokens.skip(i, "in", "the") : place.next();
        SigToken side = tokens.at(at);
        // Only a French side word can move ahead of the dose here. "L.T." is also normalized by the lexer.
        if (side.is("left", "right") && FrenchWords.isDosing(SigText.lowerLetters(side.text()))) {
            return new PhraseMatch<>(new Site(organ, 1, SIDES.get(side.word())), at + 1);
        }
        return place;
    }

    // Treat the period in either side abbreviation alike, including "L. & R. eyes".
    private int afterSide(int at) {
        return tokens.is(at + 1, ".") ? at + 2 : at + 1;
    }

    private PhraseMatch<Site> siteAfterExplicitSide(int i, int at, Side side) {
        int next = afterSide(at);
        PhraseMatch<Site> pair = side.isCertain() ? pair(side, next) : null;
        if (pair != null) {
            return pair;
        }
        boolean place = tokens.is(i, "in", "into", "to")
                || next == i + 1 && tokens.is(i - 1, "(") && tokens.is(next, ")"); // "BID (both)"
        if ((side.isCertain() || side.isPair()) && place && isEndOfPlace(next)) {
            return sideOfNamedOrgan(side, next);
        }
        return finishSiteAfterSide(i, next, side);
    }

    private PhraseMatch<Site> siteWithoutLeadingSide(int i, int at) {
        Side side = null;
        int next = at;
        if (tokens.is(next, "1", "2") && ORGANS.containsKey(tokens.at(next + 1).word())) {
            side = tokens.is(next, "1") ? Side.ONE : Side.BOTH;                    // "in 1 eye", "in the 2 eyes"
            next++;
        } else if (tokens.is(i, "per", "/") && ORGANS.containsKey(tokens.at(i + 1).word())) {
            side = Side.EACH;
        } else if (tokens.is(next, "other", "opposite") && tokens.is(i, "in", "into", "to")
                && isEndOfPlace(next + 1)) {
            // "1 in the right eye and 2 in the other"
            return sideOfNamedOrgan(Side.AFFECTED, next + 1);
        }
        return finishSiteAfterSide(i, next, side);
    }

    private PhraseMatch<Site> finishSiteAfterSide(int i, int at, Side side) {
        int next = at;
        Side resolved = side;
        if (tokens.is(next, "affected") || tokens.in(next, TREATED) && !tokens.is(i, "for")) {
            // "each affected eye" can be one eye or two.
            resolved = resolved == Side.EACH ? Side.EITHER
                    : (resolved == null || resolved == Side.ONE ? Side.AFFECTED : resolved);
            next++;
        }
        next = tokens.is(next, "of") ? next + 1 : next;
        next = tokens.skip(next, "the", "your");
        return organ(resolved, next);
    }

    private PhraseMatch<Site> organ(Side side, int at) {
        SigToken token = tokens.at(at);
        Organ organ = side != null && tokens.is(at, "eyelid", "eyelids", "lid", "lids")
                ? Organ.EYE : ORGANS.get(token.word());                            // "left lower lid"
        if (organ == null) {
            return side != null && SigVocabulary.LIMBS.contains(token.word())
                    ? new PhraseMatch<>(new Site(Organ.ELSEWHERE, limbs(side, token.word()), side), at + 1) : null;
        }
        Side behind = side == null ? SIDES.get(tokens.at(at + 1).word()) : null;
        if ((behind == Side.LEFT || behind == Side.RIGHT)
                && (isEndOfPlace(at + 2) || tokens.is(at + 2, "or"))) {
            return new PhraseMatch<>(new Site(organ, 1, behind), at + 2);          // "l'oeil gauche"
        }
        boolean plural = token.word().endsWith("s");
        int places;
        if (token.hasOptionalPlural() || side == Side.EITHER) {
            places = Site.UNKNOWN;
        } else {
            places = side != null && side.isPair() || plural && (side == null || side == Side.AFFECTED) ? 2 : 1;
        }
        return new PhraseMatch<>(new Site(organ, places, side == null ? Side.UNSTATED : side), at + 1);
    }

    /** Both knees may be two doses or one spread over two places, so only one of a pair is certain. */
    private static int limbs(Side side, String word) {
        return switch (side) {
            case EACH -> 2;
            case LEFT, RIGHT, ONE -> 1;
            case AFFECTED -> SigVocabulary.isSeveralLimbs(word) ? Site.UNKNOWN : 1;
            default -> Site.UNKNOWN;
        };
    }

    /** {@code alternating nostrils}, {@code alternating between the left and right nostril}: one place at a time. */
    private PhraseMatch<Site> alternating(int from) {
        int at = tokens.skip(from, "between", "both", "the", "left", "right", "l", "r",
                "lt", "rt", "and", "&", "/");
        Organ organ = ORGANS.get(tokens.at(at).word());
        boolean place = organ != null || tokens.in(at, SigVocabulary.LIMBS) || tokens.is(at, "sites", "site");
        return place ? new PhraseMatch<>(new Site(organ == null ? Organ.ELSEWHERE : organ, 1, Side.ONE), at + 1) : null;
    }

    /** {@code right and left eye}, or disjunctive {@code left or right eye}. */
    private PhraseMatch<Site> pair(Side side, int at) {
        if (!tokens.is(at, "and", "&", "/", "+", "or")) {
            return null;
        }
        boolean disjunctive = tokens.is(at, "or");
        int other = tokens.skip(at + 1, "the", "in");
        Side second = SIDES.get(tokens.at(other).word());
        int place = afterSide(other);
        Organ organ = ORGANS.get(tokens.at(place).word());
        if (second == null || !second.isCertain() || second == side || organ == null) {
            return null;
        }
        Site site = disjunctive ? new Site(organ, Site.UNKNOWN, Side.EITHER) : new Site(organ, 2, Side.BOTH);
        return new PhraseMatch<>(site, place + 1);
    }

    private boolean isEndOfPlace(int at) {
        boolean length = tokens.isNumber(at) && SigVocabulary.DAYS_IN.containsKey(tokens.at(at + 1).word());
        return length || tokens.isEnd(at) || tokens.is(at, ".", ",", ";", "\n", "and", "&", "x", "for", "then", ")")
                || schedules.single(at) != null;
    }

    /**
     * {@code 1 drop in the right}, {@code 1 drop in both}: the organ is named elsewhere in the
     * direction, or by the product.
     */
    private PhraseMatch<Site> sideOfNamedOrgan(Side side, int next) {
        int places = side.isPair() ? 2 : 1;
        for (SigToken token : tokens.asList()) {
            Organ organ = ORGANS.get(token.word());
            if (organ != null) {
                return new PhraseMatch<>(new Site(organ, places, side), next);
            }
        }
        Organ organ = product.is(ProductForm.Trait.EYE)
                ? Organ.EYE : product.is(ProductForm.Trait.EAR) ? Organ.EAR : null;
        if (organ == null && (firstDrop < next || product.is(ProductForm.Trait.DROPS))) {
            organ = Organ.MIXED;                                                   // eyes or ears
        }
        return organ == null ? null : new PhraseMatch<>(new Site(organ, places, side), next);
    }

    // ---- OD, OS, OU, AD, AS, AU

    private PhraseMatch<Site> abbreviation(int i) {
        SigToken token = tokens.at(i);
        return switch (token.word()) {
            case "od" -> od(i) == Od.RIGHT_EYE
                    ? new PhraseMatch<>(new Site(Organ.EYE, 1, Side.RIGHT, true), i + 1) : null;
            case "os" -> abbreviateOs(i, token);
            case "ou" -> abbreviateOu(i, token);
            case "or" -> token.text().equals("OU") ? place(Organ.EYE, 2, Side.BOTH, i) : null;
            case "en" -> abbreviateEn(i, token);
            case "re", "le", "be" -> abbreviateEyeCapitals(i, token);
            case "au" -> isEarProduct(i) && !tokens.is(i + 1, "needed", "bedtime")
                    ? place(Organ.EAR, 2, Side.BOTH, i) : null;
            case "ad", "as" -> abbreviateEarSide(i, token);
            default -> null;
        };
    }

    private PhraseMatch<Site> abbreviateOs(int i, SigToken token) {
        boolean word = !isEyeOrDrops() && firstDrop >= i && !token.text().equals("OS")
                && token.text().indexOf('.') < 0;
        return swallowed || word ? null : place(Organ.EYE, 1, Side.LEFT, i);
    }

    /** In small letters {@code ou} may be French "or". */
    private PhraseMatch<Site> abbreviateOu(int i, SigToken token) {
        boolean betweenNumbers = tokens.isNumber(i - 1) && tokens.isNumber(i + 1);
        boolean word = token.text().equals("ou") && !isEyeOrDrops()
                && (firstDrop >= tokens.size() || betweenNumbers);
        return word ? null : place(Organ.EYE, 2, Side.BOTH, i);
    }

    /** {@code 1 spr EN}: in each nostril. */
    private PhraseMatch<Site> abbreviateEn(int i, SigToken token) {
        DoseUnit.Written unit = DoseUnit.of(tokens.at(i - 1).word());
        boolean sprayed = product.is(ProductForm.Trait.SPRAYED)
                || unit != null && unit.unit() == DoseUnit.SPRAY;
        return sprayed && token.text().equals("EN") ? place(Organ.NOSTRIL, 2, Side.EACH, i) : null;
    }

    /** {@code RE}, {@code LE}, {@code BE} in capitals on eye drops. */
    private PhraseMatch<Site> abbreviateEyeCapitals(int i, SigToken token) {
        boolean eye = SigText.isAsciiUpper(token.text())
                && !product.is(ProductForm.Trait.EAR)
                && (isEyeOrDrops() || firstDrop < i) && isEndOfPlace(i + 1)
                && !tokens.is(i - 1, "to", "may", "can", "should", "will", "must");
        if (!eye) {
            return null;
        }
        Side side = token.is("re") ? Side.RIGHT : token.is("le") ? Side.LEFT : Side.BOTH;
        return place(Organ.EYE, side == Side.BOTH ? 2 : 1, side, i);
    }

    private PhraseMatch<Site> abbreviateEarSide(int i, SigToken token) {
        boolean capitals = SigText.isAsciiUpper(token.text());
        boolean word = token.is("as") ? tokens.in(i + 1, AFTER_AS) : tokens.is(i + 1, "lib", "libitum");
        return capitals && isEarProduct(i) && !word
                ? place(Organ.EAR, 1, token.is("as") ? Side.LEFT : Side.RIGHT, i) : null;
    }

    private static PhraseMatch<Site> place(Organ organ, int places, Side side, int i) {
        return new PhraseMatch<>(new Site(organ, places, side), i + 1);
    }

    private boolean isEarProduct(int i) {
        return product.is(ProductForm.Trait.EAR) || product.is(ProductForm.Trait.DROPS) || firstDrop < i;
    }

    private boolean isEyeOrDrops() {
        return product.is(ProductForm.Trait.EYE) || product.is(ProductForm.Trait.DROPS);
    }

    /**
     * Decides what {@code OD} means. On eye drops, or beside a named eye, it is the right eye when the same part states
     * another schedule, and once a day when the left eye or both eyes are named for the same dose or the drug is taken
     * by mouth. {@code 5 days a week} decides nothing, because it can be completed by {@code once daily}, and neither
     * does {@code right eye (OD)}, which may say the eye twice. In {@code 1 drop OS QID x 7 days, OD x 7 days} the last
     * part may be a lower frequency or the other eye.
     *
     * @param i int position
     * @return Od the meaning
     */
    Od od(int i) {
        if (!tokens.is(i, "od")) {
            return Od.OTHER_WORD;
        }
        // A drop is also a unit for oral, nasal and ear products. A second rate cannot turn it into an eye dose.
        if (!product.canBeForEye()) {
            return Od.ONCE_DAILY;
        }
        PartClues clues = partOf(i);
        Site eye = eyeOfDose(i, clues);
        boolean forEyes = product.is(ProductForm.Trait.EYE) || firstDrop < i || eye != null
                || product.is(ProductForm.Trait.DROPS) && !clues.measured() || isNamedEyeBefore(clues);
        if (!forEyes || clues.elsewhere() && eye == null) {
            return Od.ONCE_DAILY;
        }
        // A locative preposition identifies the eye even in a separate prohibition ("Do not use in OD").
        if (tokens.is(i - 1, "in", "into")) {
            return Od.RIGHT_EYE;
        }
        boolean onNextLine = tokens.at(i + 1).kind() == SigToken.Kind.LINE_BREAK && !tokens.is(i + 2, "od")
                && schedules.single(i + 2) != null;                                // "1 drop OD\nQID x 7 days"
        boolean scheduled = onNextLine
                || clues.schedules().stream().anyMatch(schedule -> schedule[0] >= i || schedule[1] <= i);
        boolean otherEye = eye != null && eye.side() != Side.RIGHT;
        if (scheduled && clues.byMouth() && eye == null) {
            return Od.ONCE_DAILY;                                                  // "1 drop by mouth OD once daily"
        }
        if (scheduled) {
            return otherEye && clues.onlyDaily() ? Od.EITHER : Od.RIGHT_EYE;       // "OS OD once daily"
        }
        // "OS and OD" may list two eyes with no frequency. Only unjoined "OS OD" settles once daily.
        if (otherEye && tokens.is(i - 1, "and", "or", "&", "+", "/", ",")) {
            return Od.EITHER;
        }
        return otherEye || clues.byMouth() ? Od.ONCE_DAILY : Od.EITHER;
    }

    /**
     * The eye named beside {@code OD} for the same dose: {@code 1 drop OS OD}, {@code 1 drop OD to both eyes}, but not
     * the other eye in {@code 1 drop OD, OS} or the eye of another dose in {@code 1 drop OS and 2 OD}.
     */
    private Site eyeOfDose(int i, PartClues part) {
        int from = i;
        while (from > part.from() && from > i - REACH && !isAmount(from)) {
            from--;
        }
        for (int k = from; k < i + REACH && k < part.next() && (k <= i || !isAmount(k)); k++) {
            boolean listed = k > i && tokens.is(k, "os");
            PhraseMatch<Site> site = tokens.is(k, "od") || listed ? null : site(k);
            if (site != null && site.phrase().organ() == Organ.EYE) {
                return site.phrase();
            }
        }
        return null;
    }

    private boolean isAmount(int i) {
        return tokens.isNumber(i) && !tokens.is(i - 1, "x", "for");
    }

    /** {@code 1 OS QID x 7 days, OD x 7 days}: the eye stands in an earlier part of the clause. */
    private boolean isNamedEyeBefore(PartClues part) {
        for (int k = part.from() - 1; k >= 0 && !isStepEnd(k); k--) {
            if (tokens.is(k, "os", "ou")) {
                return true;
            }
        }
        return false;
    }

    private PartClues partOf(int i) {
        List<PartClues> parts = cluesByClause.computeIfAbsent(startOfClause(i), this::partsOfClause);
        return parts.stream().filter(part -> i < part.next()).findFirst().orElseGet(parts::getLast);
    }

    /** Goes back only to the position asked for last, so that a long text is not searched again for every word. */
    private int startOfClause(int i) {
        int known = i >= clauseSearched ? clauseSearched : 0;
        int start = i;
        while (start > known && !isStepEnd(start - 1) && !isAdvice(start - 1)) {
            start--;
        }
        clauseStart = start == known && known > 0 ? clauseStart : start;
        clauseSearched = i;
        return clauseStart;
    }

    /** The parts of a clause: each ends with its length, and what follows the last length belongs to the last part. */
    private List<PartClues> partsOfClause(int start) {
        List<Integer> ends = new ArrayList<>();
        int end = start;
        while (!tokens.isEnd(end) && !isStepEnd(end) && !isAdvice(end)) {
            PhraseMatch<Course> length = courses.course(end, false);
            end = length == null ? end + 1 : length.next();
            if (length != null) {
                ends.add(end);
            }
        }
        if (!ends.isEmpty()) {
            ends.removeLast();
        }
        ends.add(end);
        List<PartClues> parts = new ArrayList<>();
        int from = start;
        for (int next : ends) {
            parts.add(cluesOfPart(from, next));
            from = next;
        }
        return parts;
    }

    private PartClues cluesOfPart(int from, int next) {
        List<int[]> found = new ArrayList<>();
        boolean onlyDaily = true;
        boolean byMouth = false;
        boolean measured = false;
        boolean elsewhere = false;
        int k = from;
        while (k < next) {
            boolean abbreviation = tokens.is(k, "od");
            PhraseMatch<SigPhrase.Route> route = route(k);
            byMouth |= route != null && route.phrase().code().equals("PO");
            elsewhere |= route != null && !route.phrase().code().equals("TOP.")
                    && !route.phrase().code().equals("PO");
            DoseUnit.Written unit = tokens.isNumber(k - 1) ? DoseUnit.of(tokens.at(k).word()) : null;
            measured |= unit != null && (unit.unit().isStrength() || unit.unit() == DoseUnit.MILLILITRE);
            PhraseMatch<Schedule> schedule = abbreviation || tokens.is(k - 1, "x", "for") ? null : schedules.single(k);
            if (schedule != null && isCompleteWithoutDailyRate(schedule.phrase())) {
                found.add(new int[] {k, schedule.next()});
                onlyDaily &= schedule.phrase().isDailyRate() && schedule.phrase().times() == 1;
            }
            PhraseMatch<Site> place = abbreviation || tokens.is(k, "for") || tokens.is(k - 1, "for") ? null : site(k);
            elsewhere |= isOtherSite(k, place);
            k = schedule == null ? k + 1 : schedule.next();
        }
        return new PartClues(from, next, found, onlyDaily, byMouth, measured, elsewhere);
    }

    /** A destination such as "in the ear" or "to the nail" settles OD. A reason such as "for ear pain" does not. */
    private boolean isOtherSite(int i, PhraseMatch<Site> place) {
        boolean destination = tokens.is(i, "in", "into", "to", "on", "onto");
        if (place != null) {
            Organ organ = place.phrase().organ();
            return (destination || place.phrase().side() != Side.UNSTATED)
                    && (organ == Organ.EAR || organ == Organ.NOSTRIL || organ == Organ.ELSEWHERE);
        }
        if (!destination) {
            return false;
        }
        int at = tokens.skip(i + 1, "the", "your", "both", "each", "affected", "big");
        return tokens.is(at, "nose") || tokens.in(at, SigVocabulary.SKIN) || tokens.in(at, SigVocabulary.LIMBS);
    }

    private static boolean isCompleteWithoutDailyRate(Schedule schedule) {
        boolean interval = schedule.isDayPattern() && schedule.weekdays().isEmpty() && schedule.times() == 1
                && schedule.days() % 7 != 0;
        return schedule.isRate() || schedule.isMoments() || schedule.isEveryFewMinutes() || interval;
    }

    /** {@code 1 drop OD x 7 days, follow up weekly}: how often the patient is seen says nothing about the drops. */
    private boolean isAdvice(int i) {
        return tokens.in(i, SigVocabulary.ADVICE) && (!tokens.in(i, SigVocabulary.METHODS)
                || tokens.is(i, "drink") && tokens.isNumber(i + 1));
    }

    private boolean isStepEnd(int i) {
        return tokens.is(i, "then") || tokens.endsSentence(i);
    }
}
