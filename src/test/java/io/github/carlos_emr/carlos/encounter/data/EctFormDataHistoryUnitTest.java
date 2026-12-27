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
package io.github.carlos_emr.carlos.encounter.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.encounter.data.EctFormData.Completion;
import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.RecordSummary;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@DisplayName("Saved forms for the older pages")
class EctFormDataHistoryUnitTest extends CarlosUnitTestBase {
    private final FakeForms site = new FakeForms();

    @BeforeEach
    void registerHistory() {
        site.register("FAKE visit", "/form/visit", "formVisit", 10);
        site.row("formVisit", 20, "2021-01-15");
        site.row("formVisit", 21, "2021-06-15");
        registerMock(FormHistory.class, site.history());
    }

    private PatientForm[] records() {
        return EctFormData.getPatientFormsFromLocalAndRemote(site.user, "7", "formVisit");
    }

    @Test
    void shouldListRecordsOfThisChart_withoutThoseOfMergedCharts() {
        site.merged.put(7, List.of(8));
        site.row(8, "formVisit", 22, "2021-09-15", "101", null);

        assertThat(records()).extracting(form -> form.formId).containsExactly(21, 20);
    }

    @Test
    void shouldPutTheHighestNumberFirst_forRecordsCreatedOnOneDay() {
        // The query of the original pages ordered by number, and its sort by creation day kept that order.
        site.rows.get("formVisit/7").add(created("2021-06-15", 22, "2021-08-01"));
        site.rows.get("formVisit/7").add(created("2021-06-15", 23, "2021-07-01"));

        assertThat(records()).extracting(form -> form.formId).containsExactly(23, 22, 21, 20);
    }

    private static RecordSummary created(String day, int number, String edited) {
        return new RecordSummary(new RecordRef("formVisit", number), null, FakeForms.day(day), FakeForms.day(edited), "101", null, "carlos", null, false);
    }

    @Test
    void shouldGiveNoRecords_whenNoneAreSaved() {
        site.rows.clear();

        assertThat(records()).isEmpty();
        assertThat(EctFormData.completion(site.user, "7", "formVisit")).isEqualTo(Completion.NO);
    }

    /** The number alone would name another row, so the storage goes with it. */
    @Test
    void shouldTellTheStorageOfEachNumber_whenAFormKeepsNewerRecordsItself() {
        site.readers.put("formVisit", site.install("visit"));
        site.saved("visit", "m-visit", 20, "2021-09-15");

        assertThat(records()).extracting(form -> form.table + " " + form.formId).containsExactly("visit 20", "formVisit 21", "formVisit 20");
        site.rows.clear();
        assertThat(EctFormData.completion(site.user, "7", "formVisit")).isEqualTo(Completion.YES);
    }

    /** A page that only links to the records keeps its link: the rows are there, whatever is wrong with the package. */
    @ParameterizedTest
    @EnumSource(value = HandlerState.class, names = {"MISSING", "INVALID", "UNREADABLE", "NOT_APPROVED"})
    void shouldStillListRecords_whenTheirPackageCannotBeUsed(HandlerState state) {
        if (state != HandlerState.MISSING) site.sourceProblems.put("formVisit", HandlerProblem.of(state, "visit", "FAKE visit", "FAKE two packages claim it"));

        assertThat(records()).extracting(form -> form.formId).containsExactly(21, 20);
        assertThat(EctFormData.completion(site.user, "7", "formVisit")).isEqualTo(Completion.YES);
    }

    @Test
    void shouldFail_whenRecordsCannotBeRead() {
        site.failures.put("formVisit", new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "FAKE"));

        assertThatThrownBy(this::records).isInstanceOf(HistoryUnavailable.class);
        assertThat(EctFormData.completion(site.user, "7", "formVisit")).isEqualTo(Completion.UNREADABLE);
    }

    /** A timeline without a word about it would look complete. A form that only cannot be opened leaves no gap in it. */
    @Test
    void shouldSayWhatIsMissingInTheTimeline_whenSomeRecordsCannotBeRead() {
        Instant before = Instant.now();
        site.describe("other");
        site.row("other", 5, "2021-01-01");
        site.failures.put("formVisit", new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "FAKE"));
        site.register("FAKE closed", "/form/closed", "form_other", 11);
        site.sourceProblems.put("other", HandlerProblem.of(HandlerState.INVALID, "closed", "FAKE closed", "FAKE"));
        site.engineFails = true;

        List<PatientForm> lines = EctFormData.getGroupedPatientFormsFromAllTables(site.user, 7);

        assertThat(lines.getFirst().isGap()).isFalse();
        List<PatientForm> gaps = lines.stream().filter(PatientForm::isGap).toList();
        assertThat(gaps).extracting(line -> line.formId).doesNotHaveDuplicates().hasSize(2);
        assertThat(gaps).extracting(line -> line.formName).allMatch(text -> text.contains("There may be records that are not listed."))
                .filteredOn(text -> text.startsWith("FAKE visit: ")).hasSize(1);
        assertThat(gaps).allSatisfy(line -> {
            assertThat(line.jsp).isEqualTo("/encounter/ViewFormlist?demographic_no=7");
            assertThat(line.edited.toInstant()).isAfterOrEqualTo(before.truncatedTo(ChronoUnit.MILLIS));
        });
    }

    @Test
    void shouldFail_whenTheUserMayNotSeeForms() {
        site.grants.remove("_form:r");

        assertThatThrownBy(this::records).isInstanceOf(SecurityException.class);
        assertThat(EctFormData.completion(site.user, "7", "formVisit")).isEqualTo(Completion.NO_ACCESS);
        assertThat(EctFormData.getGroupedPatientFormsFromAllTables(site.user, 7)).isEmpty();
    }

    @Test
    void shouldAnswerYes_whenARecordIsSaved() {
        assertThat(EctFormData.completion(site.user, "7", "formVisit")).isEqualTo(Completion.YES);
        assertThat(EctFormData.getGroupedPatientFormsFromAllTables(site.user, 7)).hasSize(2);
    }

    @Test
    void shouldAnswerYes_whenTheRecordStandsUnderAnEarlierNumber() {
        site.rows.clear();
        site.merged.put(7, List.of(8));
        site.row(8, "formVisit", 22, "2021-09-15", "101", null);

        assertThat(EctFormData.completion(site.user, "7", "formVisit")).isEqualTo(Completion.YES);

        site.locked.add(8);
        assertThat(EctFormData.completion(site.user, "7", "formVisit")).isNotEqualTo(Completion.NO).isEqualTo(Completion.WITHHELD);
    }

    /** By the rule of the author and by a right that the clinic asks for. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldNotAnswerNo_whenTheUserMayNotSeeTheRecord(boolean authorOnly) {
        site.describe("strict", new HistorySource.Access(authorOnly ? List.of() : List.of("_fakeExtra"), Set.of(), authorOnly), HistorySource.Listing.LISTED);
        assertThat(EctFormData.completion(site.user, "7", "strict")).isEqualTo(Completion.NO);

        site.row(7, "strict", 5, "2021-01-01", "999", null);
        assertThat(EctFormData.completion(site.user, "7", "strict")).isNotEqualTo(Completion.NO).isEqualTo(Completion.WITHHELD);
        if (!authorOnly) return;
        site.row(7, "strict", 6, "2021-01-02", "101", null);
        assertThat(EctFormData.completion(site.user, "7", "strict")).isEqualTo(Completion.YES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt-BR"})
    void shouldHaveASentence_forEveryAnswer(String language) {
        ResourceBundle texts = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language));

        assertThat(Completion.values()).extracting(answer -> texts.getString(answer.messageKey())).doesNotHaveDuplicates()
                .allSatisfy(text -> assertThat(text).isNotBlank());
    }
}
