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

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;

import static io.github.carlos_emr.carlos.prescript.sig.SigScan.*;
import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Resolves the written route of one dosing step ({@code PO}, {@code SL}, {@code IM}, {@code SC},
 * {@code PATCH}, {@code TOP.}, {@code INH}, {@code SUPP} and the eye sites the lexer read), and
 * says whether a step names a route at all.
 *
 * @since 2026-12-20
 */
public final class RouteResolver {

    /** Shared stateless default resolver instance. */
    public static final RouteResolver DEFAULT = new RouteResolver();

    /**
     * The route codes in the order the base parser tried them ({@code PO, SL, IM, SC, PATCH, TOP.,
     * INH, SUPP, O.D., OD}), read from {@code ROUTE_CODE_ALTERNATIVES} so that every code the route
     * patterns match has a rank. When a step writes two codes, the earlier one here is the route.
     * The eye sites {@code OU} and {@code OS} are not codes here: whether the two letters are an eye
     * site is the lexer's answer ({@link SigLexer#tokenize(String, LexContext)}).
     */
    private static final List<String> ROUTE_PRIORITY =
            List.of(ROUTE_CODE_ALTERNATIVES.replace("\\.", ".").split("\\|"));

    /**
     * The eye sites in the order the base parser tried them, after every other route code: a site
     * that ends the text or stands between spaces is a route code only in one of these spellings.
     */
    private static final List<String> EYE_SITE_PRIORITY = List.of("o.s.", "o.u.", "os", "ou");

    /**
     * Returns the route written in route-normalized text, excluding the ambiguous {@code OD} (right
     * eye or once daily), which {@link ScheduleParser} resolves, in the base parser's order:
     * <ol>
     *   <li>A code that ends the text: a route code, or an eye site the lexer read there.</li>
     *   <li>Of the codes and eye sites with whitespace on both sides, the one first in the base
     *       parser's priority order ({@code PO, SL, IM, SC, PATCH, TOP., INH, SUPP}, then
     *       {@code O.S., O.U., OS, OU}), not the one written first.</li>
     *   <li>Written eye wording ({@code right eye}).</li>
     *   <li>The one eye site the lexer read in the text that stands alone, as written; no route
     *       when two or more stand there.</li>
     * </ol>
     * An eye site counts only where the lexer read one ({@link SigToken.Kind#EYE_SITE}); a word
     * spelled {@code os} is not a route.
     *
     * @param routeText String route-normalized dosing text
     * @param eyeSites  List&lt;SigToken&gt; the {@link SigToken.Kind#EYE_SITE} tokens of {@code routeText},
     *                  whose spans index it
     * @return String the route as written, or {@code ""}
     */
    public String resolve(String routeText, List<SigToken> eyeSites) {
        Matcher endCandidate = ROUTE_END_PATTERN.matcher(routeText);
        if (endCandidate.find() && !OD_ABBREVIATION.matcher(endCandidate.group(1)).matches()) {
            return endCandidate.group(1);
        }
        for (SigToken site : eyeSites) {
            if (endsText(site, routeText) && isSiteCode(site, routeText)) {
                return site.text();
            }
        }
        String prioritized = firstByPriority(routeText);
        if (!prioritized.isEmpty()) {
            return prioritized;
        }
        String spaced = firstSiteByPriority(routeText, eyeSites);
        if (!spaced.isEmpty()) {
            return spaced;
        }
        String written = writtenEyeSite(routeText);
        if (!written.isEmpty()) {
            return written;
        }
        return standingSite(routeText, eyeSites);
    }

    /**
     * Whether {@code site} follows whitespace and is written in one of the spellings of
     * {@link #EYE_SITE_PRIORITY}, as a route code is.
     */
    private static boolean isSiteCode(SigToken site, String routeText) {
        return site.start() > 0 && isPatternSpace(routeText.charAt(site.start() - 1))
                && EYE_SITE_PRIORITY.contains(site.lower());
    }

    /**
     * Whether {@code site} ends {@code routeText} as the end pattern's {@code $} reads an end: at the
     * very end, or before one final line terminator ({@code "1 drop BID OS\n"}).
     */
    private static boolean endsText(SigToken site, String routeText) {
        int end = site.end();
        int length = routeText.length();
        if (end == length) {
            return true;
        }
        char next = routeText.charAt(end);
        if (end + 1 == length) {
            return next == '\n' || next == '\r' || next == 0x85 || next == 0x2028 || next == 0x2029;
        }
        return end + 2 == length && next == '\r' && routeText.charAt(end + 1) == '\n';
    }

    /** Whether {@code c} is whitespace as the route patterns' {@code \\s} reads it. */
    private static boolean isPatternSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000b' || c == '\f' || c == '\r';
    }

    /**
     * Returns the eye site with whitespace on both sides that comes first in
     * {@link #EYE_SITE_PRIORITY}, the first written of that spelling, or {@code ""}.
     */
    private static String firstSiteByPriority(String routeText, List<SigToken> eyeSites) {
        SigToken best = null;
        int bestRank = EYE_SITE_PRIORITY.size();
        for (SigToken site : eyeSites) {
            boolean spaced = site.end() < routeText.length() && isPatternSpace(routeText.charAt(site.end()));
            int rank = EYE_SITE_PRIORITY.indexOf(site.lower());
            if (spaced && isSiteCode(site, routeText) && rank < bestRank) {
                best = site;
                bestRank = rank;
            }
        }
        return best == null ? "" : best.text();
    }

    /**
     * The eye site that stands alone in {@code routeText}, as the base parser read it: when exactly
     * one site stands there (no letter, digit or dot against it), that site as written, with a full
     * stop written against it and closing it ({@code OU.} at the end of a sentence); otherwise no
     * route, even when the same site is written twice.
     */
    private static String standingSite(String routeText, List<SigToken> eyeSites) {
        String route = "";
        for (SigToken token : eyeSites) {
            String written = standingSpelling(token, routeText);
            if (written == null) {
                continue;
            }
            if (!route.isEmpty()) {
                return "";
            }
            route = written;
        }
        return route;
    }

    /**
     * {@code site} as it stands in {@code routeText}, with a closing full stop, or {@code null} when
     * a letter, digit or dot is written against it.
     */
    private static String standingSpelling(SigToken site, String routeText) {
        if (site.start() > 0 && isWordCharOrDot(routeText.charAt(site.start() - 1))) {
            return null;
        }
        int end = site.end();
        boolean closed = end >= routeText.length() || !isWordCharOrDot(routeText.charAt(end));
        if (closed) {
            return site.text();
        }
        boolean fullStop = site.text().charAt(site.text().length() - 1) != '.' && routeText.charAt(end) == '.'
                && (end + 1 == routeText.length() || !isWordCharOrDot(routeText.charAt(end + 1)));
        return fullStop ? site.text() + "." : null;
    }

    private static boolean isWordCharOrDot(char c) {
        return c == '.' || c == '_' || (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /**
     * Returns the code followed by whitespace that comes first in {@link #ROUTE_PRIORITY}, wherever it
     * is written, as the base parser did: {@code SC or IM} saves {@code IM}. One pass records where
     * each code is first written; {@code OD} and {@code O.D.} are skipped.
     */
    private static String firstByPriority(String routeText) {
        String[] firstWritten = new String[ROUTE_PRIORITY.size()];
        Matcher candidate = ROUTE_SPACE_PATTERN.matcher(routeText);
        while (candidate.find()) {
            int rank = ROUTE_PRIORITY.indexOf(candidate.group(1).toUpperCase(Locale.ROOT));
            if (firstWritten[rank] == null) {
                firstWritten[rank] = candidate.group(1);
            }
        }
        for (String code : firstWritten) {
            if (code != null && !OD_ABBREVIATION.matcher(code).matches()) {
                return code;
            }
        }
        return "";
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
     * Returns {@code true} when {@code instructions} explicitly states a route token or route word.
     *
     * @param instructions String step text
     * @param eyeSites     List&lt;SigToken&gt; the {@link SigToken.Kind#EYE_SITE} tokens of {@code instructions}
     * @return boolean {@code true} if a route is named
     */
    public boolean namesRoute(String instructions, List<SigToken> eyeSites) {
        return ROUTE_END_PATTERN.matcher(instructions).find()
                || ROUTE_SPACE_PATTERN.matcher(instructions).find()
                || WRITTEN_EYE.matcher(instructions).find()
                || OD_ABBREVIATION.matcher(instructions).find()
                || !eyeSites.isEmpty()
                || hasNonOralWord(instructions)
                || ORAL_CONTEXT.matcher(instructions).find()
                || hasTopicalWording(instructions)
                || wordsOf(instructions).stream().anyMatch(OTHER_ROUTE_WORDS::contains);
    }
}
