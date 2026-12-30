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
package io.github.carlos_emr.carlos.form.engine.history;

import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.CHART;
import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.FREE;
import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.springframework.mock.web.MockHttpSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@DisplayName("Saved forms of a chart")
class ChartHistoryUnitTest {
    private final FakeForms site = new FakeForms();

    @ParameterizedTest
    @EnumSource(ChartOpening.class)
    void shouldScanOnceAndRefreshIndependently_whenBothPanelsOpen(ChartOpening first) {
        var second = first == ChartOpening.TIMELINE ? ChartOpening.SIDEBAR : ChartOpening.TIMELINE;
        var history = site.history();
        site.user.setSession(new MockHttpSession());
        String opening = UUID.randomUUID().toString();
        for (String source : List.of("form", "formGrowth0_36")) {
            site.describe(source);
            site.row(source, 99, "2020-01-01");
            site.row(source, 5, "2020-01-02");
            site.row(source, 7, "2020-01-02");
        }
        site.describe("optional");
        site.failures.put("optional", new StorageMismatch(StorageMismatch.Reason.RELATION_MISSING, "form_optional"));
        ChartForms one = first.read(opening, () -> history.chart(site.user, CHART));
        ChartForms two = second.read(opening, () -> history.chart(site.user, CHART));
        assertThat(site.asked).containsExactly(Set.of("form", "formGrowth0_36", "optional"));
        assertThat(two.gaps()).isEmpty();
        assertThat(refs(two)).isEqualTo(refs(one)).hasSize(6);
        assertThat(two.started()).extracting(entry -> entry.ref().id()).containsExactly(7, 7);

        site.row("form", 1, "2020-01-03");
        assertThat(history.chart(site.user, CHART).records().getFirst().ref().id()).isEqualTo(1);
        second.read(opening, () -> history.chart(site.user, CHART));
        assertThat(site.asked).hasSize(3);
    }

    @Test
    void shouldPerformOneRead_whenInitialRequestsRace() throws Exception {
        String opening = UUID.randomUUID().toString();
        var scans = new ChartOpening.Scans();
        site.user.setSession(new MockHttpSession());
        var start = new CyclicBarrier(2);
        var directory = org.mockito.Mockito.mock(RecordDirectory.class);
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var requests = java.util.Arrays.stream(ChartOpening.values()).map(panel -> threads.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return panel.read(opening, () -> scans.read(site.user, CHART, CHART, List.of(), directory));
            })).toList();
            for (var request : requests) assertThat(request.get(10, TimeUnit.SECONDS)).isEmpty();
        }
        org.mockito.Mockito.verify(directory).chartRecords(List.of(), CHART);
    }

    @Test
    void shouldRecheckAccessAndIsolateReads_whenOpeningIsReused() {
        var history = site.history();
        String opening = UUID.randomUUID().toString();
        site.user.setSession(new MockHttpSession());
        site.describe("visit");
        site.row("visit", 1, "2020-01-01");
        ChartOpening.TIMELINE.read(opening, () -> history.chart(site.user, CHART));
        site.locked.add(CHART);
        assertThatThrownBy(() -> ChartOpening.SIDEBAR.read(opening, () -> history.chart(site.user, CHART)))
                .isInstanceOf(SecurityException.class);
        site.locked.clear();
        assertThat(ChartOpening.SIDEBAR.read(opening, () -> history.chart(site.user, 88)).records()).isEmpty();
        site.user.setSession(new MockHttpSession());
        ChartOpening.SIDEBAR.read(opening, () -> history.chart(site.user, CHART));
        assertThat(site.asked).hasSize(3);
    }

    private static List<String> refs(ChartForms forms) {
        return forms.records().stream().map(entry -> entry.ref().source() + ' ' + entry.ref().id()).toList();
    }

    private static List<HandlerState> states(ChartForms forms) {
        return forms.records().stream().map(entry -> entry.problem() == null ? HandlerState.AVAILABLE : entry.problem().state()).toList();
    }

    private static List<String> labels(ChartForms forms) {
        return forms.offered().stream().map(ChartForms.Offer::label).toList();
    }

    @Nested
    @DisplayName("Forms that nothing opens")
    class Missing {
        @Test
        void shouldShowNothing_whenNoFormAndNoRecordExists() {
            site.describe("a");

            assertThat(site.chart()).isEqualTo(new ChartForms(List.of(), List.of(), List.of()));
        }

        @Test
        void shouldKeepRecordsVisible_whenNoFormWasEverInstalled() {
            site.describe("a");
            site.row("a", 3, "2020-01-03");
            site.row("a", 5, "2020-02-03");

            ChartForms chart = site.chart();

            assertThat(refs(chart)).containsExactly("a 5", "a 3");
            assertThat(states(chart)).containsExactly(HandlerState.MISSING, HandlerState.MISSING);
            assertThat(chart.records()).extracting(HistoryEntry::latest).containsExactly(true, false);
            assertThat(chart.records().getFirst()).satisfies(entry -> {
                assertThat(entry.formId()).isNull();
                assertThat(entry.label()).isEqualTo("FAKE history a");
                assertThat(entry.url()).isEqualTo("/form/native?source=a&demographic_no=7&formId=5");
                assertThat(entry.problem().clinical()).contains("The saved record is kept");
                assertThat(entry.problem().label()).isEqualTo("FAKE history a");
            });
            assertThat(chart.problems()).isEmpty();
            assertThat(chart.offered()).isEmpty();
        }

        @Test
        void shouldUseReaderLanguage_forTheExplanation() {
            site.describe("a");
            site.row("a", 3, "2020-01-03");
            site.user.setLocale(Locale.CANADA_FRENCH);

            assertThat(site.chart().records().getFirst().problem().clinical()).contains("La fiche enregistrée est conservée");
        }

        @Test
        void shouldUseBuiltInReader_whenCarlosStillHasOne() {
            site.describe("a");
            site.register("FAKE & name", "../form/formalpha.jsp?demographic_no=", "form_a", 0);
            site.row("a", 3, "2020-01-03");

            HistoryEntry record = site.chart().records().getFirst();

            assertThat(record.problem()).isNull();
            assertThat(record.label()).isEqualTo("FAKE & name");
            assertThat(record.url()).isEqualTo("/form/forwardshortcutname?formname=FAKE+%26+name&demographic_no=7&formId=3");
        }

        @Test
        void shouldNotFallBackToBuiltInReader_whenTheInstalledFormIsDamaged() {
            site.describe("a");
            site.register("FAKE name", "../form/formalpha.jsp?demographic_no=", "form_a", 4);
            site.sourceProblems.put("a", HandlerProblem.of(HandlerState.UNREADABLE, "map", "FAKE map", "layout.json"));
            site.row("a", 3, "2020-01-03");

            ChartForms chart = site.chart();

            assertThat(states(chart)).containsExactly(HandlerState.UNREADABLE);
            assertThat(chart.offered()).isEmpty();
            assertThat(chart.problems()).extracting(HandlerProblem::state, HandlerProblem::label).containsExactly(
                    org.assertj.core.groups.Tuple.tuple(HandlerState.UNREADABLE, "FAKE name"));
        }

        @Test
        void shouldListRegisteredRelation_whenTheInventoryDoesNotDescribeIt() {
            site.register("FAKE name", "../form/none.jsp?demographic_no=", "formUndescribed", 0);
            site.row("formUndescribed", 3, "2020-01-03");

            ChartForms chart = site.chart();

            assertThat(refs(chart)).containsExactly("formUndescribed 3");
            assertThat(chart.records().getFirst().label()).isEqualTo("FAKE name");
        }

        @Test
        void shouldKeepRecords_whenTheRegisteredNameWasRemoved() {
            site.describe("a");
            site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
            site.row("a", 3, "2020-01-03");
            site.register("FAKE own name", "/form/map?demographic_no=", "form_a", 1);
            assertThat(site.chart().records().getFirst().label()).isEqualTo("FAKE own name");

            site.registered.clear();

            assertThat(site.chart().records().getFirst()).satisfies(entry -> {
                assertThat(entry.label()).isEqualTo("FAKE map");
                assertThat(entry.problem()).isNull();
            });
        }

        @ParameterizedTest
        @EnumSource(value = HandlerState.class, names = {"AVAILABLE", "STORAGE_MISMATCH", "STORAGE_UNAVAILABLE"}, mode = EnumSource.Mode.EXCLUDE)
        void shouldTellTheExactState_ofTheFormOfARecord(HandlerState state) {
            site.describe("a");
            site.sourceProblems.put("a", HandlerProblem.of(state, "map", "FAKE map", "x"));
            site.formProblems.put("note", HandlerProblem.of(state, "note", "FAKE note", "x"));
            site.labels.put("note", "FAKE stored note");
            site.row("a", 1, "2020-01-01");
            site.saved("note", "m-note", 1, "2020-01-02");
            site.install("other");
            site.saved("other", "m-other", 1, "2020-01-03");

            ChartForms chart = site.chart();

            assertThat(states(chart)).containsExactly(HandlerState.AVAILABLE, state, state);
            assertThat(chart.records()).extracting(HistoryEntry::label).containsExactly("FAKE other", "FAKE stored note", "FAKE history a");
            assertThat(labels(chart)).containsExactly("FAKE other");
        }
    }

    @Nested
    @DisplayName("Releases")
    class Releases {
        @Test
        void shouldBlockOnlyTheMissingRelease_whenOthersAreInstalled() {
            site.install("note");
            site.releases.put("m-1", FakeForms.plan("note", "m-1", null, FREE, entry("note", "FAKE note", true, 1)));
            site.saved("note", "m-1", 1, "2020-01-01");
            site.saved("note", "m-2", 2, "2020-01-02");
            site.saved("note", "m-note", 3, "2020-01-03");

            assertThat(states(site.chart())).containsExactly(HandlerState.AVAILABLE, HandlerState.RELEASE_MISSING, HandlerState.AVAILABLE);
        }

        @Test
        void shouldMarkTheUnavailableRecordAsLatest_whenOnlyTheNewestReleaseIsMissing() {
            site.install("note");
            site.saved("note", "m-note", 1, "2020-01-01");
            site.saved("note", "m-new", 2, "2020-01-02");

            ChartForms chart = site.chart();

            assertThat(chart.records()).extracting(entry -> entry.ref().id(), HistoryEntry::latest).containsExactly(
                    org.assertj.core.groups.Tuple.tuple(2, true), org.assertj.core.groups.Tuple.tuple(1, false));
            assertThat(chart.records().getFirst().url()).isEqualTo("/form/native?form=note&source=note&demographic_no=7&formId=2");
        }

        @Test
        void shouldAddressTheSource_whenItIsNotTheOwnNumberingOfTheForm() {
            site.describe("a");
            site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
            site.row("a", 1, "2020-01-01");
            site.saved("map", "m-map", 1, "2020-01-02");

            assertThat(site.chart().records()).extracting(HistoryEntry::url).containsExactly(
                    "/form/native?form=map&source=map&demographic_no=7&formId=1", "/form/native?form=map&source=a&demographic_no=7&formId=1");
        }

        @Test
        void shouldListARecordOnce_whenBothBackendsReportIt() {
            site.describe("a");
            site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
            site.row("a", 9, "2020-01-01");
            site.saved(new RecordRef("a", 9), "map", "m-map", "2020-01-01", "101");

            assertThat(refs(site.chart())).containsExactly("a 9");
        }

        /** The catalogue takes a refused package out of the active ones and names the reason for its sources. */
        @Test
        void shouldExplainTheRefusal_whenTheSiteDidNotApproveTheForm() {
            site.describe("a");
            site.sourceProblems.put("a", HandlerProblem.of(HandlerState.NOT_APPROVED, "map", "FAKE map", "FAKE operation"));
            site.row("a", 9, "2020-01-01");

            assertThat(states(site.chart())).containsExactly(HandlerState.NOT_APPROVED);
        }

        @Test
        void shouldNotUseAForm_whenItsSourceIsNotGranted() {
            site.describe("a");
            site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
            site.granted.clear();
            site.row("a", 9, "2020-01-01");

            assertThat(states(site.chart())).containsExactly(HandlerState.MISSING);
            assertThat(site.chart().records().getFirst().formId()).isNull();
        }
    }

    @Nested
    @DisplayName("Order")
    class Order {
        @Test
        void shouldGiveOneOrder_forEveryOrderOfTheInput() {
            site.describe("a");
            site.describe("b");
            site.row("a", 1, "2020-01-01");
            site.row("a", 2, "2020-01-01");
            site.row("a", 3, null);
            site.row("a", 4, null);
            site.row("b", 1, "2020-01-01");
            site.row("b", 2, "2021-01-01");
            Random random = new Random(3);
            for (int run = 0; run < 20; run++) {
                site.rows.values().forEach(rows -> Collections.shuffle(rows, random));
                Collections.shuffle(site.inventory, random);
                assertThat(refs(site.chart())).containsExactly("b 2", "a 2", "a 1", "b 1", "a 4", "a 3");
            }
        }

        /** An import with a wrong clock, or the hour that the autumn repeats: the corrected record must not come back. */
        @Test
        void shouldFollowTheLedger_whenARevisionHasAnEarlierDate() {
            site.describe("a");
            site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
            site.row("a", 900, "2027-01-05");
            site.row("a", 901, "2026-12-22");
            site.row("a", 899, "2026-12-23");
            site.latest.add(new RecordRef("a", 901));

            ChartForms chart = site.chart();

            assertThat(refs(chart)).containsExactly("a 901", "a 900", "a 899");
            assertThat(chart.records()).extracting(HistoryEntry::latest).containsExactly(true, false, false);
            assertThat(refs(new ChartForms(List.of(), chart.started(), List.of()))).containsExactly("a 901");
        }

        @Test
        void shouldTakeTheLastOneByDate_amongRecordsThatNothingContinues() {
            site.describe("a");
            site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
            site.row("a", 1, "2027-01-01");
            site.row("a", 2, "2026-01-01");
            site.saved("map", "m-map", 3, "2026-02-01");
            site.saved("map", "m-map", 4, "2026-02-02");
            site.saved("map", "m-map", 5, "2026-02-03");
            site.latest.addAll(List.of(new RecordRef("a", 2), new RecordRef("map", 3), new RecordRef("map", 4)));

            assertThat(refs(site.chart())).containsExactly("map 4", "a 1", "map 5", "map 3", "a 2");
            assertThat(site.chart().records()).extracting(HistoryEntry::latest).containsExactly(true, false, false, false, false);
        }

        @Test
        void shouldMarkNoRecord_whenAnotherFormContinuesIt() {
            site.describe("a");
            site.install("note", null, FREE, entry("note", "FAKE note", true, 1));
            site.row("a", 1, "2027-01-01");
            site.row(CHART, "a", 2, "2026-01-01", "101", "m-gone");
            site.latest.add(new RecordRef("a", 2));
            site.releaseProblems.put("m-gone", HandlerProblem.of(HandlerState.REVOKED, "note", "FAKE note", "x"));

            assertThat(site.chart().records()).extracting(entry -> entry.ref().id(), HistoryEntry::form, HistoryEntry::latest)
                    .containsExactly(tuple(1, "a", false), tuple(2, "note", true));
        }

        @Test
        void shouldAskForAllSourcesAtOnce_whenTheSiteHasMany() {
            for (int i = 0; i < 150; i++) site.describe("s" + i);
            site.row("s149", 1, "2020-01-01");

            assertThat(refs(site.chart())).containsExactly("s149 1");
            assertThat(site.asked).hasSize(1);
            assertThat(site.asked.getFirst()).hasSize(150);
        }
    }

    @Nested
    @DisplayName("Failures")
    class Failures {
        @Test
        void shouldKeepOtherSources_whenOneCannotBeRead() {
            site.describe("a");
            site.describe("b");
            site.row("b", 1, "2020-01-01");
            site.failures.put("a", new StorageMismatch(StorageMismatch.Reason.COLUMN_MISSING, "formEdited"));

            ChartForms chart = site.chart();

            assertThat(refs(chart)).containsExactly("b 1");
            assertThat(chart.problems()).singleElement().satisfies(problem -> {
                assertThat(problem.state()).isEqualTo(HandlerState.STORAGE_MISMATCH);
                assertThat(problem.label()).isEqualTo("FAKE history a");
                assertThat(problem.detail()).isEqualTo("a: COLUMN_MISSING formEdited");
                assertThat(problem.clinical()).contains("may not be listed").doesNotContain("formEdited");
            });
        }

        @Test
        void shouldThrow_whenRecordsOfAnUnreadableSourceAreAskedFor() {
            site.describe("a");
            site.failures.put("a", new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "timeout"));

            HistoryUnavailable refused = catchThrowableOfType(HistoryUnavailable.class, () -> site.history().records(site.user, CHART, "a"));

            assertThat(refused.problem().state()).isEqualTo(HandlerState.STORAGE_UNAVAILABLE);
        }

        @Test
        void shouldReadNoRelation_whenTheInventoryIsUnavailable() {
            site.register("FAKE name", "../form/formalpha.jsp?demographic_no=", "formUndescribed", 0);
            site.row("formUndescribed", 1, "2020-01-01");
            site.install("note");
            site.saved("note", "m-note", 1, "2020-01-01");
            site.saved(new RecordRef("a", 4), "map", "m-map", "2020-01-01", "101");
            site.inventoryFails = true;

            ChartForms chart = site.chart();

            assertThat(refs(chart)).containsExactly("note 1");
            assertThat(chart.problems()).extracting(HandlerProblem::state).containsExactly(HandlerState.STORAGE_UNAVAILABLE);
        }

        @Test
        void shouldKeepRelations_whenTheEngineTablesAreUnavailable() {
            site.describe("a");
            site.row("a", 1, "2020-01-01");
            site.engineFails = true;

            ChartForms chart = site.chart();

            assertThat(refs(chart)).containsExactly("a 1");
            assertThat(chart.problems()).extracting(HandlerProblem::detail).containsExactly("engine records");
        }

        @Test
        void shouldMentionAMissingRelation_onlyWhenTheSiteUsesIt() {
            site.describe("a");
            site.failures.put("a", new StorageMismatch(StorageMismatch.Reason.RELATION_MISSING, "form_a"));
            assertThat(site.chart().problems()).isEmpty();

            site.register("FAKE name", "../form/none.jsp", "form_a", 0);

            assertThat(site.chart().problems()).extracting(HandlerProblem::label).containsExactly("FAKE name");
        }

        @Test
        void shouldNotOfferTheForm_whenItsStorageDoesNotMatch() {
            site.install("note");
            site.install("other");
            site.unverified.put("note", new StorageMismatch(StorageMismatch.Reason.ENGINE, "MyISAM"));
            site.saved("note", "m-note", 1, "2020-01-01");

            ChartForms chart = site.chart();

            assertThat(labels(chart)).containsExactly("FAKE other");
            assertThat(chart.problems()).extracting(HandlerProblem::label, HandlerProblem::state).containsExactly(
                    org.assertj.core.groups.Tuple.tuple("FAKE note", HandlerState.STORAGE_MISMATCH));
            assertThat(states(chart)).containsExactly(HandlerState.STORAGE_MISMATCH);
        }
    }

    @Nested
    @DisplayName("Access")
    class Access {
        @ParameterizedTest
        @ValueSource(strings = {"_form:r", "_demographic:r"})
        void shouldRefuse_withoutAHostPrivilege(String missing) {
            site.grants.remove(missing);

            assertThatThrownBy(site::chart).isInstanceOf(SecurityException.class);
            assertThat(site.asked).isEmpty();
        }

        @Test
        void shouldRefuse_whenThePatientIsLocked() {
            site.locked.add(CHART);

            assertThatThrownBy(() -> site.history().records(site.user, CHART, "a")).isInstanceOf(SecurityException.class);
        }

        /** An ordinary form, one of billing and a relation without a form. Each user gets the own part, as if there were no more. */
        @ParameterizedTest
        @CsvSource({"_form, note, a, _billing, bill, b", "_billing, bill, b, _form, note, a"})
        void shouldKnowOnlyTheForms_whoseRightTheUserHas(String right, String form, String source, String otherRight, String otherForm, String otherSource) {
            List.of("a", "b").forEach(site::describe);
            site.installFor("_form", "note", "a");
            site.installFor("_billing", "bill", "b");
            site.register("FAKE unchanged", "../fake/page.jsp?demographic_no=", "form_c", 1);
            List.of("a", "b", "form_c").forEach(key -> site.row(key, 1, "2020-01-01"));
            site.grants.removeAll(Set.of("_form:r", "_form:w"));
            site.grants.add(right + ":r");

            ChartForms chart = site.chart();
            assertThat(refs(chart)).contains(source + " 1").doesNotContain(otherSource + " 1");
            assertThat(refs(chart).contains("form_c 1")).isEqualTo(right.equals("_form"));
            assertThat(chart.offered()).extracting(ChartForms.Offer::formId).contains(form).doesNotContain(otherForm);
            assertThat(labels(chart).contains("FAKE unchanged")).isEqualTo(right.equals("_form"));
            assertThat(chart.problems()).isEmpty();
            assertThat(site.asked.getLast()).contains(source).doesNotContain(otherSource);
            for (String name : List.of(form, source, form + "-alias")) assertThat(refs(site.history().form(site.user, CHART, name))).containsExactly(source + " 1");
            for (String name : List.of(otherForm, otherSource, otherForm + "-alias")) {
                assertThatThrownBy(() -> site.history().form(site.user, CHART, name)).isInstanceOf(SecurityException.class)
                        .hasMessage("missing required sec object (" + otherRight + ")");
            }

            // The same for faults: of the storage, and of a package that cannot start anything.
            List.of("a", "b").forEach(key -> site.failures.put(key, new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "x")));
            List.of("note", "bill").forEach(id -> site.unverified.put(id, new StorageMismatch(StorageMismatch.Reason.ENGINE, "x")));
            assertThat(site.chart().problems()).isNotEmpty().allMatch(problem -> form.equals(problem.formId()));
        }

        /** Also for a form that only opens its records, because another package claims its names. */
        @Test
        void shouldShowRecordsOfBilling_whenTheirFormCannotStartNewOnes() {
            site.describe("b");
            site.readers.put("b", site.installFor("_billing", "bill", "b"));
            site.active.clear();
            site.row("b", 1, "2020-01-01");
            site.grants.removeAll(Set.of("_form:r", "_form:w"));
            site.grants.add("_billing:r");

            assertThat(refs(site.chart())).containsExactly("b 1");
        }

        /** Before a form of billing is installed, and after it was removed, its records need the usual right. */
        @Test
        void shouldRefuseTheRightOfBilling_whenNoInstalledFormHasIt() {
            site.install("note");
            site.describe("b");
            site.row("b", 1, "2020-01-01");
            site.grants.removeAll(Set.of("_form:r", "_form:w"));
            site.grants.add("_billing:r");

            assertThatThrownBy(site::chart).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_form)");
            assertThatThrownBy(() -> site.history().records(site.user, CHART, "b")).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> site.history().records(site.user, CHART, "FAKE nobody knows")).isInstanceOf(SecurityException.class);
            assertThat(site.asked).isEmpty();
        }

        @Test
        void shouldNeitherReadNorMentionASource_whenItsPrivilegeIsMissing() {
            site.describe("a", new HistorySource.Access(List.of("_fakeExtra"), Set.of(), false), HistorySource.Listing.LISTED);
            site.register("FAKE secret", "../form/formalpha.jsp?demographic_no=", "form_a", 3);
            site.row("a", 1, "2020-01-01");
            site.saved(new RecordRef("a", 2), "map", "m-map", "2020-01-02", "101");
            site.failures.put("a", new StorageMismatch(StorageMismatch.Reason.COLUMN_MISSING, "x"));

            assertThat(site.chart()).isEqualTo(new ChartForms(List.of(), List.of(), List.of()));
            assertThat(site.history().form(site.user, CHART, "a").records()).isEmpty();
            assertThat(site.asked).allMatch(Set::isEmpty);

            site.grants.add("_fakeExtra:r");
            site.failures.clear();

            assertThat(refs(site.chart())).containsExactly("a 2", "a 1");
        }

        @ParameterizedTest
        @ValueSource(strings = {"101", "FAKE role"})
        void shouldHideTheForm_whenTheUserIsExcluded(String identity) {
            Registration.Access excluded = new Registration.Access(List.of(), Set.of("_fakeBlock"), false);
            site.describe("a");
            site.install("map", "a", excluded, entry("map", "FAKE map", true, 1));
            site.row("a", 1, "2020-01-01");
            assertThat(refs(site.chart())).containsExactly("a 1");

            var role = new io.github.carlos_emr.carlos.model.security.Secuserrole();
            role.setRoleName("FAKE role");
            org.mockito.Mockito.when(site.security.getRoles(site.user)).thenReturn(List.of(role));
            site.privileges.add(new PrivilegeRow("_fakeBlock", identity, "o", 0));

            assertThat(site.chart()).isEqualTo(new ChartForms(List.of(), List.of(), List.of()));
        }

        @Test
        void shouldShowOwnRecordsOnly_whenTheSourceBelongsToItsAuthor() {
            site.describe("a", new HistorySource.Access(List.of(), Set.of(), true), HistorySource.Listing.LISTED);
            site.user.setLoggedInProvider(new io.github.carlos_emr.carlos.commn.model.Provider("000101"));
            site.row(CHART, "a", 1, "2020-01-01", "000101", null);
            site.row(CHART, "a", 2, "2020-01-02", "101", null);
            site.row(CHART, "a", 3, "2020-01-03", "999", null);
            site.row(CHART, "a", 4, "2020-01-04", null, null);
            site.row(CHART, "a", 5, "2020-01-05", "1010", null);

            assertThat(refs(site.chart())).containsExactly("a 2", "a 1");
        }

        @Test
        void shouldApplyTheStoredRestriction_whenThePackageWasRemoved() {
            site.releaseAccess.put("note", new HistorySource.Access(List.of(), Set.of(), true));
            site.saved(new RecordRef("note", 1), "note", "m-gone", "2020-01-01", "101");
            site.saved(new RecordRef("note", 2), "note", "m-gone", "2020-01-02", "999");

            assertThat(refs(site.chart())).containsExactly("note 1");
        }

        @Test
        void shouldEnforceStoredOpeningRight_whenRemovedReleaseRequiredBillingRight() {
            site.releaseAccessByManifest.put("m-bill", new HistorySource.Access(List.of(), Set.of(), false, "_billing"));
            site.saved(new RecordRef("bill", 1), "bill", "m-bill", "2020-01-01", "101");

            assertThat(site.chart().records()).isEmpty();
            site.grants.add("_billing:r");
            assertThat(refs(site.chart())).containsExactly("bill 1");
        }

        @Test
        void shouldFailClosed_whenEngineRecordReleasePolicyIsMissingOrUnreadable() {
            site.saved(new RecordRef("note", 1), "note", "m-gone", "2020-01-01", "101");
            site.releaseAccess.remove("note");

            assertThat(site.chart().records()).isEmpty();

            site.releaseAccess.put("note", FakeForms.OPEN);
            site.releaseAccessFails = true;
            ChartForms chart = site.chart();
            assertThat(chart.records()).isEmpty();
            assertThat(chart.problems()).extracting(HandlerProblem::state).contains(HandlerState.STORAGE_UNAVAILABLE);
        }

        @Test
        void shouldApplyTheRestriction_whenTheFormHasAFault() {
            site.install("note", null, new Registration.Access(List.of(), Set.of(), true), entry("note", "FAKE note", true, 1));
            site.unverified.put("note", new StorageMismatch(StorageMismatch.Reason.ENGINE, "x"));
            site.saved(new RecordRef("note", 2), "note", "m-note", "2020-01-02", "999");

            assertThat(site.chart().records()).isEmpty();
        }

        @Test
        void shouldSayNothing_whenASuppressedRelationDoesNotExist() {
            site.describe("a", FakeForms.OPEN, HistorySource.Listing.SUPPRESSED);
            site.register("FAKE name", "../form/none.jsp?demographic_no=", "form_a", 1);
            site.failures.put("a", new StorageMismatch(StorageMismatch.Reason.RELATION_MISSING, "form_a"));

            assertThat(site.chart()).isEqualTo(new ChartForms(List.of(), List.of(), List.of()));
        }

        /** CARLOS once left out every form with this name, also a new one. Only the setting of the source counts. */
        @Test
        void shouldListRecords_whateverTheirFormIsCalled() {
            site.describe("a");
            site.register("Discharge Summary", "../form/none.jsp?demographic_no=", "form_a", 0);
            site.register("Reception Assessment", "../form/none.jsp?demographic_no=", "formUndescribed", 0);
            site.row("a", 1, "2020-01-01");
            site.row("formUndescribed", 1, "2020-01-02");

            assertThat(refs(site.chart())).containsExactly("formUndescribed 1", "a 1");
        }

        @Test
        void shouldListDirectAndSuppressedSources_onlyWhenAskedForByName() {
            site.describe("direct", FakeForms.OPEN, HistorySource.Listing.DIRECT);
            site.describe("suppressed", FakeForms.OPEN, HistorySource.Listing.SUPPRESSED);
            site.row("direct", 1, "2020-01-01");
            site.row("suppressed", 1, "2020-01-01");
            site.saved(new RecordRef("direct", 2), "map", "m-map", "2020-01-02", "101");

            assertThat(site.chart().records()).isEmpty();
            assertThat(refs(site.history().form(site.user, CHART, "direct"))).containsExactly("direct 2", "direct 1");
            assertThat(refs(site.history().form(site.user, CHART, "name-suppressed"))).containsExactly("suppressed 1");
        }

        /** Its own row in the list of forms has always put these records into the chart. */
        @ParameterizedTest
        @ValueSource(ints = {0, 1})
        void shouldListADirectSource_whenTheSiteRegisteredItsRelation(int order) {
            site.describe("direct", FakeForms.OPEN, HistorySource.Listing.DIRECT);
            site.describe("suppressed", FakeForms.OPEN, HistorySource.Listing.SUPPRESSED);
            site.register("FAKE own name", "../form/none.jsp?demographic_no=", "FORM_direct", order);
            site.register("FAKE hidden", "../form/none.jsp?demographic_no=", "form_suppressed", order);
            site.row("direct", 1, "2020-01-01");
            site.row("suppressed", 1, "2020-01-01");
            site.saved(new RecordRef("direct", 2), "map", "m-map", "2020-01-02", "101");

            assertThat(refs(site.chart())).containsExactly("direct 2", "direct 1");
            assertThat(site.chart().records()).extracting(HistoryEntry::label).containsOnly("FAKE own name");
        }

        @Test
        void shouldListASuppressedSource_onceAnInstalledFormOpensIt() {
            site.describe("a", FakeForms.OPEN, HistorySource.Listing.SUPPRESSED);
            site.row("a", 1, "2020-01-01");
            assertThat(site.chart().records()).isEmpty();

            site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));

            assertThat(refs(site.chart())).containsExactly("a 1");
        }
    }

    @Nested
    @DisplayName("Records of one form")
    class OneForm {
        @ParameterizedTest
        @ValueSource(strings = {"map", "map-alias", "FAKE own name"})
        void shouldFindAllItsRecords_byEveryName(String name) {
            site.describe("a");
            site.describe("b");
            site.register("FAKE own name", "/form/map?demographic_no=", "form_a", 1);
            site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
            site.row("a", 1, "2020-01-01");
            site.row("b", 1, "2020-01-03");

            assertThat(site.history().records(site.user, CHART, name)).extracting(HistoryEntry::ref).containsExactly(new RecordRef("a", 1));
        }

        /** The older pages ask for a relation. Its newest row is not the newest record once a form keeps its own. */
        @ParameterizedTest
        @ValueSource(strings = {"a", "form_a", "name-a", "FAKE own name"})
        void shouldIncludeWhatItsFormKeepsElsewhere_whenTheOldRelationIsAskedFor(String name) {
            site.describe("a");
            site.describe("b");
            site.register("FAKE own name", "../form/none.jsp?demographic_no=", "form_a", 1);
            openedByOther();

            assertThat(refs(site.history().form(site.user, CHART, name))).containsExactly("other 1", "a 1");
        }

        @Test
        void shouldIncludeWhatItsFormKeepsElsewhere_whenOnlyTheSiteKnowsTheRelation() {
            site.register("FAKE own name", "../form/none.jsp?demographic_no=", "a", 1);
            site.describe("b");
            openedByOther();

            assertThat(refs(site.history().form(site.user, CHART, "a"))).containsExactly("other 1", "a 1");
        }

        private void openedByOther() {
            var plan = site.install("other");
            site.readers.put("a", plan);
            site.readers.put("b", plan);
            site.row("a", 1, "2020-01-01");
            site.row("b", 1, "2020-01-02");
            site.saved("other", "m-other", 1, "2020-01-03");
            site.saved(new RecordRef("b", 2), "other", "m-other", "2020-01-04", "101");
        }

        @Test
        void shouldBeEmpty_forAnUnknownName() {
            site.describe("a");
            site.row("a", 1, "2020-01-01");

            assertThat(site.history().records(site.user, CHART, "nothing")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Records that the user may not see")
    class Withheld {
        private static final HistorySource.Access EXTRA = new HistorySource.Access(List.of("_fakeExtra"), Set.of(), false);

        @Test
        void shouldNameTheChart_onlyWhenARestrictedRelationHasRecordsOfIt() {
            site.describe("a", EXTRA, HistorySource.Listing.LISTED);
            site.row(8, "a", 1, "2020-01-01", "101", null);
            assertThat(site.history().withheld(site.user, CHART, "a")).isEmpty();

            site.row("a", 2, "2020-01-02");
            assertThat(site.history().withheld(site.user, CHART, "a")).containsExactly(CHART);
            assertThat(site.history().records(site.user, CHART, "a")).isEmpty();

            site.grants.add("_fakeExtra:r");
            assertThat(site.history().withheld(site.user, CHART, "a")).isEmpty();
        }

        @ParameterizedTest
        @CsvSource({"RELATION_MISSING,false", "UNAVAILABLE,true", "COLUMN_MISSING,true"})
        void shouldNotGuess_whenTheRestrictedRelationCannotBeRead(StorageMismatch.Reason reason, boolean fails) {
            site.describe("a", EXTRA, HistorySource.Listing.LISTED);
            site.failures.put("a", new StorageMismatch(reason, "x"));

            if (fails) assertThatThrownBy(() -> site.history().withheld(site.user, CHART, "a")).isInstanceOf(HistoryUnavailable.class);
            else assertThat(site.history().withheld(site.user, CHART, "a")).isEmpty();
        }

        /** The rule of the author, of the installed form, of a removed one, and a chart merged into this one that is closed to the user. */
        @Test
        void shouldKnowEveryRule_thatHidesARecord() {
            site.describe("own", new HistorySource.Access(List.of(), Set.of(), true), HistorySource.Listing.LISTED);
            site.row(CHART, "own", 1, "2020-01-01", "101", null);
            assertThat(site.history().withheld(site.user, CHART, "own")).isEmpty();
            site.row(CHART, "own", 2, "2020-01-02", "999", null);
            assertThat(site.history().withheld(site.user, CHART, "own")).containsExactly(CHART);

            site.install("note", null, new Registration.Access(List.of(), Set.of(), true), entry("note", "FAKE note", true, 1));
            site.saved(new RecordRef("note", 3), "note", "m-note", "2020-01-02", "999");
            assertThat(site.history().withheld(site.user, CHART, "note")).containsExactly(CHART);

            site.releaseAccess.put("gone", EXTRA);
            site.saved(new RecordRef("gone", 4), "gone", "m-gone", "2020-01-02", "101");
            assertThat(site.history().withheld(site.user, CHART, "gone")).containsExactly(CHART);

            site.describe("a");
            site.row(8, "a", 5, "2020-01-02", "101", null);
            site.merged.put(CHART, List.of(8));
            assertThat(site.history().withheld(site.user, CHART, "a")).isEmpty();
            site.locked.add(8);
            assertThat(site.history().withheld(site.user, CHART, "a")).containsExactly(8);
        }

        @Test
        void shouldRefuse_withoutTheRightOfTheForm() {
            site.describe("a");
            site.grants.remove("_form:r");

            assertThatThrownBy(() -> site.history().withheld(site.user, CHART, "a")).isInstanceOf(SecurityException.class);
        }
    }

    @Nested
    @DisplayName("Forms that can be started")
    class Offers {
        @Test
        void shouldFollowProvinceAndOrder_ofTheEntries() {
            Registration.Entry everywhere = new Registration.Entry("one", "FAKE one", Set.of(), new Registration.Menu(true, 20), Map.of(), null, Map.of());
            Registration.Entry western = new Registration.Entry("two", "FAKE two", Set.of("BC"), new Registration.Menu(true, 5), Map.of(), null, Map.of());
            Registration.Entry perProvince = new Registration.Entry("three", "FAKE three", Set.of(), new Registration.Menu(false, 1),
                    Map.of("BC", new Registration.Menu(true, 1)), null, Map.of());
            site.install("note", null, FREE, everywhere, western, perProvince);

            assertThat(labels(site.chart())).containsExactly("FAKE one");
            site.province = "BC";
            assertThat(labels(site.chart())).containsExactly("FAKE three", "FAKE two", "FAKE one");
            assertThat(site.chart().offered().getLast().url()).isEqualTo("/form/native?form=note&entry=one&demographic_no=7&formId=new");
        }

        /** The province is for a site that says nothing. The list of the site itself was always followed in every province. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"ON", "BC"})
        void shouldFollowTheSiteBeforeTheProvince_whenItHasARowOfTheForm(String here) {
            site.province = here;
            site.install("note", null, FREE, new Registration.Entry("one", "FAKE one", Set.of("BC"), new Registration.Menu(true, 20), Map.of(), null, Map.of()));
            assertThat(labels(site.chart())).isEqualTo("BC".equals(here) ? List.of("FAKE one") : List.of());

            site.register("FAKE own name", "../form/one?demographic_no=", null, 5);
            assertThat(site.chart().offered()).containsExactly(
                    new ChartForms.Offer("note", "one", "FAKE own name", 5, "/form/native?form=note&entry=one&demographic_no=7&formId=new", true));

            site.registered.clear();
            site.register("FAKE own name", "../form/one?demographic_no=", null, 0);
            assertThat(site.chart().offered()).isEmpty();
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"ON,note-alias,one", "BC,note-alias,two", "NS,note-alias,one", "ON,FAKE west,two", "BC,FAKE east,one"})
        void shouldTakeTheEntryOfTheProvince_forARowThatNamesOnlyTheForm(String here, String name, String entry) {
            site.province = here;
            site.install("note", null, FREE, new Registration.Entry("one", "FAKE east", Set.of("ON"), new Registration.Menu(false, 1), Map.of(), null, Map.of()),
                    new Registration.Entry("two", "FAKE west", Set.of("BC"), new Registration.Menu(false, 2), Map.of(), null, Map.of()));
            site.register(name, "../form/fakeOther?demographic_no=", null, 5);

            assertThat(site.chart().offered()).extracting(ChartForms.Offer::label, ChartForms.Offer::url).containsExactly(
                    tuple(name, "/form/native?form=note&entry=" + entry + "&demographic_no=7&formId=new"));
        }

        @Test
        void shouldFollowSelectForms_whenTheSiteChangedTheMenu() {
            site.install("note", null, FREE, entry("one", "FAKE one", true, 1), entry("two", "FAKE two", false, 2));
            site.register("FAKE hidden", "../form/one?demographic_no=", null, 0);
            site.register("FAKE shown", "../form/two?x=1&demographic_no=", null, 8);

            assertThat(site.chart().offered()).containsExactly(
                    new ChartForms.Offer("note", "two", "FAKE shown", 8, "/form/native?form=note&entry=two&demographic_no=7&formId=new", true));
        }

        @Test
        void shouldKeepOtherSiteEntries_withoutOfferingDeadAddresses() {
            site.register("FAKE built in", "../form/formalpha.jsp?demographic_no=", "form_a", 2);
            site.register("FAKE elsewhere", "../eform/fake?fid=1&demographic_no=", null, 1);
            site.register("FAKE gone", "../form/none.jsp?demographic_no=", "form_b", 3);

            assertThat(site.chart().offered()).extracting(ChartForms.Offer::url).containsExactly(
                    "/eform/fake?fid=1&demographic_no=7&formId=0", "/form/formalpha?demographic_no=7&formId=0");
        }

        @Test
        void shouldNotOfferAForm_whenItsRecordsAreSuppressed() {
            site.describe("a", FakeForms.OPEN, HistorySource.Listing.SUPPRESSED);
            site.register("FAKE built in", "../form/formalpha.jsp?demographic_no=", "form_a", 2);

            assertThat(site.chart().offered()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Merged charts")
    class Merged {
        @Test
        void shouldListRecordsOfMergedCharts_underTheirOwnNumber() {
            site.describe("a");
            site.row("a", 1, "2020-01-01");
            site.row(8, "a", 2, "2020-01-02", "101", null);
            site.row(9, "a", 3, "2020-01-03", "101", null);
            site.merged.put(CHART, List.of(8, 9));

            assertThat(site.chart().records()).extracting(entry -> entry.ref().id(), HistoryEntry::demographicNo, HistoryEntry::latest).containsExactly(
                    tuple(3, 9, true), tuple(2, 8, true), tuple(1, CHART, true));
            assertThat(refs(new ChartForms(List.of(), site.chart().started(), List.of()))).containsExactly("a 3");
            assertThat(site.chart().records().getFirst().url()).contains("demographic_no=9&formId=3");
        }

        @Test
        void shouldTellOfRecordsInAClosedChart_withoutNumberOrFormName() {
            site.describe("a");
            site.describe("b");
            site.row("a", 1, "2020-01-01");
            site.row(8, "a", 2, "2020-01-02", "101", null);
            site.row(8, "b", 3, "2020-01-02", "101", null);
            site.merged.put(CHART, List.of(8));
            site.locked.add(8);

            ChartForms chart = site.chart();

            assertThat(refs(chart)).containsExactly("a 1");
            assertThat(chart.problems()).as("one sentence for all of them").singleElement().satisfies(problem -> {
                assertThat(problem.state()).isEqualTo(HandlerState.WITHHELD);
                assertThat(problem.label()).isNull();
                assertThat(problem.formId()).isNull();
                assertThat(problem.clinical()).startsWith("Some saved forms of this patient are not shown here").doesNotContain("8", "FAKE");
                assertThat(problem.detail()).doesNotContain("8", "FAKE");
            });
            assertThat(chart.gaps()).isEqualTo(chart.problems());
            assertThat(site.history().form(site.user, CHART, "a").problems()).extracting(HandlerProblem::state).containsExactly(HandlerState.WITHHELD);
            assertThat(site.history().records(site.user, CHART, "a")).as("not a failure").extracting(entry -> entry.ref().id()).containsExactly(1);
        }

        @Test
        void shouldSayNothing_whenTheClosedChartHasNoRecords() {
            site.describe("a");
            site.merged.put(CHART, List.of(8));
            site.locked.add(8);

            assertThat(site.chart()).isEqualTo(new ChartForms(List.of(), List.of(), List.of()));
        }

        /** In the open chart nothing is said about these either. */
        @Test
        void shouldSayNothing_whenTheUserCouldNotReadTheRecordInTheOpenChartEither() {
            site.describe("restricted", Withheld.EXTRA, HistorySource.Listing.LISTED);
            site.describe("own", new HistorySource.Access(List.of(), Set.of(), true), HistorySource.Listing.LISTED);
            for (int chart : new int[] {CHART, 8}) {
                site.row(chart, "restricted", chart, "2020-01-02", "101", null);
                site.row(chart, "own", chart, "2020-01-02", "999", null);
            }
            site.merged.put(CHART, List.of(8));
            for (boolean isClosed : new boolean[] {false, true}) {
                if (isClosed) site.locked.add(8);
                assertThat(site.chart()).isEqualTo(new ChartForms(List.of(), List.of(), List.of()));
            }
        }

        @Test
        void shouldReportStorageUnavailableAndContinue_whenMergedChartIdIsNotNumeric() {
            site.describe("a");
            site.row("a", 1, "2020-01-01");
            site.row(8, "a", 2, "2020-01-02", "101", null);
            var merges = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver.class);
            org.mockito.Mockito.when(merges.getTail(CHART)).thenReturn(new java.util.ArrayList<>(List.of("not-a-number", "8")));
            ChartHistory history = new ChartHistory(site, site.availability(), site, site.access(), site.registry, merges, () -> site.province);

            ChartForms chart = history.chart(site.user, CHART);

            assertThat(refs(chart)).containsExactly("a 2", "a 1");
            assertThat(chart.problems()).extracting(HandlerProblem::state).containsExactly(HandlerState.STORAGE_UNAVAILABLE);
        }
    }

    @Test
    void shouldOpenNewestCurrentRevision_whenMergedChartHasClockSkew() {
        site.describe("a");
        site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
        site.merged.put(CHART, List.of(8));
        site.row(8, "a", 900, "2027-01-05", "101", null);
        site.row(8, "a", 901, "2026-12-22", "101", null);
        site.row("a", 902, "2026-12-23");
        site.latest.addAll(List.of(new RecordRef("a", 901), new RecordRef("a", 902)));

        var chart = site.chart();
        assertThat(chart.records()).hasSize(3);
        assertThat(chart.started()).extracting(record -> record.ref().id()).containsExactly(902);
    }

}
