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
package io.github.carlos_emr.carlos.form.engine.availability;

import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;

import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.FREE;
import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.OPEN;
import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.day;
import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport.Kind;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport.Line;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog.Installed;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory.SavedRelease;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory.Usage;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch.Reason;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

@Tag("unit")
@DisplayName("Administration report on forms")
class AvailabilityReportLoaderUnitTest {
    private static final Usage SEVEN = new Usage(7, day("2024-05-06"));
    private final FakeForms site = new FakeForms();
    private Instant now = Instant.parse("2026-01-02T03:04:05Z");
    private final AvailabilityReportLoader loader = new AvailabilityReportLoader(site, site.availability(), site, site.registry, new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    });

    private List<Line> lines() {
        return loader.load(true).lines();
    }

    private Line line(Kind kind) {
        return lines().stream().filter(line -> line.kind() == kind).reduce((_, _) -> {
            throw new AssertionError("several lines of " + kind);
        }).orElseThrow();
    }

    private void installed(String id, String state, boolean required, HandlerProblem problem, String... sources) {
        site.installed.add(new Installed(id, "1.0.0", "m-" + id, state, required, Set.of(sources), problem));
    }

    private static HandlerProblem problem(HandlerState state, String id) {
        return HandlerProblem.of(state, id, "FAKE " + id, "FAKE detail");
    }

    @Nested
    @DisplayName("Installed forms")
    class Forms {
        @Test
        void shouldCountTheRecordsOfARelease_whenTheFormWorks() {
            site.install("one");
            installed("one", "active", false, null);
            site.releaseUsage.put("m-one", SEVEN);

            assertThat(line(Kind.FORM)).isEqualTo(new Line(Kind.FORM, "FAKE one", "one", "1.0.0", "active", false, "AVAILABLE", false, 7L,
                    day("2024-05-06"), null, null));
        }

        @Test
        void shouldNameAnUnusedForm_whenNoRecordNeedsIt() {
            site.install("one");
            installed("one", "active", false, null);

            assertThat(line(Kind.FORM)).extracting(Line::state, Line::needsAttention, Line::records).containsExactly("UNUSED", false, 0L);
        }

        @Test
        void shouldNotCallAFormUnused_whenItOpensRecordsOfItsSource() {
            site.describe("a");
            site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
            installed("map", "active", false, null, "a");
            site.usage.put("a", SEVEN);

            assertThat(line(Kind.FORM).state()).isEqualTo("AVAILABLE");
            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention, Line::records, Line::opener).containsExactly("AVAILABLE", false, 7L, "map");
        }

        /** An absent or withdrawn form is only missed when the site requires it or a record needs it. */
        @ParameterizedTest
        @CsvSource({"MISSING,false,false,false", "MISSING,true,false,true", "MISSING,false,true,true", "REVOKED,false,false,false", "REVOKED,false,true,true",
                "INVALID,false,false,true", "UNREADABLE,false,false,true", "UNSUPPORTED,false,false,true", "NOT_APPROVED,false,false,true"})
        void shouldAskForAttention_whenSomebodyMissesTheForm(HandlerState state, boolean required, boolean used, boolean expected) {
            installed("one", "active", required, problem(state, "one"));
            if (used) site.releaseUsage.put("m-one", SEVEN);

            assertThat(line(Kind.FORM)).extracting(Line::state, Line::needsAttention, Line::required, Line::label, Line::detail)
                    .containsExactly(state.name(), expected, required, "FAKE one", "FAKE detail");
        }

        @Test
        void shouldCompareTheDatabase_forAnActiveForm() {
            site.install("one");
            installed("one", "active", false, null);
            site.unverified.put("one", new StorageMismatch(Reason.COLUMN_MISSING, "form_one.fake"));

            assertThat(line(Kind.FORM)).extracting(Line::state, Line::needsAttention, Line::detail)
                    .containsExactly("STORAGE_MISMATCH", true, "COLUMN_MISSING form_one.fake");
        }

        @Test
        void shouldAddALine_forAnOlderPresentationThatDoesNotFit() {
            site.presents(site.install("one", "a", FREE, entry("one", "FAKE one", true, 1)), "early", "late");
            installed("one", "active", true, null);
            site.unreadable.put("late", new StorageMismatch(Reason.COLUMN_MISSING, "Relation form_a has no column fake_size"));

            assertThat(lines()).filteredOn(line -> line.kind() == Kind.FORM).containsExactly(
                    new Line(Kind.FORM, "FAKE one", "one", "1.0.0", "active", true, "STORAGE_MISMATCH", true, null, null, null,
                            "the records of the presentation \"late\" cannot be opened: COLUMN_MISSING Relation form_a has no column fake_size"),
                    new Line(Kind.FORM, "FAKE one", "one", "1.0.0", "active", true, "UNUSED", false, 0L, null, null, null));
        }

        /** What the site has decided itself stands there as a statement, or the report would ask for attention for ever. */
        @Test
        void shouldAskForAttention_unlessTheSiteLetsAnOlderSourceOnlyBeRead() {
            site.presents(site.install("one", "a", FREE, entry("one", "FAKE one", true, 1)), "early", "late");
            installed("one", "active", true, null);
            site.unwritable.put("early", new StorageMismatch(Reason.NOT_GRANTED, "Source a does not accept new records"));
            site.unwritable.put("late", new StorageMismatch(Reason.ENGINE, "Relation form_a cannot take part in a transaction"));

            assertThat(lines()).filteredOn(line -> line.kind() == Kind.FORM).containsExactlyInAnyOrder(
                    new Line(Kind.FORM, "FAKE one", "one", "1.0.0", "active", true, "UNUSED", false, 0L, null, null, null),
                    new Line(Kind.FORM, "FAKE one", "one", "1.0.0", "active", true, "AVAILABLE", false, null, null, null,
                            "the records of the presentation \"early\" can be read, new versions cannot be saved: Source a does not accept new records"),
                    new Line(Kind.FORM, "FAKE one", "one", "1.0.0", "active", true, "STORAGE_MISMATCH", true, null, null, null,
                            "the records of the presentation \"late\" can be read, new versions cannot be saved: ENGINE Relation form_a cannot take part in a transaction"));
        }

        /** The form itself does not fit then. One line says so. */
        @Test
        void shouldNotRepeatAFault_whenTheFormHasItToo() {
            site.presents(site.install("one", "a", FREE, entry("one", "FAKE one", true, 1)), "early");
            installed("one", "active", false, null);
            site.unverified.put("one", new StorageMismatch(Reason.COLUMN_MISSING, "FAKE column"));
            site.unreadable.put("early", new StorageMismatch(Reason.COLUMN_MISSING, "FAKE column"));

            assertThat(line(Kind.FORM).detail()).isEqualTo("COLUMN_MISSING FAKE column");
        }

        @Test
        void shouldReportTheInstallationItself_whenItCannotBeRead() {
            site.formProblems.put("policy", new HandlerProblem(HandlerState.UNREADABLE, null, null, "", "policy.json"));

            assertThat(line(Kind.SYSTEM)).extracting(Line::state, Line::needsAttention, Line::detail).containsExactly("UNREADABLE", true, "policy.json");
        }

        /** Nothing is wrong with the database or a form then, so the administrator must not be sent to look there. */
        @Test
        void shouldNameTheEntryOfTheSiteInventory_whenItWasNotApplied() {
            site.formProblems.put("inventory", new HandlerProblem(HandlerState.STORAGE_MISMATCH, null, "formFake", "", "inventory.json formFake: FAKE reason"));

            assertThat(line(Kind.SYSTEM)).extracting(Line::label, Line::key, Line::state, Line::needsAttention, Line::detail)
                    .containsExactly("formFake", "inventory.json", "NOT_APPLIED", true, "inventory.json formFake: FAKE reason");
        }

        @Test
        void shouldNotRepeatAProblem_whenTheFormAlreadyShowsIt() {
            HandlerProblem fault = problem(HandlerState.INVALID, "one");
            installed("one", "active", false, fault);
            site.formProblems.put("one", fault);

            assertThat(lines()).singleElement().extracting(Line::kind).isEqualTo(Kind.FORM);
        }
    }

    @Nested
    @DisplayName("Saved records")
    class Records {
        @Test
        void shouldNameTheRelease_whenItIsNoLongerInstalled() {
            site.install("one");
            installed("one", "active", false, null);
            site.releaseUsage.put("m-old", SEVEN);
            site.savedReleases.put("m-old", new SavedRelease("one", "0.9.0", "FAKE old name"));

            assertThat(line(Kind.RELEASE)).isEqualTo(new Line(Kind.RELEASE, "FAKE old name", "one", "0.9.0", null, false, "RELEASE_MISSING", true, 7L,
                    day("2024-05-06"), null, "release m-old"));
        }

        @Test
        void shouldAskForAForm_whenRecordsHaveNone() {
            site.describe("a");
            site.usage.put("a", SEVEN);

            assertThat(line(Kind.SOURCE)).extracting(Line::label, Line::key, Line::state, Line::needsAttention, Line::records)
                    .containsExactly("FAKE history a", "a", "MISSING", true, 7L);
        }

        @Test
        void shouldStayQuiet_whenASourceHasNoRecords() {
            site.describe("a");

            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention, Line::records).containsExactly("EMPTY", false, 0L);
        }

        @Test
        void shouldAcceptTheReaderOfCarlos_forARegisteredRelation() {
            site.describe("a");
            site.usage.put("a", SEVEN);
            site.register("FAKE name", "../form/formDischargeSummary.jsp?demographic_no=", "form_a", 1);

            assertThat(line(Kind.SOURCE)).extracting(Line::label, Line::state, Line::needsAttention).containsExactly("FAKE name", "BUILT_IN", false);
        }

        @Test
        void shouldReportARelation_whenNobodyDescribedIt() {
            site.register("FAKE name", "../form/none.jsp?demographic_no=", "formUndescribed", 0);
            site.usage.put("formUndescribed", SEVEN);

            assertThat(line(Kind.SOURCE)).extracting(Line::label, Line::key, Line::state, Line::needsAttention, Line::records)
                    .containsExactly("FAKE name", "formUndescribed", "UNDESCRIBED", true, 7L);
        }

        @Test
        void shouldOnlyMissARelation_whenTheSiteUsesIt() {
            site.describe("a");
            site.failures.put("a", new StorageMismatch(Reason.RELATION_MISSING, "form_a"));
            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention, Line::records).containsExactly("NOT_PRESENT", false, null);

            site.register("FAKE name", "../form/none.jsp?demographic_no=", "form_a", 0);
            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention).containsExactly("STORAGE_MISMATCH", true);
        }

        @Test
        void shouldCountRecordsThatTheChartLeavesOut_whenTheSourceIsSuppressed() {
            site.describe("a", OPEN, HistorySource.Listing.SUPPRESSED);
            site.usage.put("a", SEVEN);
            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention, Line::records).containsExactly("NOT_LISTED", false, 7L);
            assertThat(line(Kind.SOURCE).detail()).endsWith("listed = 'suppressed'");

            site.install("note", "a", FREE, entry("note", "FAKE note", true, 1));
            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention, Line::opener).containsExactly("SHOWN_AGAIN", false, "note");
        }

        /** The chart shows what an installed form opens, so a clinic that had decided otherwise has to be told. */
        @Test
        void shouldAskForAttention_whenAFormReopensWhatTheClinicHadSuppressed() {
            site.describe("a", OPEN, HistorySource.Listing.SUPPRESSED);
            site.siteSources.add("a");
            site.usage.put("a", SEVEN);
            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention).containsExactly("NOT_LISTED", false);

            site.install("note", "a", FREE, entry("note", "FAKE note", true, 1));
            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention, Line::records, Line::opener, Line::detail)
                    .containsExactly("SHOWN_AGAIN", true, 7L, "note", "listed = 'suppressed' by the site inventory");

            site.usage.put("a", new Usage(0, null));
            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention).containsExactly("AVAILABLE", false);
        }

        /** What the page tells the clinic to do about the line above. */
        @Test
        void shouldBeContent_whenTheClinicConfirmsAReopenedSource() {
            site.describe("a");
            site.siteSources.add("a");
            site.usage.put("a", SEVEN);
            site.install("note", "a", FREE, entry("note", "FAKE note", true, 1));

            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention).containsExactly("AVAILABLE", false);
        }

        @Test
        void shouldReportNoFault_whenASuppressedRelationDoesNotExist() {
            site.describe("a", OPEN, HistorySource.Listing.SUPPRESSED);
            site.register("FAKE name", "../form/none.jsp?demographic_no=", "form_a", 0);
            site.failures.put("a", new StorageMismatch(Reason.RELATION_MISSING, "form_a"));

            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention, Line::records).containsExactly("NOT_PRESENT", false, null);
        }

        @Test
        void shouldKeepTheOrdinaryState_whenRecordsAreOpenedFromElsewhere() {
            site.describe("a", OPEN, HistorySource.Listing.DIRECT);
            site.usage.put("a", SEVEN);

            assertThat(line(Kind.SOURCE)).extracting(Line::state, Line::needsAttention, Line::records).containsExactly("MISSING", true, 7L);
            assertThat(line(Kind.SOURCE).detail()).endsWith("listed = 'direct'");

            site.register("FAKE name", "../form/none.jsp?demographic_no=", "form_a", 0);
            assertThat(line(Kind.SOURCE).detail()).endsWith("listed = 'direct', shown because the site registered it");
        }
    }

    @Nested
    @DisplayName("Failures and other lines")
    class Failures {
        @Test
        void shouldKeepOtherSources_whenOneCannotBeCounted() {
            site.describe("a");
            site.describe("b");
            site.usage.put("b", SEVEN);
            site.failures.put("a", new StorageMismatch(Reason.UNAVAILABLE, "FAKE"));

            assertThat(lines()).extracting(Line::key, Line::state, Line::records)
                    .containsExactly(tuple("a", "STORAGE_UNAVAILABLE", null), tuple("b", "MISSING", 7L));
        }

        @Test
        void shouldSayThatSourcesAreUnknown_whenTheInventoryFails() {
            site.install("one");
            installed("one", "active", false, null);
            site.inventoryFails = true;

            assertThat(lines()).extracting(Line::kind).containsExactly(Kind.SYSTEM, Kind.FORM);
            assertThat(lines().getFirst()).extracting(Line::state, Line::needsAttention, Line::records).containsExactly("STORAGE_UNAVAILABLE", true, null);
        }

        @Test
        void shouldNotShowZero_whenRecordsCouldNotBeCounted() {
            site.install("one");
            installed("one", "active", false, null);
            site.countFails = true;

            assertThat(line(Kind.FORM)).extracting(Line::state, Line::records).containsExactly("AVAILABLE", null);
            assertThat(line(Kind.SYSTEM).needsAttention()).isTrue();
        }

        @Test
        void shouldOnlyAskAboutWork_whenItFailed() {
            site.deliveries.put("PENDING", 3L);
            site.deliveries.put("FAILED", 2L);

            assertThat(lines()).extracting(Line::kind, Line::state, Line::needsAttention, Line::records).containsExactly(
                    tuple(Kind.DELIVERY, "FAILED", true, 2L), tuple(Kind.DELIVERY, "PENDING", false, 3L));
        }

        @Test
        void shouldReportAMenuEntry_whenNothingAnswersIt() {
            site.install("one");
            site.register("FAKE installed", "/form/one?demographic_no=", null, 1);
            site.register("FAKE gone", "../form/none.jsp?demographic_no=", null, 2);
            site.register("FAKE hidden", "../form/none2.jsp?demographic_no=", null, 0);
            site.register("FAKE elsewhere", "https://example.invalid/", null, 3);

            assertThat(line(Kind.MENU)).extracting(Line::label, Line::state, Line::needsAttention).containsExactly("FAKE gone", "MISSING", true);
        }

        @ParameterizedTest
        @EnumSource(HandlerState.class)
        void shouldNeverNameAPatient_forAnyState(HandlerState state) {
            site.describe("a");
            site.row("a", 987654, "2020-01-01");
            site.sourceProblems.put("a", problem(state, "map"));
            site.usage.put("a", SEVEN);

            assertThat(lines().toString()).doesNotContain("987654").doesNotContain("demographic");
        }
    }

    @Nested
    @DisplayName("Reuse")
    class Reuse {
        @Test
        void shouldCountAgain_whenAskedOrOld() {
            site.describe("a");
            AvailabilityReport first = loader.load(false);
            assertThat(first.created()).isEqualTo("2026-01-02T03:04:05");
            now = now.plus(Duration.ofMinutes(4));
            assertThat(loader.load(false)).isSameAs(first);

            AvailabilityReport asked = loader.load(true);
            assertThat(asked).isNotSameAs(first);
            now = now.plus(Duration.ofMinutes(5));
            assertThat(loader.load(false)).isNotSameAs(asked);
        }

        @Test
        void shouldCountAgain_whenOtherFormsAreInstalled() {
            AvailabilityReport first = loader.load(false);
            site.generation = "two";
            assertThat(loader.load(false)).isNotSameAs(first).extracting(AvailabilityReport::generation).isEqualTo("two");
        }
    }
}
