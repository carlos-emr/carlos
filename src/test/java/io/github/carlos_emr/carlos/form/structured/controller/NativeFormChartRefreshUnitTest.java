/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.controller;

import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeAdapter;
import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.ChartRefresh;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class NativeFormChartRefreshUnitTest {
    private static final String VIEW = "formrourke2017complete";
    private static final String FORM = "Rourke2017";
    private static final String TOKEN = "a".repeat(64);
    private static final String PATCH = "nativePatch";

    private static Definition definition() {
        var bindings = new FormBindings("rourke-2017", "2017", List.of(), List.of(), List.of(), 2,
                List.of(FormBindings.Action.SAVE, FormBindings.Action.SAVE_EXIT), new FormBindings.Completion(0, 0));
        return new Definition(new RourkeAdapter().family(), VIEW, FORM, "formRourke2017", bindings,
                "digest", "title", "{}", Map.of(), "", List.of(VIEW));
    }

    private static Map<String, String> posted(String operation) {
        var result = new HashMap<String, String>();
        FormBindingParser.SUBMISSION_HEADERS.forEach(name -> result.put(name, ""));
        result.put("form_class", FORM);
        result.put("form_link", VIEW + ".jsp");
        result.put("formId", "17");
        result.put("submit", operation);
        result.put(PATCH, "{}");
        result.put(ChartRefresh.VERSION, TOKEN);
        return result;
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "exit"})
    void explicitManualConfirmationIsSeparateFromSparseAnswers(String operation) {
        var raw = posted(operation);
        var parameters = NativeFormController.saveFields(raw, definition(), false, true);
        assertThat(parameters).containsEntry(ChartRefresh.VERSION, TOKEN).doesNotContainKey(PATCH);
        assertThat(raw).containsEntry(PATCH, "{}");
        raw.remove(ChartRefresh.VERSION);
        assertThat(NativeFormController.saveFields(raw, definition(), false, true))
                .doesNotContainKey(ChartRefresh.VERSION);
    }

    @Test
    void missingMandatoryFieldsAreRejectedBeforeProcessingTheProposal() {
        var definition = definition();
        for (String key : FormBindingParser.SUBMISSION_HEADERS) {
            var raw = posted("save");
            raw.remove(key);
            assertThatThrownBy(() -> NativeFormController.saveFields(raw, definition, false, true))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void refusesAnUnacknowledgedOrMalformedRefresh() {
        var raw = posted("save");
        var definition = definition();
        assertThatThrownBy(() -> NativeFormController.saveFields(raw, definition, true, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NativeFormController.saveFields(raw, definition, false, false))
                .isInstanceOf(IllegalArgumentException.class);
        raw.put(ChartRefresh.VERSION, "malformed");
        assertThatThrownBy(() -> NativeFormController.saveFields(raw, definition, false, true))
                .isInstanceOf(IllegalArgumentException.class);
        raw.remove(ChartRefresh.VERSION);
        raw.put(PATCH, "{\"nativeChartRefresh\":\"" + TOKEN + "\"}");
        assertThatThrownBy(() -> NativeFormController.saveFields(raw, definition, false, true))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
