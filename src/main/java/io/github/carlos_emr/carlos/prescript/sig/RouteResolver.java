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
     * Returns the route written in route-normalized text, excluding the ambiguous {@code OD} (right
     * eye or once daily), which {@link ScheduleParser} resolves. A code that ends the text is taken
     * first; otherwise, of the codes followed by whitespace, the one first in the base parser's
     * priority order ({@code PO, SL, IM, SC, PATCH, TOP., INH, SUPP}), not the one written first.
     * Then the eye sites the lexer read in the text: the first as written, or no route when two
     * different sites are written ({@code OU} and {@code OS}). Written eye wording
     * ({@code right eye}) is the last fallback.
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
        String prioritized = firstByPriority(routeText);
        if (!prioritized.isEmpty()) {
            return prioritized;
        }
        if (!eyeSites.isEmpty()) {
            SigToken first = eyeSites.get(0);
            for (SigToken site : eyeSites) {
                if (!site.normalized().equals(first.normalized())) {
                    return "";
                }
            }
            return writtenWithFullStop(first, routeText);
        }
        return writtenEyeSite(routeText);
    }

    /**
     * The eye site as written, with a full stop written against it and closing it ({@code OU.} at
     * the end of a sentence), as the base parser saved it.
     */
    private static String writtenWithFullStop(SigToken site, String routeText) {
        int end = site.end();
        boolean fullStop = end < routeText.length() && routeText.charAt(end) == '.'
                && (end + 1 == routeText.length() || !isWordCharOrDot(routeText.charAt(end + 1)));
        return fullStop && site.text().indexOf('.') < 0 ? site.text() + "." : site.text();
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
