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
import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.entry;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

@Tag("unit")
@DisplayName("Whether a form can be used")
class FormAvailabilityUnitTest {
    private static final RecordRef ROW = new RecordRef("a", 1);
    private final FakeForms site = new FakeForms();
    private Instant now = Instant.parse("2026-01-31T12:00:00Z");
    private final FormAvailability availability = new FormAvailability(site, List.of(site), () -> now);

    @Test
    void shouldUseTheForm_forNewLatestAndSavedRecords() {
        FormPlan plan = site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));

        assertThat(availability.toStart("map")).isEqualTo(new FormAvailability.Handler(plan, null));
        assertThat(availability.toRead(ROW, null, null)).isEqualTo(new FormAvailability.Handler(plan, null));
        assertThat(availability.toRead(ROW, "map", plan.manifest())).isEqualTo(new FormAvailability.Handler(plan, null));
        assertThat(availability.toStart("map").state()).isEqualTo(HandlerState.AVAILABLE);
    }

    /** Every state that the catalogue reports, for a new record, an unpinned row and a record of that release. */
    @ParameterizedTest
    @EnumSource(value = HandlerState.class, names = {"AVAILABLE", "STORAGE_MISMATCH", "STORAGE_UNAVAILABLE"}, mode = EnumSource.Mode.EXCLUDE)
    void shouldGiveTheReasonOfTheCatalogue_forEveryUse(HandlerState state) {
        HandlerProblem problem = HandlerProblem.of(state, "map", "FAKE map", "file");
        site.formProblems.put("map", problem);
        site.sourceProblems.put("a", problem);
        site.releaseProblems.put("m-map", problem);

        assertThat(availability.toStart("map").state()).isEqualTo(state);
        assertThat(availability.toRead(ROW, null, null).state()).isEqualTo(state);
        assertThat(availability.toRead(ROW, "map", "m-map").state()).isEqualTo(state);
        assertThat(state.canStart()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(StorageMismatch.Reason.class)
    void shouldBlockEveryUse_whenTheLiveStorageDiffers(StorageMismatch.Reason reason) {
        site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
        site.unverified.put("map", new StorageMismatch(reason, "form_a"));
        HandlerState expected = reason == StorageMismatch.Reason.UNAVAILABLE ? HandlerState.STORAGE_UNAVAILABLE : HandlerState.STORAGE_MISMATCH;

        assertThat(availability.toStart("map").state()).isEqualTo(expected);
        assertThat(availability.toRead(ROW, null, null).state()).isEqualTo(expected);
        assertThat(availability.toRead(ROW, "map", "m-map").state()).isEqualTo(expected);
        assertThat(availability.toStart("map").problem().detail()).isEqualTo(reason + " form_a");
    }

    /** New entries and the records of the first presentation have nothing to do with an older one. */
    @Test
    void shouldKeepTheForm_whenOnlyAnOlderPresentationDiffers() {
        FormPlan plan = site.presents(site.install("map", "a", FREE, entry("map", "FAKE map", true, 1)), "early", "late");
        assertThat(availability.olderPresentations(plan)).isEmpty();
        site.unreadable.put("early", new StorageMismatch(StorageMismatch.Reason.COLUMN_TYPE, "Column fake_size is not a text"));

        assertThat(availability.toStart("map").state()).isEqualTo(HandlerState.AVAILABLE);
        assertThat(availability.toRead(ROW, null, null).state()).isEqualTo(HandlerState.AVAILABLE);
        assertThat(availability.olderPresentations(plan)).singleElement().extracting(HandlerProblem::state, HandlerProblem::formId, HandlerProblem::label, HandlerProblem::detail)
                .containsExactly(HandlerState.STORAGE_MISMATCH, "map", "FAKE map", "the records of the presentation \"early\" cannot be opened: COLUMN_TYPE Column fake_size is not a text");
    }

    /** That a site lets CARLOS only read an older source is its decision. Nobody decides that a relation loses its transactions. */
    @ParameterizedTest
    @CsvSource({"ENGINE,STORAGE_MISMATCH,ENGINE FAKE reason", "RELATION_MISSING,STORAGE_MISMATCH,RELATION_MISSING FAKE reason", "COLUMN_MISSING,STORAGE_MISMATCH,COLUMN_MISSING FAKE reason",
            "COLUMN_TYPE,STORAGE_MISMATCH,COLUMN_TYPE FAKE reason", "NOT_GRANTED,AVAILABLE,FAKE reason"})
    void shouldTellThatRecordsCanOnlyBeRead_whenAnOlderPresentationCannotBeSaved(StorageMismatch.Reason reason, HandlerState state, String detail) {
        FormPlan plan = site.presents(site.install("map", "a", FREE, entry("map", "FAKE map", true, 1)), "early", "late");
        site.unwritable.put("early", new StorageMismatch(reason, "FAKE reason"));

        assertThat(availability.toStart("map").state()).isEqualTo(HandlerState.AVAILABLE);
        assertThat(availability.toRead(ROW, null, null).state()).isEqualTo(HandlerState.AVAILABLE);
        assertThat(availability.olderPresentations(plan)).singleElement().extracting(HandlerProblem::state, HandlerProblem::formId, HandlerProblem::label, HandlerProblem::detail)
                .containsExactly(state, "map", "FAKE map", "the records of the presentation \"early\" can be read, new versions cannot be saved: " + detail);
    }

    /** Nobody knows then whether anything can be saved, so nothing is said about it. */
    @Test
    void shouldNotPromiseReading_whenTheDatabaseDoesNotAnswer() {
        FormPlan plan = site.presents(site.install("map", "a", FREE, entry("map", "FAKE map", true, 1)), "early");
        site.unwritable.put("early", new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "FAKE reason"));

        assertThat(availability.olderPresentations(plan)).singleElement().extracting(HandlerProblem::state, HandlerProblem::detail)
                .containsExactly(HandlerState.STORAGE_UNAVAILABLE, "the records of the presentation \"early\" cannot be opened: UNAVAILABLE FAKE reason");
    }

    /** Each presentation of a release has its own result, and a repair is noticed as for the form itself. */
    @Test
    void shouldCompareThePresentation_thatShowsARecord() {
        FormPlan plan = site.presents(site.install("map", "a", FREE, entry("map", "FAKE map", true, 1)), "early", "late");
        FormPlan early = plan.alternates().get("early");
        site.unwritable.put("early", new StorageMismatch(StorageMismatch.Reason.ENGINE, "FAKE reason"));

        assertThat(availability.toWrite(plan, early)).extracting(FormAvailability.Handler::plan, FormAvailability.Handler::state).containsExactly(early, HandlerState.STORAGE_MISMATCH);
        assertThat(availability.toWrite(plan, plan.alternates().get("late")).problem()).isNull();
        assertThat(availability.toWrite(plan, plan).problem()).isNull();
        site.unwritable.clear();
        now = now.plusSeconds(29);
        assertThat(availability.toWrite(plan, early).problem()).isNotNull();
        now = now.plusSeconds(2);
        assertThat(availability.toWrite(plan, early).problem()).isNull();
    }

    @Test
    void shouldBeMissing_whenNothingIsInstalled() {
        assertThat(availability.toStart("map").state()).isEqualTo(HandlerState.MISSING);
        assertThat(availability.toRead(ROW, null, null).state()).isEqualTo(HandlerState.MISSING);
        assertThat(availability.toRead(ROW, "map", "m-old").state()).isEqualTo(HandlerState.MISSING);
    }

    @Test
    void shouldNotUseAnotherRelease_forASavedRecord() {
        site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));

        FormAvailability.Handler handler = availability.toRead(ROW, "map", "m-old");

        assertThat(handler.plan()).isNull();
        assertThat(handler.state()).isEqualTo(HandlerState.RELEASE_MISSING);
        assertThat(handler.problem().detail()).isEqualTo("release m-old");
    }

    /** The compiler refuses such a package. A release from elsewhere must not lead to "this patient has no such record". */
    @Test
    void shouldBeFaulty_whenNoPresentationReadsAClaimedSource() {
        FormPlan plan = site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
        site.readers.put("old", plan);

        assertThat(availability.toRead(new RecordRef("a", 1), null, null).state()).isEqualTo(HandlerState.AVAILABLE);
        assertThat(availability.toRead(new RecordRef("old", 1), null, null).problem()).extracting(HandlerProblem::state, HandlerProblem::formId)
                .containsExactly(HandlerState.INVALID, "map");
        assertThat(availability.toRead(new RecordRef("old", 1), "map", plan.manifest()).state()).isEqualTo(HandlerState.INVALID);
        assertThat(availability.toRead(new RecordRef("map", 1), "map", plan.manifest()).state()).isEqualTo(HandlerState.AVAILABLE);
    }

    @Test
    void shouldNoticeARepair_withinHalfAMinute() {
        site.install("note");
        site.unverified.put("note", new StorageMismatch(StorageMismatch.Reason.COLUMN_MISSING, "x"));
        assertThat(availability.toStart("note").problem()).isNotNull();
        site.unverified.clear();

        now = now.plusSeconds(29);
        assertThat(availability.toStart("note").problem()).isNotNull();
        now = now.plusSeconds(2);
        assertThat(availability.toStart("note").problem()).isNull();
    }

    @Test
    void shouldCheckStorageAgain_afterAnotherInstallation() {
        site.install("note");
        assertThat(availability.toStart("note").problem()).isNull();
        site.unverified.put("note", new StorageMismatch(StorageMismatch.Reason.COLUMN_MISSING, "x"));
        assertThat(availability.toStart("note").problem()).isNull();

        site.generation = "two";

        assertThat(availability.toStart("note").state()).isEqualTo(HandlerState.STORAGE_MISMATCH);
    }

    @Test
    void shouldBeUnsupported_withoutAStorageForTheForm() {
        site.install("note");

        assertThat(new FormAvailability(site, List.of()).toStart("note").state()).isEqualTo(HandlerState.UNSUPPORTED);
    }

    @ParameterizedTest
    @EnumSource(HandlerState.class)
    void shouldExplainEveryState_inEveryLanguage(HandlerState state) {
        for (String language : List.of("en", "fr", "es", "pl", "pt-BR")) {
            String sentence = HandlerProblem.of(state, null, null, null).in(Locale.forLanguageTag(language), null).clinical();
            assertThat(sentence).isNotBlank().isEqualTo(
                    ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language)).getString("form.engine.state." + state));
        }
    }
}
