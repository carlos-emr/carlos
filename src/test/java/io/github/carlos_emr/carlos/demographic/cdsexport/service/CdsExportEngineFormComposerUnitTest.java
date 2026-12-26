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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRevision;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryOccurrenceService.PrintRefusal;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ReportCommand;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/** Here the source of the sample package has the name of an exported relation. */
@Tag("unit")
@Tag("cds-export")
@DisplayName("Printed form of an exported visit that an installed form saved")
class CdsExportEngineFormComposerUnitTest {
    private static final FormPlan PLAN = SamplePackage.plan("shape-map");
    private static final byte[] PAPER = {'%', 'P', 'D', 'F'};
    private final FormLifecycle forms = mock(FormLifecycle.class);
    private final FormCatalog catalog = mock(FormCatalog.class);
    private final RecordDirectory directory = mock(RecordDirectory.class);
    private final LoggedInInfo reader = new LoggedInInfo();
    private final CdsExportEngineFormComposer composer = new CdsExportEngineFormComposer(bean(FormLifecycle.class, forms), bean(FormCatalog.class, catalog),
            bean(RecordDirectory.class, directory));

    private static <T> ObjectProvider<T> bean(Class<T> type, T value) {
        var beans = new DefaultListableBeanFactory();
        if (value != null) beans.registerSingleton(type.getSimpleName(), value);
        return beans.getBeanProvider(type);
    }

    private static ReportRevision saved(String form, String manifest) {
        return new ReportRevision(27, "formRourke2017", 12, form, PLAN.edition(), manifest);
    }

    @BeforeEach
    void installSample() throws Exception {
        var relation = new HistorySource.Relation("formrourke2017", "ID", "demographic_no", null, null, null, null, Map.of());
        var source = new HistorySource("fakeShapes", "FAKE", Set.of(), "carlos", Map.of("record", relation), false,
                new HistorySource.Access(List.of(), Set.of(), false), HistorySource.Listing.LISTED, HistorySource.Write.APPEND, 0);
        when(directory.source("fakeShapes")).thenReturn(Optional.of(source));
        when(directory.sources()).thenReturn(List.of(source));
        when(directory.savedReleases()).thenReturn(Map.of(PLAN.manifest(), new RecordDirectory.SavedRelease(PLAN.id(), PLAN.release(), "FAKE"),
                "c".repeat(64), new RecordDirectory.SavedRelease(PLAN.id(), "0.9.0", "FAKE")));
        when(catalog.release(PLAN.manifest())).thenReturn(Optional.of(PLAN));
        when(forms.report(any(), any(), any())).thenReturn(PAPER);
    }

    @Test
    void shouldPrintSavedRecord_withTheReleaseThatWroteIt() throws Exception {
        var visit = saved(PLAN.id(), PLAN.manifest());
        assertThat(composer.saved(visit)).isTrue();
        assertThat(composer.print(reader, visit)).isEqualTo(PAPER);
        // The only report, for nobody's editor: what is printed is what was saved.
        verify(forms).report(reader, null, new ReportCommand(PLAN.id(), 27, "12", "fakeShapes", null, null, "map", null));
    }

    @Test
    void shouldRefuseByName_whenTheReleaseIsNoLongerInstalled() {
        // Another release of the same form is installed. Its questions are not those of the visit.
        var visit = saved(PLAN.id(), "c".repeat(64));
        assertThat(composer.saved(visit)).isTrue();
        assertThatThrownBy(() -> composer.print(reader, visit)).isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_MISSING");
        verifyNoInteractions(forms);
    }

    @Test
    void shouldRefuse_whenTheLedgerNamesAnotherFormOrRelation() {
        assertThatThrownBy(() -> composer.print(reader, saved("another", PLAN.manifest()))).isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_MISSING");
        assertThatThrownBy(() -> composer.print(reader, new ReportRevision(27, "formRourke2020", 12, PLAN.id(), PLAN.edition(), PLAN.manifest())))
                .isInstanceOf(PrintRefusal.class).hasMessage("FORM_MAPPING_MISMATCH");
        verifyNoInteractions(forms);
    }

    /** The package of an earlier CARLOS was never installed here, and it could have another name for the form. */
    @Test
    void shouldPrintVisitOfAnEarlierCarlos_withThePackageThatReadsItsTable() throws Exception {
        when(catalog.reader("fakeShapes")).thenReturn(Optional.of(PLAN));
        for (String form : List.of(PLAN.id(), "an-earlier-name")) {
            var visit = saved(form, "d".repeat(64));
            assertThat(composer.saved(visit)).isFalse();
            assertThat(composer.print(reader, visit)).isEqualTo(PAPER);
        }
        verify(forms, times(2)).report(reader, null, new ReportCommand(PLAN.id(), 27, "12", "fakeShapes", null, null, "map", null));
        // A release of this engine that is gone does not become an earlier CARLOS by that.
        assertThatThrownBy(() -> composer.print(reader, saved(PLAN.id(), "c".repeat(64)))).isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_MISSING");
    }

    @Test
    void shouldRefuseVisitOfAnEarlierCarlos_whenNoPackageReadsItsTable() {
        var visit = saved(PLAN.id(), "d".repeat(64));
        assertThatThrownBy(() -> composer.print(reader, visit)).isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_MISSING");
        when(catalog.reader("fakeShapes")).thenReturn(Optional.of(PLAN));
        assertThatThrownBy(() -> composer.print(reader, new ReportRevision(27, "formRourke2020", 12, PLAN.id(), PLAN.edition(), "d".repeat(64))))
                .as("a package reads another table").isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_MISSING");
        when(catalog.reader("fakeShapes")).thenReturn(Optional.empty());
        when(catalog.sourceProblem("fakeShapes")).thenReturn(Optional.of(HandlerProblem.of(HandlerState.INVALID, PLAN.id(), "FAKE", "FAKE")));
        assertThatThrownBy(() -> composer.print(reader, visit)).isInstanceOf(PrintRefusal.class).hasMessage("FORM_RELEASE_UNAVAILABLE");
        verifyNoInteractions(forms);
    }

    @ParameterizedTest
    @CsvSource({"DENIED, NOT_AUTHORIZED", "NOT_FOUND, FORM_MAPPING_MISMATCH", "UNAVAILABLE, FORM_RELEASE_UNAVAILABLE", "REPORT, FORM_REPORT_REFUSED"})
    void shouldNameTheReason_whenTheEngineRefuses(FormRefusal.Code code, String reason) throws Exception {
        when(forms.report(any(), any(), any())).thenThrow(new FormRefusal(code, "FAKE", List.of()));
        assertThatThrownBy(() -> composer.print(reader, saved(PLAN.id(), PLAN.manifest()))).isInstanceOf(PrintRefusal.class).hasMessage(reason);
    }

    @Test
    void shouldNotKnowAnyVisit_whereTheEngineDoesNotRunOrDidNotSave() {
        assertThat(composer.isRunning()).isTrue();
        assertThat(composer.saved(saved(PLAN.id(), "d".repeat(64)))).isFalse();
        assertThat(composer.saved(new ReportRevision(27, "formRourke2017", 12, null, null, null))).isFalse();
        var commandLine = new CdsExportEngineFormComposer(bean(FormLifecycle.class, null), bean(FormCatalog.class, null), bean(RecordDirectory.class, null));
        assertThat(commandLine.isRunning()).isFalse();
        assertThat(commandLine.saved(saved(PLAN.id(), PLAN.manifest()))).isFalse();
        assertThatThrownBy(() -> commandLine.print(reader, saved(PLAN.id(), PLAN.manifest()))).isInstanceOf(PrintRefusal.class).hasMessage("FORM_ENGINE_NOT_RUNNING");
    }
}
