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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link RouteResolver}: the written route chosen by the base parser's priority
 * order, and whether a step names a route at all.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("RouteResolver")
class RouteResolverUnitTest {

    @ParameterizedTest(name = "{0} resolves to {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab SL or PO q4h prn       | PO",
        "Inject 1 mL SC or IM weekly       | IM",
        "Insert 1 supp PO QHS              | PO",
        "Apply 1 patch SC weekly x 4 weeks | SC",
        "Take 1 tab PO BID                 | PO",
        "Take 1 tab BID                    | ''"
    })
    void shouldResolveRoute_byThePriorityChain(String text, String route) {
        assertThat(RouteResolver.DEFAULT.resolve(text, List.of())).isEqualTo(route);
    }

    @ParameterizedTest(name = "{0} resolves to {1}")
    @CsvSource(delimiter = '|', value = {
        // Each pair writes the lower-ranked code first.
        "Use 1 SUPP INH daily            | INH",
        "Use 1 INH TOP. daily            | TOP.",
        "Use 1 TOP. PATCH daily          | PATCH",
        "Use 1 IM SL daily               | SL"
    })
    void shouldResolveRoute_forEveryAdjacentPairOfTheOrder(String text, String route) {
        assertThat(RouteResolver.DEFAULT.resolve(text, List.of())).isEqualTo(route);
    }

    /**
     * The order the base parser tried the route codes in, with the eye sites {@code OU} and
     * {@code OS} left to the lexer's tokens: {@code OD} and {@code O.D.} stay last, and are never the
     * route here (the schedule parser decides between right eye and once daily).
     */
    @Test
    void shouldKeepTheBasePriorityOrder_forTheRouteCodesLeft() {
        assertThat(SigVocabulary.ROUTE_CODE_ALTERNATIVES).isEqualTo("PO|SL|IM|SC|PATCH|TOP\\.|INH|SUPP|O\\.D\\.|OD");
        String everyCode = "Use 1 OD O.D. SUPP INH TOP. PATCH SC IM SL PO daily";
        for (String expected : List.of("PO", "SL", "IM", "SC", "PATCH", "TOP.", "INH", "SUPP")) {
            assertThat(RouteResolver.DEFAULT.resolve(everyCode, List.of())).as(everyCode).isEqualTo(expected);
            everyCode = everyCode.replace(" " + expected + " ", " ");
        }
        assertThat(RouteResolver.DEFAULT.resolve(everyCode, List.of())).as(everyCode).isEmpty();
    }

    @ParameterizedTest(name = "{0} resolves to {1}")
    @CsvSource(delimiter = '|', value = {
        // A route code outranks an eye site; an eye site outranks written eye wording.
        "Use 1 OU SUPP daily               | SUPP",
        "Instill 1 drop OU in right eye    | OU",
        "Instill 1 drop OS BID             | OS",
        "Instill 1 drop o.u. BID           | o.u.",
        // A site that ends the text is the end code; between spaces the base parser's order ranks
        // O.S., O.U., OS, OU, whichever is written first.
        "Instill 1 drop OU BID, OU         | OU",
        "Instill 1 drop OU OS daily        | OS",
        "Instill 1 drop OS O.U. daily      | O.U.",
        "Instill 1 drop O.U. O.S. daily    | O.S.",
        // Otherwise the one site that stands alone; two standing sites, even the same one, give none.
        "Instill 1 drop OS, BID            | OS",
        "Instill 1 drop OS. BID            | OS.",
        "Instill 1 drop OS, OU, BID        | ''",
        "Instill 1 drop OS, OS, BID        | ''",
        "Instill 1 drop OS.. BID           | ''"
    })
    void shouldResolveEyeSite_fromTheLexersTokens(String text, String route) {
        assertThat(RouteResolver.DEFAULT.resolve(text, eyeSites(text))).isEqualTo(route);
    }

    @Test
    void shouldSaveNoEyeSite_whenTheLexerReadNone() {
        String text = "Take 1 tab BID ou as directed";

        assertThat(eyeSites(text)).isNotEmpty();
        assertThat(RouteResolver.DEFAULT.resolve(text, List.of())).isEmpty();
        assertThat(RouteResolver.DEFAULT.namesRoute(text, List.of())).isFalse();
        assertThat(RouteResolver.DEFAULT.namesRoute(text, eyeSites(text))).isTrue();
    }

    /** The eye sites the lexer reads in {@code text} on an eye product. */
    private static List<SigToken> eyeSites(String text) {
        return SigLexer.DEFAULT.tokenize(text, new LexContext(true, true, false)).stream()
                .filter(token -> token.kind() == SigToken.Kind.EYE_SITE).toList();
    }

    @ParameterizedTest(name = "{0} resolves to {1}")
    @CsvSource(delimiter = '|', value = {
        // A code that ends the text wins over any code followed by whitespace.
        "Take 1 tab PO then SL                | SL",
        // OD is never read here: the schedule parser decides between right eye and once daily.
        "Instill 1 drop OD BID                | ''",
        "Instill 1 drop O.D. SC BID           | SC",
        // The case written is the case returned.
        "Take 1 tab po bid                    | po",
        "Instill 1 drop in the left eye BID   | OS",
        "Instill 1 drop in both eyes BID      | OU"
    })
    void shouldResolveRoute_forEndCodesExclusionsAndFallbacks(String text, String route) {
        assertThat(RouteResolver.DEFAULT.resolve(text, List.of())).isEqualTo(route);
    }

    @ParameterizedTest(name = "{0} names a route: {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab PO BID              | true",
        "Take 1 tab by mouth BID        | true",
        "Instill 1 drop in right eye    | true",
        "Instill 1 drop OD BID          | true",
        "Apply to affected area BID     | true",
        "Take 1 tab BID                 | false"
    })
    void shouldReportNamedRoute_forRouteCodesAndWords(String text, boolean named) {
        assertThat(RouteResolver.DEFAULT.namesRoute(text, List.of())).isEqualTo(named);
    }

    @Test
    void shouldMapWrittenEyeSite_toSiteCode() {
        assertThat(RouteResolver.DEFAULT.writtenEyeSite("1 drop in the right eye")).isEqualTo("OD");
        assertThat(RouteResolver.DEFAULT.writtenEyeSite("1 drop in each eye")).isEqualTo("OU");
        assertThat(RouteResolver.DEFAULT.writtenEyeSite("1 drop daily")).isEmpty();
    }
}
