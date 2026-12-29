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
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.eform.EFormChoiceState.InvalidChoiceStateException;

/**
 * Reads what an eForm page reports about its checkboxes and multiple selects.
 * {@code scripts/eform-choice-state.test.js} covers the page's side of the same format.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("fast")
@Tag("eform")
@DisplayName("eForm choice state")
class EFormChoiceStateUnitTest {

    @Test
    void shouldReadBoxesAndLists_fromThePagesArgument() throws Exception {
        EFormChoiceState state = EFormChoiceState.read(posted(
                "{\"boxes\":{\"standing\":\"01-1\",\"Vérifié\":\"0\",\"__proto__\":\"0\"},\"emptyLists\":[\"areas\"]}"));

        assertThat(state.boxes("standing")).isEqualTo("01-1");
        assertThat(state.boxes("Vérifié")).isEqualTo("0");
        assertThat(state.boxes("__proto__")).isEqualTo("0");
        assertThat(state.boxes("notReported")).isNull();
        assertThat(state.emptyLists()).containsExactly("areas");
    }

    @Test
    void shouldReportNothing_whenThePagePostedNothing() throws Exception {
        assertThat(EFormChoiceState.read(null)).isSameAs(EFormChoiceState.NONE);
        assertThat(EFormChoiceState.read(new String[0])).isSameAs(EFormChoiceState.NONE);
        assertThat(EFormChoiceState.NONE.boxes("any")).isNull();
        assertThat(EFormChoiceState.NONE.emptyLists()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "[]", "null", "{}", "{\"boxes\":{}}", "{\"boxes\":[],\"emptyLists\":[]}", "{\"boxes\":{},\"emptyLists\":{}}",
            "{\"boxes\":{\"FAKE-field\":\"\"},\"emptyLists\":[]}", "{\"boxes\":{\"FAKE-field\":\"2\"},\"emptyLists\":[]}",
            "{\"boxes\":{\"FAKE-field\":1},\"emptyLists\":[]}", "{\"boxes\":{\"FAKE-field\":null},\"emptyLists\":[]}",
            "{\"boxes\":{},\"emptyLists\":[1]}", "{\"boxes\":{},\"emptyLists\":[]} FAKE-field", "{\"boxes\":{\"FAKE-field\""})
    void shouldRefuseTheArgument_whenItIsNotWhatThePageWrites(String json) {
        assertThatExceptionOfType(InvalidChoiceStateException.class)
                .isThrownBy(() -> EFormChoiceState.read(posted(json)))
                .withMessageNotContaining("FAKE-field").withNoCause();
    }

    @Test
    void shouldRefuseTheArgument_whenItIsRepeatedTooLongOrNotBase64() {
        String valid = posted("{\"boxes\":{},\"emptyLists\":[]}")[0];
        assertThatExceptionOfType(InvalidChoiceStateException.class)
                .isThrownBy(() -> EFormChoiceState.read(new String[] {valid, valid}));
        assertThatExceptionOfType(InvalidChoiceStateException.class)
                .isThrownBy(() -> EFormChoiceState.read(new String[] {"A".repeat(EFormChoiceState.MAX_CHARS + 1)}));
        assertThatExceptionOfType(InvalidChoiceStateException.class)
                .isThrownBy(() -> EFormChoiceState.read(new String[] {"<b>FAKE</b>"}));
    }

    private static String[] posted(String json) {
        return new String[] {
                Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8))};
    }
}
