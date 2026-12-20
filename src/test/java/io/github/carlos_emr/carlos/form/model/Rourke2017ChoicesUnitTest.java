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
package io.github.carlos_emr.carlos.form.model;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class Rourke2017ChoicesUnitTest {
    private static final String GROUP = "p1_breastFeeding1w";
    private static final String NO = GROUP + "No";
    private static final String NAME = "c_pName";
    private static final String UNAVAILABLE = "__unavailableChoices";

    private static FormRourke2017 source(String key, Integer raw) {
        var source = new FormRourke2017();
        source.setId(5);
        source.setDemographicNo(7);
        source.setC_pName("Recorded");
        var pk = new FormValuePK(source.getFormTable(), 5, key);
        source.getBooleanValueMap().put(key, FormBooleanValue.recorded(pk, raw));
        return source;
    }

    private static FormRourke2017 append(FormRourke2017 source, String id) {
        return append(source, id, null);
    }

    private static FormRourke2017 append(FormRourke2017 source, String id, String cleared) {
        var revision = new FormRourke2017();
        revision.setDemographicNo(7);
        var props = new Properties();
        if (id != null) props.setProperty("formId", id);
        if (cleared != null) props.setProperty("__clearedChoices", cleared);
        revision.preserveBooleanValues(props, _ -> source, FormRourke2017Constants.BOOLEAN_FIELD_NAMES,
                FormRourke2017Constants.BOOLEAN_FIELD_SUFFIXES);
        return revision;
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0})
    void storedUnansweredChoiceSuppressesDisplayDefaultsAndSurvivesAnUnrelatedEdit(Integer raw) {
        String hint = GROUP + "NotDiscussed";
        var old = source(hint, raw);
        assertThat(old.toProperties()).containsEntry("__emptyChoices", GROUP).containsEntry(hint, "")
                .doesNotContainKey(UNAVAILABLE);
        var revision = append(old, "5", "");
        assertThat(revision.getBooleanValueMap()).containsOnlyKeys(hint);
        assertThat(revision.getBooleanValue(hint)).isEqualTo(old.getBooleanValue(hint));
    }

    @Test
    void omittedValuesSurviveWhileExplicitClearsAndPreviousFullPostsStillWork() {
        var recorded = source(NO, 1);
        assertThat(append(recorded, "5", "").getBooleanValue(NO)).isTrue();
        assertThat(append(recorded, "5", NO).getBooleanValueMap()).doesNotContainKey(NO);
        assertThat(append(recorded, "5").getBooleanValueMap()).doesNotContainKey(NO);
        assertThat(append(source(NO, 0), "5", "").getBooleanValue(NO)).isFalse();
        String hidden = "p1_alcoholNotDiscussed";
        assertThat(append(source(hidden, 1), "5", "").getBooleanValue(hidden)).isTrue();
        assertThat(append(source(NAME, 1), "5", NAME).getBooleanValue(NAME)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "-1", "0"})
    void newFormsHaveNoPriorRevision(String id) {
        assertThat(append(null, id).getBooleanValueMap()).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, 1})
    void validAncillaryValuesStayInStorageOnly(Integer raw) {
        var old = source(NAME, raw);
        assertThat(old.toProperties()).containsEntry(NAME, "Recorded").doesNotContainKey(UNAVAILABLE);
        var copy = append(old, "5");
        assertThat(copy.getBooleanValueMap()).containsKey(NAME);
        assertThat(copy.getBooleanValue(NAME)).isEqualTo(old.getBooleanValue(NAME));
        assertThat(copy.getBooleanValueMap().get(NAME)).isNotSameAs(old.getBooleanValueMap().get(NAME));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 2, 127})
    void unsupportedCodesAreNeverInventedAnswers(int code) {
        var old = source(NO, code);
        assertThat(old.toProperties()).containsEntry(UNAVAILABLE, "true").containsEntry(NO, "")
                .containsEntry("__emptyChoices", GROUP).containsEntry("__unavailableFields", NO);
        assertThatThrownBy(() -> append(old, "5")).isInstanceOf(IllegalStateException.class);
        assertThat(old.getBooleanValue(NO)).isNull();
    }

    @Test
    void missingOrMismatchedRevisionCannotSupplyFlags() {
        var old = source(NO, 1);
        assertThatThrownBy(() -> append(null, "5")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> append(old, "7")).isInstanceOf(SecurityException.class);
        var invalid = source(NAME, 2);
        assertThat(invalid.toProperties()).containsEntry(NAME, "Recorded")
                .containsEntry(UNAVAILABLE, "true").doesNotContainKey("__unavailableFields");
    }
}
