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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.compiler.SampleRourke;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.report.ReportRefused;
import io.github.carlos_emr.carlos.form.engine.report.ReportRenderer;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.CapturedRecord;
import io.github.carlos_emr.carlos.form.engine.store.CapturedRecordReader;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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

/** The identity supplied by the export must still satisfy the site's and the package's live restrictions. */
@Tag("unit")
class CapturedReportServiceUnitTest {
    private final FormCatalog catalog = mock(FormCatalog.class);
    private final RecordDirectory directory = mock(RecordDirectory.class);
    private final ReportRenderer renderer = mock(ReportRenderer.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final CapturedRecordReader reader = mock(CapturedRecordReader.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final SecurityInfoManager.PrivilegeSnapshot rights = mock(SecurityInfoManager.PrivilegeSnapshot.class);
    private final LoggedInInfo user = new LoggedInInfo();
    private final CapturedReportService service = new CapturedReportService(new FormAccess(security), catalog, directory,
            renderer, new MessageComposer(), reader, providers);
    private FormPlan plan;
    private ReportCommand command;
    private CapturedRecord capture;

    @BeforeEach
    void prepare(@TempDir Path destination) throws Exception {
        plan = SampleRourke.plan(destination, "2017");
        String source = plan.numbering();
        command = new ReportCommand(plan.id(), 7, "42", source, null, null, "print", "all");
        capture = new CapturedRecord(source, null, Map.of("provider_no", "5"), Map.of());
        var root = new HistorySource.Relation(source, "ID", "demographic_no", null, null, null, "provider_no", Map.of());
        var access = new HistorySource.Access(List.of(), Set.of(), true);
        var history = new HistorySource(source, "FAKE", Set.of(), "carlos", Map.of("record", root), true, access,
                HistorySource.Listing.LISTED, HistorySource.Write.NONE, 0);
        when(catalog.release(plan.manifest())).thenReturn(Optional.of(plan));
        when(catalog.grantedSources(plan.manifest())).thenReturn(Set.of(source));
        when(directory.source(source)).thenReturn(Optional.of(history));
        user.setLoggedInProvider(new Provider("5"));
        when(security.readOnlySnapshot(any(), any())).thenReturn(rights);
        when(rights.hasPrivilege(any(), eq("r"), eq("7"))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(7)).thenReturn(true);
        when(reader.read(plan, history, 7, 42, capture)).thenReturn(new StoredRecord(new RecordRef(source, 42), 7, "5", null, null,
                null, "unknown", Answers.EMPTY, List.of(), "FAKE", true, true, null));
    }

    private void refused(FormRefusal.Code code) {
        assertThatThrownBy(() -> service.render(user, plan, command, capture))
                .isInstanceOf(FormRefusal.class).extracting("code").isEqualTo(code);
    }

    @Test
    void shouldExcludeUnrelatedPlannerRows_beforeHandingTheCaptureToTheReader() throws Exception {
        var original = capture;
        capture = new CapturedRecord(original.table(), null, original.record(), Map.of("planner", List.of(Map.of("owner", "42"))));
        service.render(user, plan, command, capture);
        verify(reader).read(plan, directory.source(plan.numbering()).orElseThrow(), 7, 42, original);
    }

    @Test
    void shouldKeepTheSavingReleasesRestrictions_whenASiteApprovesAReplacement() {
        String original = "b".repeat(64);
        capture = new CapturedRecord(capture.table(), original, capture.record(), capture.children());
        var access = new HistorySource.Access(List.of(), Set.of(), false, "_billing");
        when(directory.releaseAccess(plan.id(), original)).thenReturn(Optional.of(access));
        when(rights.hasPrivilege("_billing", "r", "7")).thenReturn(false);
        refused(FormRefusal.Code.DENIED);
        verifyNoInteractions(reader, renderer);
    }

    @Test
    void shouldCheckTheNarrowerRight_ofTheCurrentPackage() {
        var current = mock(FormPlan.class);
        when(current.right()).thenReturn("_billing");
        when(catalog.current(plan.id())).thenReturn(Optional.of(current));
        when(rights.hasPrivilege("_billing", "r", "7")).thenReturn(false);
        refused(FormRefusal.Code.DENIED);
        verifyNoInteractions(reader, renderer);
    }

    @Test
    void shouldForbidOtherValidSelections_whenThePackageNamesTheChartReport() {
        command = new ReportCommand(plan.id(), 7, "42", plan.numbering(), null, null, "print", "growth");
        refused(FormRefusal.Code.INVALID);
        verifyNoInteractions(reader, renderer);
    }

    @Test
    void shouldRejectAnEditorOrAnUnselectedReport_beforeReading() {
        command = new ReportCommand(plan.id(), 7, "42", plan.numbering(), "editor", null, "print", "all");
        refused(FormRefusal.Code.INVALID);
        command = new ReportCommand(plan.id(), 7, "42", plan.numbering(), null, null, "print", null);
        refused(FormRefusal.Code.INVALID);
        verifyNoInteractions(reader, renderer);
    }

    @Test
    void shouldRefuseInvalidCompletionHistory_beforeEncodingAnAnswer() throws Exception {
        var snapshot = new CapturedRecord(plan.numbering(), null, Map.of("provider_no", "5", "is_complete", "1"),
                Map.of(), true, null, Map.of("is_complete", "1"));
        var source = directory.source(plan.numbering()).orElseThrow();
        var record = reader.read(plan, source, 7, 42, capture);
        when(reader.read(plan, source, 7, 42, snapshot)).thenReturn(record);
        assertThatThrownBy(() -> service.answers(user, plan, command, snapshot, java.time.ZoneOffset.UTC))
                .isInstanceOf(FormRefusal.class).extracting("code").isEqualTo(FormRefusal.Code.INVALID);
        verify(reader).read(plan, source, 7, 42, snapshot);
        verifyNoInteractions(renderer);
    }

    @Test
    void shouldDistinguishMappingMismatch_fromUnavailableStorage() throws Exception {
        when(reader.read(eq(plan), any(), eq(7), eq(42), eq(capture))).thenThrow(
                new StorageMismatch(StorageMismatch.Reason.COLUMN_MISSING, "missing"),
                new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "unavailable"));
        refused(FormRefusal.Code.INVALID);
        refused(FormRefusal.Code.UNAVAILABLE);
        verifyNoInteractions(renderer);
    }

    @Test
    void shouldPreserveRefusal_whenRendererRejectsReport() throws Exception {
        when(renderer.render(any())).thenThrow(new ReportRefused("unprintable", List.of("answer")));
        refused(FormRefusal.Code.REPORT);
    }

    @Test
    void shouldCheckPatientAndFormRights_onEveryPrint() {
        when(rights.isAllowedAccessToPatientRecord(7)).thenReturn(false);
        refused(FormRefusal.Code.DENIED);
        when(rights.isAllowedAccessToPatientRecord(7)).thenReturn(true);
        when(rights.hasPrivilege("_form", "r", "7")).thenReturn(false);
        refused(FormRefusal.Code.DENIED);
        verifyNoInteractions(reader, renderer);
    }

    @Test
    void shouldCheckSiteRightsForUnclaimedRecords_withoutReadingTheRecordAgain() throws Exception {
        var source = directory.source(plan.numbering()).orElseThrow();
        var site = new HistorySource.Access(List.of("_additional"), Set.of(), false, "_specific");
        var extra = new HistorySource("alias", source.label(), source.names(), source.origin(), source.relations(),
                true, site, source.listing(), source.write(), 0);
        when(directory.sources()).thenReturn(List.of(source, extra));
        service.requireSourceAccess(user, 7, capture);
        when(rights.hasPrivilege("_additional", "r", "7")).thenReturn(false);
        assertThatThrownBy(() -> service.requireSourceAccess(user, 7, capture))
                .isInstanceOf(FormRefusal.class).extracting("code").isEqualTo(FormRefusal.Code.DENIED);
        when(rights.hasPrivilege("_additional", "r", "7")).thenReturn(true);
        when(rights.hasPrivilege("_specific", "r", "7")).thenReturn(false);
        assertThatThrownBy(() -> service.requireSourceAccess(user, 7, capture))
                .isInstanceOf(FormRefusal.class).extracting("code").isEqualTo(FormRefusal.Code.DENIED);
        var other = new CapturedRecord("other", null, Map.of(), Map.of());
        service.requireSourceAccess(user, 7, other);
        when(rights.hasPrivilege("_form", "r", "7")).thenReturn(false);
        assertThatThrownBy(() -> service.requireSourceAccess(user, 7, other))
                .isInstanceOf(FormRefusal.class).extracting("code").isEqualTo(FormRefusal.Code.DENIED);
        verifyNoInteractions(reader, renderer);
    }

    @Test
    void shouldRefuseDelegatedAccess_whenOperatorIsNotTheAuthor() {
        var account = new Security();
        account.setSecurityNo(8);
        account.setProviderNo("8");
        user.setLoggedInSecurity(account);
        var operator = new Provider("8");
        operator.setStatus("1");
        when(providers.getProvider("8")).thenReturn(operator);
        refused(FormRefusal.Code.DENIED);
        var source = directory.source(plan.numbering()).orElseThrow();
        when(directory.sources()).thenReturn(List.of(source));
        assertThatThrownBy(() -> service.requireSourceAccess(user, 7, capture))
                .isInstanceOf(FormRefusal.class).extracting("code").isEqualTo(FormRefusal.Code.DENIED);
        verifyNoInteractions(reader, renderer);
    }

    @Test
    void shouldDiscardOutput_whenGenerationChangesDuringRendering() throws Exception {
        when(catalog.generation()).thenReturn("before");
        when(renderer.render(any())).thenAnswer(_ -> {
            when(catalog.generation()).thenReturn("after");
            return new byte[] {1};
        });
        refused(FormRefusal.Code.UNAVAILABLE);
    }

    @Test
    void shouldDiscardOutput_whenAFailedReloadKeepsThePreviousPlan() throws Exception {
        when(renderer.render(any())).thenAnswer(_ -> {
            when(catalog.problems()).thenReturn(List.of(HandlerProblem.of(HandlerState.UNREADABLE, null, null, "FAKE")));
            return new byte[] {1};
        });
        refused(FormRefusal.Code.UNAVAILABLE);
    }

    @Test
    void shouldRefuseARevokedSourceGrant_beforeReading() {
        when(catalog.grantedSources(plan.manifest())).thenReturn(Set.of());
        refused(FormRefusal.Code.UNAVAILABLE);
        verifyNoInteractions(reader, renderer);
    }
}
