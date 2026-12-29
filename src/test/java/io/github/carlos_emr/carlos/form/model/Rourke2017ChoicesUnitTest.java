/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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

import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class Rourke2017ChoicesUnitTest {
    private static final String GROUP = "p1_breastFeeding1w";
    private static final String NO = GROUP + "No";
    private static final String HINT = GROUP + "NotDiscussed";
    private static final String VERSION = "__choiceHistoryVersion";
    private static final String CLEARED = "__clearedChoices";
    private static final String ID = "formId";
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
        if (id != null) props.setProperty(ID, id);
        if (cleared != null) props.setProperty(CLEARED, cleared);
        revision.preserveBooleanValues(props, _ -> source, FormRourke2017Constants.BOOLEAN_FIELD_NAMES,
                FormRourke2017Constants.BOOLEAN_FIELD_SUFFIXES);
        return revision;
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0})
    void storedUnansweredChoiceSuppressesDisplayDefaultsAndSurvivesAnUnrelatedEdit(Integer raw) {
        var old = source(HINT, raw);
        assertThat(old.toProperties()).containsEntry("__emptyChoices", GROUP).containsEntry(HINT, "")
                .doesNotContainKey(UNAVAILABLE);
        var revision = append(old, "5", "");
        assertThat(revision.getBooleanValueMap()).containsOnlyKeys(HINT);
        assertThat(revision.getBooleanValue(HINT)).isEqualTo(old.getBooleanValue(HINT));
    }

    private static FormRourke2017 submitDiscussionChoice(FormRourke2017 old, Properties post) {
        var revision = new FormRourke2017();
        revision.setDemographicNo(7);
        revision.createBooleanValueMapFromFormProperties(post);
        revision.preserveBooleanValues(post, _ -> old, FormRourke2017Constants.BOOLEAN_FIELD_NAMES,
                FormRourke2017Constants.BOOLEAN_FIELD_SUFFIXES);
        return revision;
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "1", "3", "2 "})
    void oldAndUnknownHandlersCannotTurnAHintIntoAnAnswer(String version) {
        var post = new Properties();
        post.setProperty(ID, "5");
        post.setProperty(HINT, "on");
        if (version != null) post.setProperty(VERSION, version);
        var absent = source(NAME, 1);
        var recorded = source(HINT, 1);
        var unanswered = source(HINT, null);
        var zero = source(HINT, 0);
        var other = source(NO, 1);
        for (boolean withClearList : new boolean[]{false, true}) {
            if (withClearList) post.setProperty(CLEARED, "");
            for (var old : List.of(absent, unanswered, zero, other)) {
                assertThatThrownBy(() -> submitDiscussionChoice(old, post)).isInstanceOf(StaleFormRevisionException.class);
            }
            assertThat(submitDiscussionChoice(recorded, post).getBooleanValue(HINT)).isTrue();
        }
        assertThat(absent.getBooleanValueMap()).containsOnlyKeys(NAME);
        assertThat(unanswered.getBooleanValue(HINT)).isNull();
        assertThat(zero.getBooleanValue(HINT)).isFalse();
        assertThat(other.getBooleanValue(NO)).isTrue();
    }

    @Test
    void confirmedChoicesRequireTheVersionAndClearListOnlyOnSavedVisits() {
        var post = new Properties();
        post.setProperty(HINT, "on");
        assertThat(submitDiscussionChoice(null, post).getBooleanValue(HINT)).isTrue();
        post.setProperty(ID, "5");
        post.setProperty(VERSION, "2");
        var old = source(HINT, null);
        assertThatThrownBy(() -> submitDiscussionChoice(old, post)).isInstanceOf(StaleFormRevisionException.class);
        post.setProperty(CLEARED, "");
        assertThat(submitDiscussionChoice(old, post).getBooleanValue(HINT)).isTrue();
        assertThat(old.getBooleanValue(HINT)).isNull();
        post.remove(VERSION);
        post.setProperty(HINT, "off");
        assertThat(submitDiscussionChoice(old, post).getBooleanValue(HINT)).isFalse();
    }

    @Test
    void omittedValuesSurviveWhileExplicitClearsAndPreviousFullPostsStillWork() {
        var recorded = source(NO, 1);
        assertThat(append(recorded, "5", "").getBooleanValue(NO)).isTrue();
        assertThat(append(recorded, "5", NO).getBooleanValueMap()).doesNotContainKey(NO);
        // A markerless omission alone cannot distinguish a deliberate clear from an unrendered choice.
        assertThatThrownBy(() -> append(recorded, "5")).isInstanceOf(StaleFormRevisionException.class);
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
    void aChoiceWithTheSameNameAsAnExistingScalarCannotOverwriteIt() {
        var original = source(NAME, 1);
        var fields = new Properties();
        fields.setProperty(NAME, "Recorded");

        original.projectBooleanValues(fields, new String[]{NAME}, new String[]{""});

        assertThat(fields).containsOnlyKeys(NAME).containsEntry(NAME, "Recorded");
        assertThat(original.getBooleanValue(NAME)).isTrue();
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
