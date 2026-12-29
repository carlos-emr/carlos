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
package io.github.carlos_emr.carlos.form.engine.operation;

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertRefused;
import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertUnanswered;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

@Tag("unit")
@DisplayName("Operations on saved records")
class RecordOperationsTest {
    private final OperationFixture fixture = new OperationFixture();

    @Nested
    @DisplayName("Recorded values of a source")
    class Recorded {
        private final FormHistory history = mock(FormHistory.class);
        private final FormCatalog catalog = mock(FormCatalog.class);
        private final RecordDirectory records = mock(RecordDirectory.class);
        private final FormOperation recorded = new FormRecordedOperation(fixture.security, history, catalog, records);

        private HistorySource granted(String key, String form, String state, HistoryEntry... entries) {
            var source = mock(HistorySource.class);
            when(records.source(key)).thenReturn(Optional.of(source));
            when(catalog.installed()).thenReturn(List.of(new FormCatalog.Installed(form, "1", "f", state, false, Set.of(key), null)));
            when(history.records(any(), anyInt(), eq(key))).thenReturn(List.of(entries));
            return source;
        }

        private static HistoryEntry entry(int id, int patient, LocalDateTime edited) {
            return entry("fakeEnrolment", id, patient, edited);
        }

        private static HistoryEntry entry(String source, int id, int patient, LocalDateTime edited) {
            return new HistoryEntry(new RecordRef(source, id), patient, null, "FAKE", null, edited, null, false, null, null, "/");
        }

        /** The number of a record that a form keeps itself could be the number of another row of the source. */
        @Test
        void shouldReadOnlyRowsOfTheSource_whenItsFormKeepsNewerRecordsItself() throws Exception {
            var source = granted("fakeEnrolment", "example", "active", entry("fake-study", 12, OperationFixture.PATIENT, LocalDateTime.of(2026, 2, 3, 9, 0)),
                    entry(40, OperationFixture.PATIENT, null));
            when(records.columns(source, 40, OperationFixture.PATIENT, List.of("arm"))).thenReturn(Map.of("arm", "B"));

            assertThat(recorded.execute(fixture.reading(), Map.of("source", "fakeEnrolment", "columns", List.of("arm"))).rows())
                    .containsExactly(Map.of("id", "40", "value.arm", "B"));
            verify(records, never()).columns(any(), eq(12), anyInt(), any());
        }

        @Test
        void shouldGiveFirstNumber_ofPatientInAStudy() throws Exception {
            var source = granted("fakeEnrolment", "example", "active", entry(40, OperationFixture.PATIENT, null), entry(12, OperationFixture.PATIENT, null));
            assertThat(recorded.execute(fixture.reading(), Map.of("source", "fakeEnrolment", "order", "oldest")).rows()).containsExactly(Map.of("id", "12"));

            when(records.columns(source, 12, OperationFixture.PATIENT, List.of("arm"))).thenReturn(Map.of("arm", "B"));
            assertThat(recorded.execute(fixture.reading(), Map.of("source", "fakeEnrolment", "columns", List.of("arm"), "order", "oldest")).rows())
                    .containsExactly(Map.of("id", "12", "value.arm", "B"));
        }

        @Test
        void shouldGiveNewestDischarge_fromAMergedChart() throws Exception {
            var source = granted("fakeDischarge", "example", "active", entry("fakeDischarge", 9, 31, LocalDateTime.of(2026, 2, 3, 23, 59)),
                    entry("fakeDischarge", 8, OperationFixture.PATIENT, null));
            when(records.columns(source, 9, 31, List.of("ward", "bed"))).thenReturn(Map.of("ward", " 5 West ", "bed", ""));

            assertThat(recorded.execute(fixture.reading(), Map.of("source", "fakeDischarge", "columns", List.of("ward", "bed"))).rows())
                    .containsExactly(Map.of("id", "9", "date", LocalDate.of(2026, 2, 3), "value.ward", "5 West"));
            verify(records, never()).columns(any(), eq(8), anyInt(), any());
        }

        @Test
        void shouldReadNothing_withoutTheGrantOfTheSite() throws Exception {
            var input = Map.<String, Object>of("source", "fakeEnrolment", "columns", List.of("arm"));
            granted("fakeEnrolment", "another-form", "active", entry(12, OperationFixture.PATIENT, null));
            assertRefused(() -> recorded.execute(fixture.reading(), input), "sourceRefused", "fakeEnrolment");
            granted("fakeEnrolment", "example", "revoked", entry(12, OperationFixture.PATIENT, null));
            assertRefused(() -> recorded.execute(fixture.reading(), input), "sourceRefused", "fakeEnrolment");
            granted("fakeEnrolment", "example", "active");
            when(records.source("fakeEnrolment")).thenReturn(Optional.empty());
            assertRefused(() -> recorded.execute(fixture.reading(), input), "sourceUnknown", "fakeEnrolment");
            fixture.deny("_form", "r");
            assertThat(recorded.execute(fixture.reading(), input).state()).isEqualTo(OperationResult.State.DENIED);
            verify(records, never()).columns(any(), anyInt(), anyInt(), any());
        }

        @Test
        void shouldTellNoRecord_apartFromUnreadableOne() throws Exception {
            var source = granted("fakeEnrolment", "example", "active");
            var input = Map.<String, Object>of("source", "fakeEnrolment", "columns", List.of("arm"));
            assertThat(recorded.execute(fixture.reading(), input).rows()).isEmpty();

            when(history.records(any(), anyInt(), eq("fakeEnrolment"))).thenReturn(List.of(entry(12, OperationFixture.PATIENT, null)));
            when(records.columns(source, 12, OperationFixture.PATIENT, List.of("arm"))).thenThrow(new StorageMismatch(StorageMismatch.Reason.COLUMN_MISSING, "no column arm"));
            var unreadable = recorded.execute(fixture.reading(), input);
            assertThat(unreadable.state()).isEqualTo(OperationResult.State.FAILED);
            assertThat(unreadable.rows()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Earlier forms")
    class Earlier {
        private final FormHistory history = mock(FormHistory.class);
        private final FormCatalog catalog = mock(FormCatalog.class);
        private final FormBackend backend = mock(FormBackend.class);
        private final FormPlan plan = mock(FormPlan.class);
        private final FormOperation earlier = new FormEarlierOperation(fixture.security, history, catalog, List.of(mock(FormBackend.class), backend));
        private final List<HistoryEntry> entries = new ArrayList<>();

        @BeforeEach
        void form() {
            when(plan.id()).thenReturn("fake-growth");
            var question = mock(Question.class);
            when(plan.questions()).thenReturn(Map.of("weight", question, "height", question, "claim", question));
            when(plan.groups()).thenReturn(Map.of("visits", mock(FormPlan.Group.class)));
            when(catalog.active("fake-growth")).thenReturn(Optional.of(plan));
            when(backend.supports(plan)).thenReturn(true);
            when(backend.excerpts(any(), anyInt(), any(), any())).thenCallRealMethod();
            when(history.records(any(), anyInt(), anyString())).thenReturn(entries);
        }

        /** Added newest first. */
        private void saved(int id, int patient, Answers answers) {
            saved(id, patient, LocalDateTime.of(2026, 1, 1, 9, 0).plusDays(id), answers);
        }

        private void version(int id, LocalDate created, Answers answers) {
            saved(id, OperationFixture.PATIENT, created.atStartOfDay(), answers);
        }

        private void saved(int id, int patient, LocalDateTime time, Answers answers) {
            saved(new RecordRef("fakeGrowth", id), patient, time, time.plusDays(1), answers);
        }

        private void saved(RecordRef ref, int patient, LocalDateTime created, LocalDateTime edited, Answers answers) {
            entries.add(new HistoryEntry(ref, patient, "fake-growth", "FAKE", created, edited, "102", false, null, null, "/"));
            when(backend.read(plan, patient, ref)).thenReturn(Optional.of(new StoredRecord(ref, patient, "102", created, edited, null, ref.id() < 100 ? "carlos" : "unknown", answers,
                    List.of(), "f", false, false, null)));
        }

        /** The old table keeps the day of creation only, and copies it into every version. */
        private void row(int id, String created, String edited) {
            saved(new RecordRef("fakeGrowth", id), OperationFixture.PATIENT, created == null ? null : LocalDate.parse(created).atStartOfDay(),
                    edited == null ? null : LocalDateTime.parse(edited), values("weight", Integer.toString(id)));
        }

        private List<String> found(OperationContext context, Object... more) throws Exception {
            var input = new HashMap<String, Object>(Map.of("form", "fakeGrowth", "fields", List.of("weight"), "limit", BigDecimal.TEN));
            for (int i = 0; i < more.length; i += 2) input.put((String) more[i], more[i + 1]);
            return earlier.execute(context, input).rows().stream().map(row -> (String) row.get("id")).toList();
        }

        private static Answers values(String... pairs) {
            var values = new HashMap<String, Answer>();
            for (int i = 0; i < pairs.length; i += 2) values.put(pairs[i], Answer.of(pairs[i + 1]));
            return new Answers(values, Map.of());
        }

        @Test
        void shouldGiveNewestRecord_whenNoLimitIsNamed() throws Exception {
            saved(7, OperationFixture.PATIENT, values("weight", "8.4", "height", ""));
            saved(6, OperationFixture.PATIENT, values("weight", "7.9"));

            var rows = earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight", "height"))).rows();

            assertThat(rows).containsExactly(Map.of("id", "fakeGrowth/7", "author", "102", "origin", "carlos", "created", LocalDate.of(2026, 1, 8), "edited", LocalDate.of(2026, 1, 9),
                    "answer.weight", "8.4", "more", true));
            verify(backend, times(1)).read(any(), anyInt(), any());
        }

        @Test
        void shouldResolveHistoricalReleaseAndAlternatePresentation_whenReadingEarlierRecord() throws Exception {
            var question = mock(Question.class);
            var historical = mock(FormPlan.class);
            var alternate = mock(FormPlan.class);
            when(historical.id()).thenReturn("fake-growth");
            when(historical.numbering()).thenReturn("fakeGrowthNew");
            when(historical.questions()).thenReturn(Map.of("weight", question));
            when(historical.alternates()).thenReturn(Map.of("old", alternate));
            when(alternate.id()).thenReturn("fake-growth");
            when(alternate.numbering()).thenReturn("fakeGrowthOld");
            when(alternate.questions()).thenReturn(Map.of("weight", question));
            when(catalog.presenter("m-historical")).thenReturn(Optional.empty());
            when(catalog.release("m-historical")).thenReturn(Optional.of(historical));
            when(backend.supports(alternate)).thenReturn(true);

            var ref = new RecordRef("fakeGrowthOld", 4);
            var moment = LocalDateTime.of(2024, 6, 1, 9, 0);
            entries.add(new HistoryEntry(ref, OperationFixture.PATIENT, "fake-growth", "FAKE", moment, moment, "102", false, null, null, "/", "m-historical"));
            when(backend.read(alternate, OperationFixture.PATIENT, ref)).thenReturn(Optional.of(new StoredRecord(ref, OperationFixture.PATIENT, "102", moment, moment,
                    "m-historical", "carlos", values("weight", "6.2"), List.of(), "f", false, false, null)));

            var rows = earlier.execute(fixture.reading(), Map.of("form", "fakeGrowthOld", "fields", List.of("weight"))).rows();

            assertThat(rows).singleElement().satisfies(row -> assertThat(row).containsEntry("id", "fakeGrowthOld/4").containsEntry("answer.weight", "6.2"));
            verify(backend).read(alternate, OperationFixture.PATIENT, ref);
        }

        /** The history of a clinic that restricts the relation. */
        @Test
        void shouldRefuse_onlyWhenARestrictedRelationHoldsRecordsOfThePatient() throws Exception {
            var site = new FakeForms();
            site.describe("fakeGrowth", new HistorySource.Access(List.of("_fakeExtra"), Set.of(), false), HistorySource.Listing.LISTED);
            site.install("fake-growth", "fakeGrowth", FakeForms.FREE, FakeForms.entry("fake-growth", "FAKE growth", true, 1));
            var restricted = new FormEarlierOperation(fixture.security, site.history(), catalog, List.of(backend));
            Map<String, Object> input = Map.of("form", "fakeGrowth", "fields", List.of("weight"));
            assertThat(restricted.execute(fixture.reading(), input)).isEqualTo(OperationResult.ok(List.of()));

            site.row(OperationFixture.PATIENT, "fakeGrowth", 7, "2026-01-02", "102", null);
            var time = LocalDateTime.of(2026, 1, 2, 9, 0);
            when(backend.read(plan, OperationFixture.PATIENT, new RecordRef("fakeGrowth", 7))).thenReturn(Optional.of(new StoredRecord(new RecordRef("fakeGrowth", 7),
                    OperationFixture.PATIENT, "102", time, time, null, "carlos", values("weight", "8.4"), List.of(), "f", false, false, null)));
            assertThat(restricted.execute(fixture.reading(), input)).isEqualTo(new OperationResult(OperationResult.State.DENIED, List.of(), null, OperationResult.Remark.of("measurementsWithheld")));
            verify(backend, never()).read(any(), anyInt(), any());

            site.grants.add("_fakeExtra:r");
            var readable = restricted.execute(fixture.reading(), input);
            assertThat(readable.rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("answer.weight", "8.4").doesNotContainKey("withheld"));
            assertThat(readable.incomplete()).isNull();
            assertThat(readable.remarks()).isEmpty();
        }

        @Test
        void shouldGiveTheOthers_whenOnlySomeAreWithheld() throws Exception {
            saved(7, OperationFixture.PATIENT, values("weight", "8.4"));
            when(history.withheld(any(), eq(OperationFixture.PATIENT), eq("fakeGrowth"))).thenReturn(Set.of(31));

            var some = earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight")));

            assertThat(some.state()).isEqualTo(OperationResult.State.OK);
            assertThat(some.rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("answer.weight", "8.4").containsEntry("withheld", true));
            assertThat(some.remarks()).containsExactly(OperationResult.Remark.of("withheld"));
            assertThat(some.incomplete()).isEqualTo(OperationResult.Remark.of("measurementsWithheld"));
        }

        @Test
        void shouldSayWhichProgramSavedARecord_forEachRow() throws Exception {
            saved(8, OperationFixture.PATIENT, values("weight", "0"));
            saved(107, OperationFixture.PATIENT, values("weight", "0"));
            assertThat(earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"), "limit", new BigDecimal(5))).rows())
                    .extracting(row -> row.get("origin")).containsExactly("carlos", "unknown");
        }

        @Test
        void shouldGiveOnlyRecordsBeforeTheOpenOne_ofMergedChartsToo() throws Exception {
            saved(9, OperationFixture.PATIENT, values("weight", "9"));
            saved(8, 31, values("weight", "8"));
            saved(7, OperationFixture.PATIENT, values("weight", "7"));
            var context = new OperationContext(fixture.user, "fake-growth", OperationFixture.PATIENT, null, OperationFixture.TODAY, ZoneId.systemDefault(),
                    new RecordRef("fakeGrowth", 9), null);

            var rows = earlier.execute(context, Map.of("form", "fakeGrowth", "fields", List.of("weight"), "limit", BigDecimal.TEN)).rows();

            assertThat(rows).extracting(row -> row.get("answer.weight")).containsExactly("8", "7");
        }

        /** Each row has its dates, so that the package can say how old the other record is. */
        @Test
        void shouldGiveTheNewestRecordOfAnotherForm_besideAnOldOpenOne() throws Exception {
            saved(9, OperationFixture.PATIENT, values("weight", "9"));
            saved(7, OperationFixture.PATIENT, values("weight", "7"));
            var context = new OperationContext(fixture.user, "fake-guide", OperationFixture.PATIENT, null, OperationFixture.TODAY, ZoneId.systemDefault(),
                    new RecordRef("fakeGuide", 7), null);

            assertThat(earlier.execute(context, Map.of("form", "fakeGrowth", "fields", List.of("weight"))).rows()).singleElement()
                    .satisfies(row -> assertThat(row).containsEntry("answer.weight", "9").containsEntry("created", LocalDate.of(2026, 1, 10)).containsKey("edited"));
            assertThat(earlier.execute(context, Map.of("form", "fakeGrowth", "fields", List.of("weight"), "changes", true, "limit", BigDecimal.TEN)).rows())
                    .extracting(row -> row.get("answer.weight")).containsExactly("9", "7");
        }

        /** 11 and 13 are versions of one record. The other one was begun after it, but 13 was saved last. */
        @Test
        void shouldGiveTheRecordThatWasBegunLast_whenThePackageAsksForIt() throws Exception {
            row(13, "2024-02-01", "2026-05-01T10:00");
            row(12, "2025-03-01", "2025-03-01T10:00");
            row(11, "2024-02-01", "2024-02-01T10:00");
            var none = fixture.reading();

            assertThat(found(none, "limit", BigDecimal.ONE)).containsExactly("fakeGrowth/13");
            assertThat(found(none, "limit", BigDecimal.ONE, "order", "edited")).containsExactly("fakeGrowth/13");
            assertThat(found(none, "limit", BigDecimal.ONE, "order", "created")).containsExactly("fakeGrowth/12");
            assertThat(found(none, "order", "created")).containsExactly("fakeGrowth/12", "fakeGrowth/13", "fakeGrowth/11");

            var open = new OperationContext(fixture.user, "fake-growth", OperationFixture.PATIENT, null, OperationFixture.TODAY, ZoneId.systemDefault(), new RecordRef("fakeGrowth", 12), null);
            assertThat(found(open)).as("before the open one").containsExactly("fakeGrowth/11");
            assertThat(found(open, "order", "created")).as("before the open one, in the order that was asked for").containsExactly("fakeGrowth/13", "fakeGrowth/11");
            assertThat(found(open, "order", "created", "changes", true)).containsExactly("fakeGrowth/12", "fakeGrowth/13", "fakeGrowth/11");
        }

        /** Only the day of creation counts. Without one, the moment of the last save stands in for it. */
        @Test
        void shouldOrderByDayOfCreation_withADefinedOrderOfOneDay() throws Exception {
            row(1, null, null);
            row(2, "2025-03-01", "2025-03-09T10:00");
            row(9, "2025-03-01", "2025-03-02T10:00");
            row(3, null, "2025-03-01T10:00");
            row(4, null, "2025-02-28T10:00");
            // The engine knows the time, and numbers its own records from the beginning.
            saved(new RecordRef("fake-growth", 1), OperationFixture.PATIENT, LocalDateTime.of(2025, 3, 1, 16, 0), LocalDateTime.of(2025, 3, 1, 16, 0), values("weight", "0"));
            saved(new RecordRef("fake-growth", 7), OperationFixture.PATIENT, LocalDateTime.of(2025, 3, 1, 8, 0), LocalDateTime.of(2025, 3, 1, 8, 0), values("weight", "0"));
            // Of a chart that was merged into this one.
            saved(new RecordRef("fakeGrowth", 5), 31, LocalDateTime.of(2025, 3, 1, 0, 0), LocalDateTime.of(2025, 4, 1, 8, 0), values("weight", "0"));
            var expected = new String[] {"fakeGrowth/3", "fakeGrowth/9", "fake-growth/7", "fakeGrowth/5", "fakeGrowth/2", "fake-growth/1", "fakeGrowth/4", "fakeGrowth/1"};

            assertThat(found(fixture.reading(), "order", "created")).containsExactly(expected);
            Collections.reverse(entries);
            assertThat(found(fixture.reading(), "order", "created")).as("whatever the history gives first").containsExactly(expected);
        }

        /** The history gives the last save first. */
        @Test
        void shouldKeepTheLastSaveFirst_forOneDayAndOneNumber() throws Exception {
            var day = LocalDateTime.of(2025, 3, 1, 0, 0);
            saved(new RecordRef("fakeGrowth", 4), OperationFixture.PATIENT, day, day.plusDays(9), values("weight", "0"));
            saved(new RecordRef("fake-growth", 4), OperationFixture.PATIENT, day.plusHours(16), day.plusHours(16), values("weight", "0"));

            assertThat(found(fixture.reading(), "order", "created")).containsExactly("fakeGrowth/4", "fake-growth/4");
        }

        @Test
        void shouldRefuseAnyOtherOrder_beforeTheFormIsUsed() {
            for (var known : List.of("edited", "created")) earlier.checkFixed(Map.of("form", "fakeGrowth", "fields", List.of("weight"), "order", known));
            for (var other : List.of("newest", "Created", "")) {
                assertThatThrownBy(() -> earlier.checkFixed(Map.of("form", "fakeGrowth", "fields", List.of("weight"), "order", other))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("order");
            }
        }

        /** Newest first. 10 to 69 are one record, 8 and 9 another one that began on another day. */
        @Test
        void shouldGiveFirstVersionAndChanges_ofEachRecord() throws Exception {
            var second = LocalDate.of(2026, 5, 1);
            var first = LocalDate.of(2024, 2, 1);
            version(69, second, values("weight", "3", "height", "9"));
            for (int id = 68; id > 12; id--) version(id, second, values("weight", "0", "height", "9"));
            version(12, second, values("weight", "0", "height", "9", "claim", "other"));
            version(11, second, values("height", "9"));
            version(10, second, values("weight", "", "height", "9"));
            version(9, first, values("weight", "0", "height", "9"));
            version(8, first, values("weight", "0", "height", "9"));

            var input = new HashMap<String, Object>(Map.of("form", "fakeGrowth", "fields", List.of("weight", "height"), "changes", true, "limit", new BigDecimal(50)));
            var complete = earlier.execute(fixture.reading(), input);
            var rows = complete.rows();

            // 11 repeats what 10 had, because an empty answer and none are the same here.
            assertThat(rows).extracting(row -> row.get("id")).containsExactly("fakeGrowth/69", "fakeGrowth/12", "fakeGrowth/10", "fakeGrowth/8");
            assertThat(rows).extracting(row -> row.get("answer.weight")).containsExactly("3", "0", null, "0");
            assertThat(rows.get(2)).containsAllEntriesOf(Map.of("answer.height", "9", "origin", "carlos", "created", second));
            assertThat(rows).noneMatch(row -> row.containsKey("more"));
            assertThat(complete.remarks()).isEmpty();

            // The open version comes first, also when nothing in it differs.
            var open = new OperationContext(fixture.user, "fake-growth", OperationFixture.PATIENT, null, OperationFixture.TODAY, ZoneId.systemDefault(), new RecordRef("fakeGrowth", 40), null);
            assertThat(earlier.execute(open, input).rows()).extracting(row -> row.get("id")).containsExactly("fakeGrowth/40", "fakeGrowth/12", "fakeGrowth/10", "fakeGrowth/8");
            input.put("limit", BigDecimal.TWO);
            var cut = earlier.execute(open, input);
            assertThat(cut.rows()).extracting(row -> row.get("id")).containsExactly("fakeGrowth/40", "fakeGrowth/12");
            assertThat(cut.rows()).allMatch(row -> Boolean.TRUE.equals(row.get("more")));
            assertThat(cut.remarks()).containsExactly(OperationResult.Remark.of("earlierVersions"));
        }

        /** The version at which a search stops is not the first one of the record. */
        @Test
        void shouldFindTheFirstVersion_ofARecordWithManyVersions() throws Exception {
            var day = LocalDate.of(2026, 5, 1);
            for (int id = 1100; id > 5; id--) version(id, day, values("weight", "3"));
            for (int id = 5; id > 0; id--) version(id, day, values("weight", "0"));

            var result = earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"), "changes", true, "limit", new BigDecimal(50)));

            assertThat(result.rows()).extracting(row -> row.get("id")).containsExactly("fakeGrowth/1100", "fakeGrowth/6", "fakeGrowth/1");
            assertThat(result.remarks()).isEmpty();
        }

        @Test
        void shouldFail_whenAVersionIsMissing() {
            doReturn(Map.of()).when(backend).excerpts(any(), anyInt(), any(), any());
            saved(8, OperationFixture.PATIENT, values("weight", "0"));
            assertRefused(() -> earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"), "changes", true)), "earlierForm");
        }

        @Test
        void shouldRefuseChanges_ofAGroupOrOfDistinctValues() {
            for (var other : List.of("group", "distinctBy")) {
                assertThatThrownBy(() -> earlier.checkFixed(Map.of("form", "fakeGrowth", "fields", List.of("weight"), "changes", true, other, "claim"))).hasMessageContaining("changes");
            }
            earlier.checkFixed(Map.of("form", "fakeGrowth", "fields", List.of("weight"), "changes", false, "distinctBy", "claim"));
        }

        @Test
        void shouldGiveOneRow_perEntryOfAGroup() throws Exception {
            saved(7, OperationFixture.PATIENT, new Answers(Map.of(), Map.of("visits", List.of(new Answers.Row("a", Map.of("weight", Answer.of("3.2"))),
                    new Answers.Row("b", Map.of("weight", Answer.NULL))))));

            var rows = earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"), "group", "visits")).rows();

            assertThat(rows).extracting(row -> row.get("row")).containsExactly("a", "b");
            assertThat(rows.getFirst()).containsEntry("answer.weight", "3.2");
            assertThat(rows.getLast()).doesNotContainKey("answer.weight");
        }

        @Test
        void shouldGiveNewestRecord_ofEachDistinctValue() throws Exception {
            saved(5, OperationFixture.PATIENT, values("claim", "A1", "weight", "5"));
            saved(4, OperationFixture.PATIENT, values("claim", "A1 ", "weight", "4"));
            saved(3, OperationFixture.PATIENT, values("claim", "", "weight", "3"));
            saved(2, OperationFixture.PATIENT, values("claim", "B2", "weight", "2"));
            saved(1, OperationFixture.PATIENT, values("claim", "C3", "weight", "1"));

            var rows = earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"), "distinctBy", "claim", "limit", BigDecimal.TWO)).rows();

            assertThat(rows).extracting(row -> row.get("answer.weight")).containsExactly("5", "2");
        }

        @Test
        void shouldSearchAllRecords_untilThereAreEnoughDistinctValues() throws Exception {
            for (int id = 200; id > 80; id--) saved(id, OperationFixture.PATIENT, values("claim", "A1", "weight", "9"));
            saved(2, OperationFixture.PATIENT, values("claim", "B2", "weight", "2"));
            saved(1, OperationFixture.PATIENT, values("claim", "C3", "weight", "1"));
            var input = new HashMap<String, Object>(Map.of("form", "fakeGrowth", "fields", List.of("weight"), "distinctBy", "claim", "limit", BigDecimal.TWO));

            var full = earlier.execute(fixture.reading(), input).rows();
            assertThat(full).extracting(row -> row.get("id")).containsExactly("fakeGrowth/200", "fakeGrowth/2");
            assertThat(full).allMatch(row -> Boolean.TRUE.equals(row.get("more")));

            input.put("limit", BigDecimal.TEN);
            var all = earlier.execute(fixture.reading(), input).rows();
            assertThat(all).extracting(row -> row.get("id")).containsExactly("fakeGrowth/200", "fakeGrowth/2", "fakeGrowth/1");
            assertThat(all).noneMatch(row -> row.containsKey("more"));
        }

        /** Its value could be one that is missing in the rows. */
        @Test
        void shouldFail_onlyWhenAnUnreadableRecordIsReached() throws Exception {
            saved(5, OperationFixture.PATIENT, values("claim", "A1", "weight", "5"));
            entries.add(new HistoryEntry(new RecordRef("fakeGrowth", 4), OperationFixture.PATIENT, null, "FAKE", null, null, null, false, null,
                    HandlerProblem.of(HandlerState.MISSING, null, null, "FAKE"), "/"));
            var input = new HashMap<String, Object>(Map.of("form", "fakeGrowth", "fields", List.of("weight"), "distinctBy", "claim"));

            assertThat(earlier.execute(fixture.reading(), input).rows()).extracting(row -> row.get("answer.weight")).containsExactly("5");
            input.put("limit", BigDecimal.TWO);
            assertRefused(() -> earlier.execute(fixture.reading(), input), "earlierForm");
        }

        @Test
        void shouldFail_whenARecordCannotBeRead() {
            entries.add(new HistoryEntry(new RecordRef("fakeGrowth", 7), OperationFixture.PATIENT, null, "FAKE", null, null, null, false, null,
                    HandlerProblem.of(HandlerState.MISSING, null, null, "FAKE"), "/"));
            assertRefused(() -> earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"))), "earlierForm");
        }

        /** Without its list such a record looks like one in which nothing was recorded. */
        @Test
        void shouldFail_whenTheListOfARecordCannotBeRead() throws Exception {
            var ref = new RecordRef("fakeGrowth", 7);
            var time = LocalDateTime.of(2026, 1, 1, 9, 0);
            entries.add(new HistoryEntry(ref, OperationFixture.PATIENT, "fake-growth", "FAKE", time, time, "102", false, null, null, "/"));
            when(backend.read(plan, OperationFixture.PATIENT, ref)).thenReturn(Optional.of(new StoredRecord(ref, OperationFixture.PATIENT, "102", time, time, null, "unknown",
                    values("height", "50"), List.of(), "f", true, true, null, null, null, Set.of("weight"))));

            assertRefused(() -> earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"), "group", "visits")), "earlierForm");
            assertRefused(() -> earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("height", "weight"), "changes", true)), "earlierForm");
            for (boolean changes : new boolean[] {true, false}) {
                assertThat(earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("height"), "changes", changes)).rows()).extracting(row -> row.get("answer.height")).containsExactly("50");
            }
        }

        /** The text can be stored in a relation that this site has lost. */
        @Test
        void shouldFail_whenAQuestionHasNoReadablePlaceAtThisSite() throws Exception {
            when(backend.unavailable(plan)).thenReturn(Set.of("height"));
            assertThat(earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("height")))).as("no record").isEqualTo(OperationResult.ok(List.of()));
            saved(7, OperationFixture.PATIENT, values("weight", "8.4"));

            for (var more : List.<Map<String, Object>>of(Map.of(), Map.of("group", "visits"), Map.of("changes", true))) {
                var input = new HashMap<>(more);
                input.putAll(Map.of("form", "fakeGrowth", "fields", List.of("weight", "height")));
                assertRefused(() -> earlier.execute(fixture.reading(), input), "earlierForm");
            }
            assertRefused(() -> earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"), "distinctBy", "height")), "earlierForm");
            assertThat(earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"))).rows()).extracting(row -> row.get("answer.weight")).containsExactly("8.4");
        }

        @Test
        void shouldReportFailure_whenTheHistoryOrTheQuestionIsUnknown() throws Exception {
            saved(7, OperationFixture.PATIENT, values("weight", "8.4"));
            assertThat(earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("pulse"))).state()).isEqualTo(OperationResult.State.FAILED);
            when(history.records(any(), anyInt(), anyString())).thenThrow(new HistoryUnavailable(HandlerProblem.of(HandlerState.STORAGE_UNAVAILABLE, null, null, "FAKE")));
            assertThat(earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"))).state()).isEqualTo(OperationResult.State.FAILED);
        }

        @Test
        void shouldGiveNothing_whenTheUserMayNotReadForms() throws Exception {
            when(history.records(any(), anyInt(), anyString())).thenThrow(new SecurityException("missing required sec object (_form)"));
            assertThat(earlier.execute(fixture.reading(), Map.of("form", "fakeGrowth", "fields", List.of("weight"))).state()).isEqualTo(OperationResult.State.DENIED);
        }
    }

    @Nested
    @DisplayName("Laboratory report of a request")
    class Request {
        private final Hl7TextInfoDao reports = mock(Hl7TextInfoDao.class);
        private final LabRequestReportLinkDao links = mock(LabRequestReportLinkDao.class);
        private final PatientLabRoutingDao routing = mock(PatientLabRoutingDao.class);
        private final RecordDirectory records = mock(RecordDirectory.class);
        private final FormOperation linked = new LinkedReportOperation(fixture.security, reports, links, records);
        private final FormOperation link = new RequisitionLinkOperation(fixture.security, routing, links, records);

        private Object[] report(int number, String discipline, String date) {
            var report = new Hl7TextInfo();
            report.setLabNumber(number);
            report.setDiscipline(discipline);
            report.setObrDate(date);
            report.setReportStatus("F");
            return new Object[] {report, null};
        }

        private static io.github.carlos_emr.carlos.commn.model.LabRequestReportLink link(String table, Integer request, String reportTable, int report) {
            var link = new io.github.carlos_emr.carlos.commn.model.LabRequestReportLink();
            link.setRequestTable(table);
            link.setRequestId(request);
            link.setReportTable(reportTable);
            link.setReportId(report);
            return link;
        }

        /** The record of the fixture is kept in a relation that has another name than its source. */
        private void relation(String table) {
            var source = mock(HistorySource.class);
            var relation = mock(HistorySource.Relation.class);
            when(relation.table()).thenReturn(table);
            when(source.relations()).thenReturn(Map.of("record", relation));
            when(records.source("example")).thenReturn(Optional.of(source));
        }

        @Test
        void shouldMarkReports_thatAnswerTheOpenRequest() throws Exception {
            relation("formFakeRequest");
            when(reports.findByDemographicId(OperationFixture.PATIENT)).thenReturn(List.of(report(20, "CHEM", "2026-02-01 08:00:00"), report(30, "HEM", "unknown"), report(10, "MICRO", "2026-01-01")));
            when(links.findByRequestTableAndRequestId("formFakeRequest", 9)).thenReturn(List.of(link("formFakeRequest", 9, "hl7TextMessage", 20), link("formFakeRequest", 9, "other", 10)));

            var rows = linked.execute(fixture.saved(), Map.of("kind", "labReport")).rows();

            assertThat(rows).extracting(row -> row.get("id")).containsExactly("30", "20", "10");
            assertThat(rows).extracting(row -> row.get("linked")).containsExactly(false, true, false);
            assertThat(rows.getFirst()).doesNotContainKey("date");
            assertThat(rows.get(1)).containsEntry("date", LocalDate.of(2026, 2, 1)).containsEntry("name", "CHEM").containsEntry("status", "F");
            assertThat(linked.execute(fixture.saved(), Map.of("kind", "labReport", "linkedOnly", true)).rows()).hasSize(1);
            assertThat(linked.execute(fixture.reading(), Map.of("kind", "labReport", "linkedOnly", true)).rows()).isEmpty();
            assertThat(linked.execute(fixture.reading(), Map.of("kind", "labReport", "limit", BigDecimal.ONE)).rows()).extracting(row -> row.get("id")).containsExactly("30");
        }

        @Test
        void shouldLinkReport_onceToTheSavedRecord() throws Exception {
            when(routing.findLabNosForDemographic(OperationFixture.PATIENT, "HL7", List.of(20))).thenReturn(List.of(20));
            try (MockedStatic<SpringUtils> _ = mockStatic(SpringUtils.class); var store = mockStatic(LabRequestReportLink.class); var audit = mockStatic(LogAction.class)) {
                store.when(() -> LabRequestReportLink.getIdByReport("hl7TextMessage", 20L)).thenReturn(null);

                assertThat(fixture.write(link, Map.of("report", "20", "requested", LocalDate.of(2026, 1, 5))).rows()).containsExactly(Map.of("id", "20"));
                store.verify(() -> LabRequestReportLink.save("example", 9L, "2026-01-05", "hl7TextMessage", 20L));

                when(links.findByReportTableAndReportId("hl7TextMessage", 20)).thenReturn(List.of(link("example", 9, "hl7TextMessage", 20)));
                assertThat(fixture.write(link, Map.of("report", "20", "requested", OperationFixture.TODAY)).rows()).containsExactly(Map.of("id", "20"));

                when(links.findByReportTableAndReportId("hl7TextMessage", 20)).thenReturn(List.of(link("eform_data", 3, "hl7TextMessage", 20)));
                assertRefused(() -> fixture.write(link, Map.of("report", "20", "requested", OperationFixture.TODAY)), "reportLinked");

                store.verify(() -> LabRequestReportLink.save(anyString(), anyLong(), anyString(), anyString(), anyLong()), times(1));
                store.verify(() -> LabRequestReportLink.update(anyLong(), anyString(), anyLong(), anyString()), never());
                audit.verify(() -> LogAction.addLogStrict(any(), any(), any(), any(), any(), any(), any()), times(1));
            }
        }

        @Test
        void shouldLinkNothing_whenNoReportIsNamed() {
            assertUnanswered(() -> fixture.write(link, Map.of("report", " ", "requested", OperationFixture.TODAY)), "report");
            verifyNoInteractions(routing, links);
        }

        @Test
        void shouldReuseRow_ofAnUnlinkedReport() throws Exception {
            when(routing.findLabNosForDemographic(OperationFixture.PATIENT, "HL7", List.of(20))).thenReturn(List.of(20));
            when(links.findByReportTableAndReportId("hl7TextMessage", 20)).thenReturn(List.of(link(null, null, "hl7TextMessage", 20)));
            try (MockedStatic<SpringUtils> _ = mockStatic(SpringUtils.class); var store = mockStatic(LabRequestReportLink.class); var _ = mockStatic(LogAction.class)) {
                store.when(() -> LabRequestReportLink.getIdByReport("hl7TextMessage", 20L)).thenReturn(77L);
                fixture.write(link, Map.of("report", "20", "requested", OperationFixture.TODAY));
                store.verify(() -> LabRequestReportLink.update(77L, "example", 9L, "2026-03-09"));
            }
        }

        @Test
        void shouldRefuseReport_ofAnotherChart() {
            for (var report : List.of("20", "0", "x1", "99999999999")) {
                assertRefused(() -> fixture.write(link, Map.of("report", report, "requested", OperationFixture.TODAY)), "reportMissing");
            }
            fixture.deny("_lab", "w");
            assertThatThrownBy(() -> fixture.write(link, Map.of("report", "20", "requested", OperationFixture.TODAY))).isInstanceOf(SecurityException.class).hasMessageContaining("_lab");
        }
    }
}
