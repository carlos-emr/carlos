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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
        assertThat(RouteResolver.DEFAULT.resolve(text)).isEqualTo(route);
    }

    @ParameterizedTest(name = "{0} resolves to {1}")
    @CsvSource(delimiter = '|', value = {
        // Each pair writes the lower-ranked code first.
        "Use 1 OU SUPP daily             | SUPP",
        "Use 1 SUPP INH daily            | INH",
        "Use 1 INH TOP. daily            | TOP.",
        "Use 1 TOP. PATCH daily          | PATCH",
        "Use 1 IM SL daily               | SL",
        "Instill 1 drop OU OS daily      | OS",
        "Instill 1 drop OS O.U. daily    | O.U.",
        "Instill 1 drop O.U. O.S. daily  | O.S."
    })
    void shouldResolveRoute_forEveryAdjacentPairOfTheOrder(String text, String route) {
        assertThat(RouteResolver.DEFAULT.resolve(text)).isEqualTo(route);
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
        "Instill 1 drop in both eyes BID      | OU",
        // A single site abbreviation before punctuation is still the site; two are not.
        "Instill 1 drop OS, BID               | OS",
        "Instill 1 drop OS, OU, BID           | ''"
    })
    void shouldResolveRoute_forEndCodesExclusionsAndFallbacks(String text, String route) {
        assertThat(RouteResolver.DEFAULT.resolve(text)).isEqualTo(route);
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
        assertThat(RouteResolver.DEFAULT.namesRoute(text)).isEqualTo(named);
    }

    @Test
    void shouldMapWrittenEyeSite_toSiteCode() {
        assertThat(RouteResolver.DEFAULT.writtenEyeSite("1 drop in the right eye")).isEqualTo("OD");
        assertThat(RouteResolver.DEFAULT.writtenEyeSite("1 drop in each eye")).isEqualTo("OU");
        assertThat(RouteResolver.DEFAULT.writtenEyeSite("1 drop daily")).isEmpty();
    }
}
