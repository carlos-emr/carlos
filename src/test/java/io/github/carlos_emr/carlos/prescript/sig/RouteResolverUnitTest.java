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
 * Unit tests for {@link RouteResolver}: the route that is saved with a prescription.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("RouteResolver: the saved route")
class RouteResolverUnitTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab PO BID              | PO",
        "Take 1 tab po bid              | po",
        "Take 1 tab p.o. BID            | PO",
        "Take 1 tab per os BID          | PO",
        "Take 1 tab SL q4h prn          | SL",
        "Inject 1 mL im weekly          | im",
        "Inject 1 mL SC weekly          | SC",
        "Apply 1 patch daily            | patch",
        "Insert 1 supp QHS              | supp",
        "Apply top. BID                 | top.",
        "Apply on top BID               | ''",
        "2 puffs INH BID                | INH",
        "Take 1 tab BID                 | ''",
        "Take 1 tab by mouth BID        | ''",
        "Take 1 tab by mouth OD x 7 days | PO"})
    void shouldSaveATypedAbbreviation_asItWasTyped(String directions, String route) {
        assertThat(route(directions, "")).isEqualTo(route);
    }

    /** With two routes in one direction, the first of this order is saved, as in the releases before. */
    @Test
    void shouldFollowOneOrder_whenTwoRoutesAreWritten() {
        List<String> order = List.of("PO", "SL", "IM", "SC", "INH");
        for (int first = 0; first < order.size(); first++) {
            for (int second = first + 1; second < order.size(); second++) {
                String directions = "Use 1 " + order.get(second) + " " + order.get(first) + " daily";
                assertThat(route(directions, "")).as(directions).isEqualTo(order.get(first));
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1 tab SL BID x 7 days then 1 tab PO daily x 7 days | '' | BID | 21",
        "1 tab PO BID x 7 days then 1 tab SL daily x 7 days | '' | BID | 21",
        "1 tab SL now then 1 tab PO daily x 7 days          | '' | ''  | 8",
        "1 tab SL now then 1 tab SL daily x 7 days          | SL | OD  | 8"
    })
    void shouldNotCombineRoutesFromDifferentSteps(String text, String route, String frequency, int quantity) {
        ParsedSig answer = SigParser.parse(text, ProductContext.ofForm("TABLET"));
        assertThat(answer.route()).isEqualTo(route);
        assertThat(answer.frequencyCode()).isEqualTo(frequency);
        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
    }

    @Test
    void shouldPreferTheRoute_whenTheUnitCouldBeOneToo() {
        assertThat(route("Insert 1 supp PO QHS", "")).isEqualTo("PO");
        assertThat(route("Apply 1 patch SC weekly", "")).isEqualTo("SC");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "1 drop OU BID                              | OU",
        "1 drop ou BID                              | ou",
        "1 drop OS BID                              | OS",
        "1 drop in the left eye BID                 | OS",
        "1 drop in the right eye BID                | OD",
        "1 drop in both eyes BID                    | OU",
        "1 drop in each eye BID                     | OU",
        "1 drop in the affected eyes BID            | OU",
        "1 drop right eye and 1 drop left eye BID   | OU",
        "1 drop in the affected eye BID             | ''",
        "1 drop OD x 7 days                         | ''",
        "1 drop OD BID x 7 days                     | OD",
        "1 drop right eye and 2 drops left eye BID  | ''",
        "2 drops in each ear BID                    | ''",
        "1 drop BID x 7 days, not in the left eye   | ''"})
    void shouldSaveTheTreatedEye_whenItIsCertain(String directions, String route) {
        assertThat(route(directions, "OPHTHALMIC SOLUTION")).isEqualTo(route);
    }

    /** {@code os} beside a tablet is the Latin word for mouth, and nobody puts a tablet in both eyes. */
    @ParameterizedTest(name = "{0}")
    @CsvSource({"Take 1 tab OS BID x 7 days", "Take 1 tab OU BID x 7 days", "Take 1 tab in the left eye BID x 7 days"})
    void shouldSaveNoEye_forATablet(String directions) {
        assertThat(route(directions, "TABLET")).isEmpty();
    }

    @Test
    void shouldWithholdQuantity_whenDropOrSpraySiteContradictsPoRouteOrOrganProduct() {
        ParsedSig earPo = SigParser.parse("2 drops AD PO BID x 7 days", ProductContext.ofForm("OTIC SOLUTION"));
        assertThat(earPo.suggestedQuantity()).isZero();
        assertThat(earPo.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);

        ParsedSig nasalPo = SigParser.parse("1 spray each nostril PO BID x 7 days",
                ProductContext.ofForm("NASAL SPRAY"));
        assertThat(nasalPo.suggestedQuantity()).isZero();
        assertThat(nasalPo.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);

        ParsedSig nostrilOnEye = SigParser.parse("1 drop in each nostril BID x 7 days",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));
        assertThat(nostrilOnEye.suggestedQuantity()).isZero();
        assertThat(nostrilOnEye.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);

        ParsedSig nostrilOnEar = SigParser.parse("1 drop in each nostril BID x 7 days",
                ProductContext.ofForm("OTIC SOLUTION"));
        assertThat(nostrilOnEar.suggestedQuantity()).isZero();
        assertThat(nostrilOnEar.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);
    }

    private static String route(String directions, String form) {
        return SigParser.parse(directions, ProductContext.ofForm(form)).route();
    }
}
