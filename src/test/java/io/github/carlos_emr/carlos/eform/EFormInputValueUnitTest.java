/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;

import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Pins which values {@link EFormInputValue} says an input shows. Every row was read from Chromium,
 * by setting the {@code value} attribute of such an input and comparing its {@code value} property.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("fast")
@Tag("eform")
@DisplayName("Values an eForm input shows")
class EFormInputValueUnitTest {

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "number,5", "number,05", "number,.5", "number,-.5", "number,-0", "number,1.50", "number,1e3", "number,1E+3",
            "time,00:00", "time,23:59", "time,10:30:00", "time,10:30:15.123",
            "datetime-local,2026-12-07T10:30", "datetime-local,2026-12-07T10:30:15", "datetime-local,2026-12-07T10:30:15.5",
            "datetime-local,2026-12-07T10:30:00.5",
            "date,2024-02-29", "date,0001-01-01", "month,2026-12", "month,0001-01",
            "week,2026-W01", "week,2026-W53", "week,2020-W53", "week,0001-W01",
            "email,a@b", "email,not an address", "url,https://example.org", "url,not an address",
            "tel,' 416-555-0100 '", "search,' term '", "text,' free text '", "hidden,anything",
            "number,''", "time,''", "datetime-local,''", "date,''", "month,''", "week,''", "email,''", "url,''", "tel,''"
    })
    void shouldSayShown_whenTheBrowserKeepsTheValue(String type, String value) {
        assertThat(EFormInputValue.isShown(input(type, ""), type, value)).isTrue();
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "number,1.", "number,+5", "number,1e400", "number,' 5'", "number,'5 '", "number,abc", "number,'1,5'",
            "number,0x10", "number,NaN", "number,5 mg", "number,\u0665",
            "time,24:00", "time,9:30", "time,'10:30 '", "time,23:59:60", "time,10:30:15.1234",
            "datetime-local,2026-12-07 10:30", "datetime-local,2026-12-07T10:30:00", "datetime-local,2026-12-07T10:30:15.500",
            "datetime-local,2026-12-07T10:30:00.000", "datetime-local,2026-02-30T10:30", "datetime-local,2026-12-07",
            "datetime-local,2026-12-07T10:30Z", "datetime-local,0000-01-01T00:00",
            "date,2026-02-30", "date,2026-2-03", "date,0000-01-01", "date,07/12/2026",
            "month,2026-13", "month,2026-1", "month,2026-00", "month,0000-01",
            "week,2025-W53", "week,2026-W00", "week,2026-w05", "week,2026W05", "week,0000-W01",
            "email,' a@b '", "url,' https://example.org'"
    })
    void shouldSayNotShown_whenTheBrowserDropsOrTrimsTheValue(String type, String value) {
        assertThat(EFormInputValue.isShown(input(type, ""), type, value)).isFalse();
    }

    @ParameterizedTest(name = "[{0}] {1}: {2}")
    @CsvSource({
            "'',0,true", "'',100,true", "'',5.5,true", "'',-1,false", "'',101,false", "'','',false", "'',abc,false",
            "min=5 max=20 step=2.5,5,true", "min=5 max=20 step=2.5,7.5,true", "min=5 max=20 step=2.5,20,true",
            "min=5 max=20 step=2.5,6,false", "min=5 max=20 step=2.5,21,false", "min=5 max=20 step=2.5,4,false",
            "min=0 max=1 step=0.1,0.3,true", "min=0 max=1 step=0.1,0.35,false",
            "min=-10 max=10 step=5,-5,true", "min=-10 max=10 step=5,-4,false",
            "min=0 step=any,5.25,true", "min=0 step=ANY,5.25,true", "min=0 step=0,3,true", "min=0 step=0,3.5,false",
            "min=50 max=10,50,true", "min=50 max=10,25,false", "min=abc max=xyz,70,true"
    })
    void shouldFollowTheLimitsOfTheSlider_whenAValueIsSetOnIt(String attributes, String value, boolean shown) {
        assertThat(EFormInputValue.isShown(input("range", attributes), "range", value)).isEqualTo(shown);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e-999999999", "-1e-999999999", "0e999999999"})
    void shouldAnswerAtOnce_whenANumberHasAnExtremeExponent(String value) {
        assertThat(EFormInputValue.isShown(input("number", ""), "number", value)).isTrue();
        assertThat(EFormInputValue.isShown(input("range", "min=0"), "range", value)).isTrue();
    }

    private static Element input(String type, String attributes) {
        Element input = new Element("input").attr("type", type);
        for (String attribute : attributes.isEmpty() ? new String[0] : attributes.split(" ")) {
            input.attr(attribute.substring(0, attribute.indexOf('=')), attribute.substring(attribute.indexOf('=') + 1));
        }
        return input;
    }
}
