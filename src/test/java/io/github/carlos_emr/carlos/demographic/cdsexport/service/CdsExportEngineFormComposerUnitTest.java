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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRendering;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRevision;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryOccurrenceService.PrintRefusal;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportEngineFormComposer.Paper;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.compiler.SampleRourke;
import io.github.carlos_emr.carlos.form.engine.lifecycle.CapturedReportService;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ReportCommand;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.store.CapturedRecord;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/** The release that wrote the answers and the one that may present them are separate identities. */
@Tag("unit")
@Tag("cds-export")
class CdsExportEngineFormComposerUnitTest {
    private static final String TABLE = "formRourke2017";
    private static final String MISSING = "c".repeat(64);
    private static final String EARLIER = "d".repeat(64);
    private static final byte[] PAPER = {'%', 'P', 'D', 'F'};
    private final CapturedReportService reports = mock(CapturedReportService.class);
    private final FormCatalog catalog = mock(FormCatalog.class);
    private final RecordDirectory directory = mock(RecordDirectory.class);
    private final LoggedInInfo reader = new LoggedInInfo();
    private final CdsExportEngineFormComposer composer = engine(reports, catalog, directory);
    private FormPlan plan;

    static CdsExportEngineFormComposer engine(Object... components) {
        var beans = new DefaultListableBeanFactory();
        for (var bean : components) beans.registerSingleton(bean.getClass().getName(), bean);
        return new CdsExportEngineFormComposer(beans.getBeanProvider(CapturedReportService.class),
                beans.getBeanProvider(FormCatalog.class), beans.getBeanProvider(RecordDirectory.class));
    }

    static HistorySource source(String key, String table) {
        var relation = new HistorySource.Relation(table, "ID", "demographic_no", null, null, null, null, Map.of());
        return new HistorySource(key, "FAKE", Set.of(), "carlos", Map.of("record", relation), false,
                new HistorySource.Access(List.of(), Set.of(), false), HistorySource.Listing.LISTED, HistorySource.Write.APPEND, 0);
    }

    private ReportRevision saved(String digest) {
        return new ReportRevision(27, TABLE, 12, plan.id(), plan.edition(), digest);
    }

    private ReportRevision legacy() {
        return new ReportRevision(27, TABLE, 12, null, null, null);
    }

    private ReportRevision capture(ReportRevision visit) {
        return visit.withRendering(composer.resolve(visit));
    }

    private CapturedRecord rows(ReportRevision visit) {
        return new CapturedRecord(TABLE, visit.digest(), Map.of("ID", "12"), Map.of());
    }

    @BeforeEach
    void installSample(@TempDir Path temp) throws Exception {
        plan = SampleRourke.plan(temp.resolve("installed"), "2017");
        var source = source(TABLE, "formrourke2017");
        when(directory.source(TABLE)).thenReturn(Optional.of(source));
        when(directory.sources()).thenReturn(List.of(source));
        when(directory.savedReleases()).thenReturn(Map.of(plan.manifest(), new RecordDirectory.SavedRelease(plan.id(), plan.release(), "FAKE"),
                MISSING, new RecordDirectory.SavedRelease(plan.id(), "0.9.0", "FAKE")));
        when(catalog.release(plan.manifest())).thenReturn(Optional.of(plan));
        when(reports.render(any(), any(), any(), any())).thenReturn(PAPER);
    }

    @Test
    void shouldCompareTheOriginalPaperByContent_withoutExposingItsTitleOrBytes() {
        var bytes = PAPER.clone();
        var paper = new Paper(bytes, "Example");
        var same = new Paper(PAPER, "Example");
        bytes[0] = 0;
        paper.pdf()[1] = 0;

        assertThat(paper.pdf()).isEqualTo(PAPER);
        assertThat(paper).isEqualTo(same).hasSameHashCodeAs(same);
        assertThat(paper).isNotEqualTo(new Paper(bytes, "Example")).isNotEqualTo(new Paper(PAPER, "Other"));
        assertThat(paper).hasToString("Paper[redacted]");
    }

    @Test
    void shouldPrintAnEngineSnapshot_usingTheOnlyReportOfALegacyPackage() throws Exception {
        var diary = SamplePackage.plan("first-form");
        when(catalog.release(diary.manifest())).thenReturn(Optional.of(diary));
        var revision = capture(new ReportRevision(27, CdsExportDataSummaryRegistry.ENGINE_REVISIONS, 12,
                diary.id(), diary.edition(), diary.manifest()));
        var snapshot = new CapturedRecord(revision.table(), revision.digest(), Map.of(), Map.of(), true);
        assertThat(composer.print(() -> reader, revision, snapshot).pdf()).isEqualTo(PAPER);
        verify(reports).render(reader, diary, new ReportCommand(diary.id(), 27, "12", diary.numbering(),
                null, null, "diary", null), snapshot);
    }

    @Test
    void shouldPinTheAlternateReader_forAContinuedSnapshot() throws Exception {
        var primary = spy(SamplePackage.plan("first-form"));
        var alternate = spy(SamplePackage.plan("first-form"));
        doReturn("continued").when(alternate).numbering();
        doReturn(Map.of("additional", alternate)).when(primary).alternates();
        when(catalog.release(primary.manifest())).thenReturn(Optional.of(primary));
        var revision = capture(new ReportRevision(27, CdsExportDataSummaryRegistry.ENGINE_REVISIONS, 12,
                primary.id(), primary.edition(), primary.manifest(), null, "continued", "2026-01-01"));
        var snapshot = new CapturedRecord(revision.table(), revision.digest(), Map.of("source_key", "continued"), Map.of(), true);
        assertThat(composer.print(() -> reader, revision, snapshot).pdf()).isEqualTo(PAPER);
        verify(reports).render(reader, primary, new ReportCommand(primary.id(), 27, "12", "continued",
                null, null, "diary", null), snapshot);
    }

    @Test
    void shouldStillAttachAnswers_whenThePackageHasNoUniquePrint() throws Exception {
        var diary = spy(SamplePackage.plan("first-form"));
        doReturn(Optional.empty()).when(diary).chartExport(null);
        when(catalog.release(diary.manifest())).thenReturn(Optional.of(diary));
        var revision = capture(new ReportRevision(27, CdsExportDataSummaryRegistry.ENGINE_REVISIONS, 12,
                diary.id(), diary.edition(), diary.manifest()));
        var snapshot = new CapturedRecord(revision.table(), revision.digest(), Map.of(), Map.of(), true);
        var json = new byte[] {123, 125};
        when(reports.answers(any(), any(), any(), any(), any())).thenReturn(json);
        assertThat(composer.answers(reader, revision, snapshot, java.time.ZoneOffset.UTC)).contains(json);
        assertThatThrownBy(() -> composer.print(() -> reader, revision, snapshot)).hasMessage("FORM_REPORT_REFUSED");
    }

    @Test
    void shouldKeepAnOlderCapturesNamedSelection_whenTheSamePackageRemainsApproved(@TempDir Path temp) throws Exception {
        SampleRourke.of("2017").edit("assets/registration.json", file -> file.remove("chartExport")).write(temp);
        var original = SamplePackage.compiler().compile(temp);
        when(catalog.reader(TABLE)).thenReturn(Optional.of(original));
        var old = legacy().withRendering(new ReportRendering(
                original.id(), original.edition(), original.manifest(), TABLE, "print", "all", null));
        assertThat(composer.print(() -> reader, old, rows(old)).pdf()).isEqualTo(PAPER);
        verify(reports).render(reader, original, new ReportCommand(original.id(), 27, "12", TABLE, null, null, "print", "all"), rows(old));
        assertThat(original.chartExport("unknown")).isEmpty();
    }

    @Test
    void shouldDistinguishAPackageDenial_fromAnExpiredExportAuthorization() throws Exception {
        var visit = capture(saved(plan.manifest()));
        var captured = rows(visit);
        when(reports.render(any(), any(), any(), any())).thenThrow(new SecurityException());
        assertThatThrownBy(() -> composer.print(() -> reader, visit, captured))
                .isInstanceOf(PrintRefusal.class).hasMessage("NOT_AUTHORIZED");
        assertThatThrownBy(() -> composer.print(() -> { throw new SecurityException(); }, visit, captured))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldPrintSavedRecord_withTheReleaseThatWroteIt() throws Exception {
        var visit = capture(saved(plan.manifest()));
        assertThat(composer.print(() -> reader, visit, rows(visit)).pdf()).isEqualTo(PAPER);
        verify(reports).render(reader, plan, new ReportCommand(plan.id(), 27, "12", TABLE, null, null, "print", "all"), rows(visit));
    }

    @Test
    void shouldLimitLongPackageTitles_withoutSplittingSupplementaryCharacters() throws Exception {
        var named = spy(plan);
        when(catalog.release(plan.manifest())).thenReturn(Optional.of(named));
        var visit = capture(saved(plan.manifest()));
        String prefix = "a".repeat(59);
        doReturn(prefix + "bcd", prefix + "\uD835\uDC00").when(named).title();
        assertThat(composer.print(() -> reader, visit, rows(visit)).title()).isEqualTo(prefix + "b");
        assertThat(composer.print(() -> reader, visit, rows(visit)).title()).isEqualTo(prefix);
    }

    @Test
    void shouldRespectExplicitPresenter_withoutReplacingTheLedgerDigest() throws Exception {
        when(catalog.presenter(MISSING)).thenReturn(Optional.of(plan));
        var visit = capture(saved(MISSING));
        assertThat(visit.digest()).isEqualTo(MISSING);
        assertThat(visit.rendering().digest()).isEqualTo(plan.manifest());
        assertThat(composer.print(() -> reader, visit, rows(visit)).pdf()).isEqualTo(PAPER);
    }

    @Test
    void shouldRefuseMissingAndRevokedReleases_evenWithActiveReader() {
        when(catalog.reader(TABLE)).thenReturn(Optional.of(plan));
        assertThat(composer.resolve(saved(MISSING)).refusal()).isEqualTo("FORM_RELEASE_MISSING");
        when(catalog.releaseProblem(EARLIER)).thenReturn(Optional.of(HandlerProblem.of(HandlerState.REVOKED, plan.id(), "FAKE", "revoked")));
        assertThat(composer.resolve(saved(EARLIER)).refusal()).isEqualTo("FORM_RELEASE_UNAVAILABLE");
        verifyNoInteractions(reports);
    }

    @Test
    void shouldRefuse_whenTheLedgerNamesAnotherFormOrRelation() {
        assertThat(composer.resolve(new ReportRevision(27, TABLE, 12, "another", "2017", plan.manifest())).refusal())
                .isEqualTo("FORM_RELEASE_MISSING");
        assertThat(composer.resolve(new ReportRevision(27, "formRourke2020", 12, plan.id(), "2020", plan.manifest())).refusal())
                .isEqualTo("FORM_MAPPING_MISMATCH");
        assertThat(composer.resolve(new ReportRevision(27, TABLE, 12, plan.id(), "2020", plan.manifest())).refusal())
                .isEqualTo("FORM_MAPPING_MISMATCH");
        verifyNoInteractions(reports);
    }

    @Test
    void shouldPrintEarlierCarlosAndLegacyVisits_onlyWithTheApprovedReader() throws Exception {
        assertThat(composer.resolve(saved(EARLIER)).refusal()).isEqualTo("FORM_RELEASE_MISSING");
        assertThat(composer.resolve(legacy()).refusal()).isEqualTo("FORM_PACKAGE_NOT_INSTALLED");
        when(catalog.reader(TABLE)).thenReturn(Optional.of(plan));
        for (var visit : List.of(legacy(), saved(EARLIER), new ReportRevision(27, TABLE, 12, "earlier-name", "2017", EARLIER))) {
            assertThat(composer.print(() -> reader, capture(visit), rows(visit)).pdf()).isEqualTo(PAPER);
        }
    }

    @Test
    void shouldRefuse_whenThePackageChangedOrTheCaptureHasNoRenderingPin() {
        when(catalog.reader(TABLE)).thenReturn(Optional.of(plan));
        var visit = capture(legacy());
        assertThatThrownBy(() -> composer.print(() -> reader, legacy(), rows(visit))).isInstanceOf(PrintRefusal.class)
                .hasMessage("FORM_RELEASE_UNAVAILABLE");
        when(catalog.reader(TABLE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> composer.answers(reader, visit, rows(visit), java.time.ZoneOffset.UTC))
                .isInstanceOf(PrintRefusal.class).hasMessage("FORM_PACKAGE_NOT_INSTALLED");
        assertThatThrownBy(() -> composer.print(() -> reader, visit, rows(visit))).isInstanceOf(PrintRefusal.class)
                .hasMessage("FORM_PACKAGE_NOT_INSTALLED");
        verifyNoInteractions(reports);
    }

    @Test
    void shouldRefuseFaultyOrAmbiguousReaders_andRetainRefusalOnRetry() {
        var invalid = HandlerProblem.of(HandlerState.INVALID, plan.id(), "FAKE", "invalid");
        when(catalog.sourceProblem(TABLE)).thenReturn(Optional.of(invalid));
        var refused = capture(legacy());
        when(catalog.sourceProblem(TABLE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> composer.print(() -> reader, refused, rows(refused))).isInstanceOf(PrintRefusal.class)
                .hasMessage("FORM_RELEASE_UNAVAILABLE");
        when(catalog.reader(TABLE)).thenReturn(Optional.of(plan));
        when(catalog.reader("other")).thenReturn(Optional.of(plan));
        when(directory.sources()).thenReturn(List.of(source(TABLE, TABLE), source("other", TABLE)));
        assertThat(composer.resolve(legacy()).refusal()).isEqualTo("FORM_MAPPING_MISMATCH");
        verifyNoInteractions(reports);
    }

    @Test
    void shouldRejectSelection_whenItIncludesGrowthCharts(@TempDir Path temp) throws Exception {
        SampleRourke.of("2017").set("reports", "/reports/print/selections/all/sheets/-", "'page5'").write(temp);
        var unsafe = SamplePackage.compiler().compile(temp);
        assertThat(unsafe.reports().reports().get("print").selections().get("all").sheets()).contains("page5");
        refuseChangedGuides(unsafe);
        verifyNoInteractions(reports);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/reports/print/sheets/1/when | {'item':'p1_birthRemarksr1'}",
            "/reports/print/selections/all/sheets | ['page2','page1','page3','page4']",
            "/reports/print/selections/all/sheets | ['page1','page2','page3']"}, quoteCharacter = '"')
    void shouldRefuseThePackage_unlessItAlwaysPrintsAllFourGuidesInOrder(String pointer, String value, @TempDir Path temp) throws Exception {
        SampleRourke.of("2017").set("reports", pointer, value).write(temp);
        refuseChangedGuides(SamplePackage.compiler().compile(temp));
        verifyNoInteractions(reports);
    }

    private void refuseChangedGuides(FormPlan changed) {
        var choice = plan.chartExport().orElseThrow();
        var report = plan.reports().reports().get(choice.report());
        var sheets = report.selections().get(choice.selection()).sheets();
        assertThat(sheets).containsExactly("page1", "page2", "page3", "page4");
        for (var sheet : report.source().path("sheets")) {
            if (sheets.contains(sheet.path("id").asText())) assertThat(sheet.has("when")).isFalse();
        }
        when(catalog.reader(TABLE)).thenReturn(Optional.of(plan));
        var pinned = capture(legacy());
        when(catalog.reader(TABLE)).thenReturn(Optional.of(changed));
        assertThatThrownBy(() -> composer.print(() -> reader, pinned, rows(pinned)))
                .isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_UNAVAILABLE");
    }

    @Test
    void shouldRefuseTheReader_whenItPresentsAnotherEditionOrItsNameIsDisputed(@TempDir Path temp) throws Exception {
        String other = "formRourke2020";
        when(directory.sources()).thenReturn(List.of(source(other, TABLE)));
        when(catalog.reader(other)).thenReturn(Optional.of(SampleRourke.plan(temp, "2020")));
        assertThat(composer.resolve(legacy()).refusal()).isEqualTo("FORM_MAPPING_MISMATCH");
        when(catalog.nameProblem(TABLE)).thenReturn(Optional.of(HandlerProblem.of(HandlerState.INVALID, plan.id(), TABLE, "FAKE")));
        assertThat(composer.resolve(legacy()).refusal()).isEqualTo("FORM_RELEASE_UNAVAILABLE");
        verifyNoInteractions(reports);
    }

    @Test
    void shouldRefuseEveryVisit_whenOnlyPartOfTheEngineRuns() {
        when(catalog.reader(TABLE)).thenReturn(Optional.of(plan));
        for (var partial : List.of(engine(reports, catalog), engine(reports, directory), engine(catalog, directory))) {
            assertThat(partial.resolve(legacy()).refusal()).isEqualTo("FORM_ENGINE_NOT_RUNNING");
            assertThat(partial.resolve(saved(plan.manifest())).refusal()).isEqualTo("FORM_ENGINE_NOT_RUNNING");
            var approved = capture(legacy());
            var record = rows(approved);
            assertThatThrownBy(() -> partial.print(() -> reader, approved, record))
                    .isInstanceOf(PrintRefusal.class).hasMessage("FORM_ENGINE_NOT_RUNNING");
        }
    }

    @Test
    void shouldPrintTheVisit_whenOnlyAnUnrelatedSourceIsFaulty() throws Exception {
        when(catalog.problems()).thenReturn(List.of(HandlerProblem.of(HandlerState.STORAGE_MISMATCH, null, "formAR", "FAKE"),
                HandlerProblem.of(HandlerState.INVALID, "another", null, "FAKE")));
        when(catalog.reader(TABLE)).thenReturn(Optional.of(plan));
        for (var visit : List.of(legacy(), saved(plan.manifest()))) {
            assertThat(composer.print(() -> reader, capture(visit), rows(visit)).pdf()).isEqualTo(PAPER);
        }
    }

    @ParameterizedTest
    @CsvSource({"DENIED, NOT_AUTHORIZED", "NOT_FOUND, FORM_MAPPING_MISMATCH", "UNAVAILABLE, FORM_RELEASE_UNAVAILABLE", "REPORT, FORM_REPORT_REFUSED"})
    void shouldNameTheReason_whenTheEngineRefuses(FormRefusal.Code code, String reason) throws Exception {
        when(reports.render(any(), any(), any(), any())).thenThrow(new FormRefusal(code, "FAKE", List.of()));
        var visit = capture(saved(plan.manifest()));
        assertThatThrownBy(() -> composer.print(() -> reader, visit, rows(visit))).isInstanceOf(PrintRefusal.class).hasMessage(reason);
    }

    @Test
    void shouldDistinguishAccessDenials_fromDirectoryFailures() {
        when(directory.sources()).thenThrow(new IllegalStateException("offline"), new SecurityException("denied"));
        var visit = legacy();
        assertThat(composer.resolve(visit).refusal()).isEqualTo("FORM_RELEASE_UNAVAILABLE");
        assertThatThrownBy(() -> composer.resolve(visit)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(reports);
    }

    @Test
    void shouldCheckInventoryFaultsBySource_evenForInstalledLedgerReleases() {
        var outage = HandlerProblem.of(HandlerState.UNREADABLE, null, null, "FAKE");
        when(catalog.problems()).thenReturn(List.of(outage));
        assertThat(composer.resolve(saved(plan.manifest())).refusal()).isEqualTo("FORM_RELEASE_UNAVAILABLE");
        String alias = "local-key";
        var local = source(alias, TABLE);
        var renamed = mock(FormPlan.class);
        when(renamed.id()).thenReturn(plan.id());
        when(renamed.numbering()).thenReturn(alias);
        when(directory.source(alias)).thenReturn(Optional.of(local));
        when(directory.sources()).thenReturn(List.of(local));
        when(catalog.presenter(plan.manifest())).thenReturn(Optional.of(renamed));
        when(catalog.problems()).thenReturn(List.of(HandlerProblem.of(HandlerState.STORAGE_MISMATCH, null, alias, "FAKE")));
        assertThat(composer.resolve(saved(plan.manifest())).refusal()).isEqualTo("FORM_RELEASE_UNAVAILABLE");
        assertThat(composer.resolve(legacy()).refusal()).isEqualTo("FORM_RELEASE_UNAVAILABLE");
    }

    @Test
    void shouldRefuseMissingHistoryAndUnusableGrants_withoutBlockingOtherForms() {
        var unrelated = new FormCatalog.Installed("another", "1", MISSING, "active", false, Set.of("other"), null);
        when(catalog.installed()).thenReturn(List.of(unrelated));
        assertThat(composer.resolve(legacy()).refusal()).isEqualTo("FORM_PACKAGE_NOT_INSTALLED");
        var unavailable = HandlerProblem.of(HandlerState.RELEASE_MISSING, plan.id(), null, "FAKE");
        when(catalog.releaseProblem(EARLIER)).thenReturn(Optional.of(unavailable));
        when(catalog.installed()).thenReturn(List.of(new FormCatalog.Installed(plan.id(), "1", EARLIER, "history", false, Set.of(TABLE), unavailable)));
        assertThat(composer.resolve(saved(EARLIER)).refusal()).isEqualTo("FORM_RELEASE_MISSING");
        assertThat(composer.resolve(legacy()).refusal()).isEqualTo("FORM_RELEASE_UNAVAILABLE");
        when(catalog.installed()).thenReturn(List.of(new FormCatalog.Installed(plan.id(), "1", EARLIER, "active", false, Set.of(), unavailable)));
        assertThat(composer.resolve(legacy()).refusal()).isEqualTo("FORM_RELEASE_UNAVAILABLE");
        assertThat(composer.resolve(new ReportRevision(27, "otherTable", 12, null, null, null)).refusal())
                .isEqualTo("FORM_PACKAGE_NOT_INSTALLED");
        when(catalog.reader(TABLE)).thenReturn(Optional.of(plan));
        when(catalog.sourceProblem(TABLE)).thenReturn(Optional.of(HandlerProblem.of(HandlerState.REVOKED, plan.id(), null, "old")));
        assertThat(composer.resolve(legacy()).digest()).isEqualTo(plan.manifest());
    }

    @Test
    void shouldRefusePrinting_whenPaperIsEmptyOrCatalogueChanges() throws Exception {
        var visit = capture(saved(plan.manifest()));
        when(reports.render(any(), any(), any(), any())).thenReturn(new byte[0], (byte[]) null);
        for (int attempt = 0; attempt < 2; attempt++) {
            assertThatThrownBy(() -> composer.print(() -> reader, visit, rows(visit)))
                    .isInstanceOf(PrintRefusal.class).hasMessage("FORM_REPORT_REFUSED");
        }
        when(catalog.generation()).thenReturn("one", "two");
        assertThat(composer.resolve(visit).refusal()).isEqualTo("FORM_RELEASE_UNAVAILABLE");
    }

    @Test
    void shouldRefuseEveryVisit_withoutTheEngine() {
        var commandLine = engine();
        for (var visit : List.of(legacy(), saved(plan.manifest()))) {
            assertThat(commandLine.resolve(visit).refusal()).isEqualTo("FORM_ENGINE_NOT_RUNNING");
            assertThatThrownBy(() -> commandLine.print(() -> reader, visit, rows(visit)))
                    .isInstanceOf(PrintRefusal.class).hasMessage("FORM_ENGINE_NOT_RUNNING");
        }
    }

    @Test
    void shouldKeepTheRefusalOfTheCapture_whenAPackageIsInstalledLater() {
        var visit = capture(legacy());
        when(catalog.reader(TABLE)).thenReturn(Optional.of(plan));
        assertThatThrownBy(() -> composer.print(() -> reader, visit, rows(visit)))
                .isInstanceOf(PrintRefusal.class).hasMessage("FORM_PACKAGE_NOT_INSTALLED");
        verifyNoInteractions(reports);
    }

    @Test
    void shouldRecheckAnUnclaimedTable_beforeOfferingItsStoredFields() throws Exception {
        var visit = capture(legacy());
        var tracked = saved(plan.manifest()).withRendering(visit.rendering());
        assertThatThrownBy(() -> composer.answers(reader, tracked, rows(tracked), java.time.ZoneOffset.UTC))
                .isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_UNAVAILABLE");
        assertThat(composer.answers(reader, visit, rows(visit), java.time.ZoneOffset.UTC)).isEmpty();
        when(catalog.reader(TABLE)).thenReturn(Optional.of(plan));
        assertThatThrownBy(() -> composer.answers(reader, visit, rows(visit), java.time.ZoneOffset.UTC))
                .isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_UNAVAILABLE");
        var offline = legacy().withRendering(engine().resolve(legacy()));
        assertThatThrownBy(() -> composer.answers(reader, offline, rows(offline), java.time.ZoneOffset.UTC))
                .isInstanceOf(PrintRefusal.class).hasMessage("FORM_ENGINE_NOT_RUNNING");
        verify(reports).requireSourceAccess(reader, visit.patient(), rows(visit));
        verifyNoMoreInteractions(reports);
    }

    @Test
    void shouldWithholdStoredFields_whenSiteAccessIsDeniedOrAReaderArrivesDuringAuthorization() throws Exception {
        var visit = capture(legacy());
        doThrow(new FormRefusal(FormRefusal.Code.DENIED, "FAKE", List.of())).doNothing()
                .when(reports).requireSourceAccess(reader, visit.patient(), rows(visit));
        assertThatThrownBy(() -> composer.answers(reader, visit, rows(visit), java.time.ZoneOffset.UTC))
                .isInstanceOf(PrintRefusal.class).hasMessage("NOT_AUTHORIZED");
        when(catalog.reader(TABLE)).thenReturn(Optional.empty(), Optional.of(plan));
        assertThatThrownBy(() -> composer.answers(reader, visit, rows(visit), java.time.ZoneOffset.UTC))
                .isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_UNAVAILABLE");
    }

    @ParameterizedTest
    @CsvSource({"DENIED, NOT_AUTHORIZED", "NOT_FOUND, FORM_MAPPING_MISMATCH"})
    void shouldKeepPackageRefusalsDistinctFromUnclaimedFields(FormRefusal.Code code, String reason) throws Exception {
        var visit = capture(saved(plan.manifest()));
        when(reports.answers(any(), any(), any(), any(), any())).thenThrow(new FormRefusal(code, "FAKE", List.of()));
        assertThatThrownBy(() -> composer.answers(reader, visit, rows(visit), java.time.ZoneOffset.UTC))
                .isInstanceOf(PrintRefusal.class).hasMessage(reason);
    }

    @Test
    void shouldRefuseMissingOrChangedPins_andRecheckDirectoryAccess() {
        var visit = capture(saved(plan.manifest()));
        var previous = new ReportRendering(plan.id(), plan.edition(), EARLIER, TABLE, "print", "all", null);
        for (var changed : List.of(legacy(), visit.withRendering(previous))) {
            assertThatThrownBy(() -> composer.answers(reader, changed, rows(changed), java.time.ZoneOffset.UTC))
                    .isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_UNAVAILABLE");
        }
        when(directory.source(TABLE)).thenThrow(new SecurityException());
        assertThatThrownBy(() -> composer.print(() -> reader, visit, rows(visit)))
                .isInstanceOf(PrintRefusal.class).hasMessage("NOT_AUTHORIZED");
        verifyNoInteractions(reports);
    }
}
