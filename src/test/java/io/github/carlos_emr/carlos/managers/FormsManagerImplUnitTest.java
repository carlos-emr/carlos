/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.eform.util.EFormBrowserPdfService;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ReportCommand;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("FormsManagerImpl")
@Tag("unit")
@Tag("fast")
class FormsManagerImplUnitTest extends CarlosUnitTestBase {

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private EncounterFormDao encounterFormDao;
    @Mock private LoggedInInfo loggedInInfo;
    @Mock private FormTransportContainer formTransportContainer;

    private final FakeForms site = new FakeForms();
    private final FormLifecycle lifecycle = mock(FormLifecycle.class);
    private final NioFileManager files = mock(NioFileManager.class);
    private AutoCloseable mocks;
    private FormsManagerImpl manager;

    @Test
    void shouldReportUnknownOwnership_whenALegacyManagerOnlyListsPrintableForms() {
        FormsManager legacy = mock(FormsManager.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        assertThatThrownBy(() -> legacy.getFormAttachmentIds(loggedInInfo, 123))
                .isInstanceOfSatisfying(HistoryUnavailable.class, failure ->
                        assertThat(failure.problem().state()).isEqualTo(HandlerState.UNSUPPORTED))
                .hasMessageNotContaining("123");
        verify(legacy, never()).getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, true);
    }

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(NioFileManager.class, files);
        EncounterForm encounterForm = new EncounterForm();
        encounterForm.setFormName("Annual");
        encounterForm.setFormTable("");
        encounterForm.setFormValue("../form/formDischargeSummary.jsp?demographic_no=");
        org.mockito.Mockito.lenient().when(encounterFormDao.findByFormName(any()))
                .thenReturn(Collections.singletonList(encounterForm));
        registerMock(EncounterFormDao.class, encounterFormDao);
        manager = new FormsManagerImpl(site.history(), site, lifecycle, files);
        injectDependency(manager, "securityInfoManager", securityInfoManager);
        injectDependency(manager, "encounterFormDao", encounterFormDao);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    @DisplayName("should use demographic-scoped form read privilege when listing encounter forms")
    void shouldUseDemographicScopedPrivilege_whenListingEncounterForms() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123")).thenReturn(true);

        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, false, true)).isEmpty();

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    void shouldListOnlyAttachableForm_forPrintedAttachments() {
        savedForms();

        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, true))
                .extracting(EctFormData.PatientForm::getFormId).containsExactly("11", "12");
        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, false, true))
                .extracting(EctFormData.PatientForm::getFormId).containsExactly("11");
    }

    @Test
    void shouldStopTheEFormPacket_whenTheInstalledReaderNoLongerOffersAnAttachmentReport() throws Exception {
        savedForms();
        DocumentAttachmentManager links = mock(DocumentAttachmentManager.class);
        when(links.getEFormAttachments(loggedInInfo, 77, DocumentType.FORM, 123)).thenReturn(List.of("12"));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, "123")).thenReturn(true);
        EformDataManagerImpl packets = new EformDataManagerImpl(securityInfoManager, mock(EFormBrowserPdfService.class));
        injectDependency(packets, "documentAttachmentManager", links);
        injectDependency(packets, "formsManager", manager);
        assertThat(packets.resolveFormsForPdf(loggedInInfo, "77", "123"))
                .extracting(EctFormData.PatientForm::getFormId).containsExactly("12");

        site.installFor("_form", "annual", "formAnnual");
        assertThat(site.history().records(site.user, 123, "Annual")).extracting(entry -> entry.ref().id()).contains(12);
        assertThat(manager.getFormAttachmentIds(loggedInInfo, 123)).containsExactlyInAnyOrder("11", "12");
        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, false, true)).isEmpty();
        assertThatThrownBy(() -> packets.resolveFormsForPdf(loggedInInfo, "77", "123"))
                .isInstanceOf(PDFGenerationException.class).hasMessageContaining("attached form");
    }

    @Test
    void shouldOrderEncounterFormsByAuthoritativeLatest_acrossMixedSourcesAndIds() {
        when(securityInfoManager.hasPrivilege(any(), eq("_form"), eq(SecurityInfoManager.READ), eq("123"))).thenReturn(true);
        site.register("Annual", "../form/formannual.jsp?demographic_no=", "formAnnual", 1);
        site.row(123, "formAnnual", 11, "2026-10-05", "101", null);
        site.row(123, "formAnnual", 99, "2026-10-01", "101", null);

        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, false, false))
                .extracting(EctFormData.PatientForm::getFormId).containsExactly("11");
        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, false))
                .extracting(EctFormData.PatientForm::getFormId).containsExactly("11", "99");
    }

    /** An attachment is stored as a number and printed under the registered name, so only that name can lead to the right storage. */
    @Test
    void shouldNotOfferTheNumberOfAnotherStorage_whenTheNameDoesNotLeadToItsForm() {
        savedForms();
        site.attachable("note", "print");
        site.readers.put("formAnnual", site.active.get("note"));
        site.saved(new RecordRef("note", 5), "note", "m-note", "2026-10-07", "101");
        assertThat(site.history().records(site.user, 7, "Annual")).extracting(record -> record.ref().source()).contains("note");

        when(securityInfoManager.hasPrivilege(any(), eq("_form"), eq(SecurityInfoManager.READ), eq("7"))).thenReturn(true);
        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 7, true, true)).isEmpty();
        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, true))
                .extracting(EctFormData.PatientForm::getFormId).containsExactly("11", "12");
    }

    @Test
    void shouldNotPrintTheOriginalForm_whenItsInstalledFormCannotBeUsed() {
        MockHttpServletRequest request = installedForm("print");
        site.nameProblems.put("Annual", HandlerProblem.of(HandlerState.INVALID, "annual", null, "FAKE damaged file"));

        try (var original = mockConstruction(FormTransportContainer.class)) {
            assertThatThrownBy(() -> manager.renderForm(request, new MockHttpServletResponse(), new EctFormData.PatientForm("", "Annual", 5, 7)))
                    .isInstanceOf(PDFGenerationException.class).hasMessageContaining("[Annual] cannot be printed");
            assertThat(original.constructed()).isEmpty();
        }
    }

    @Test
    void shouldPrintInstalledForm_whenSiteRenamedFormOwnsItsTable() throws Exception {
        MockHttpServletRequest request = installedForm("print");
        site.describe("formAnnual");
        site.readers.put("formAnnual", site.active.get("note"));
        site.row(7, "formAnnual", 5, "2026-10-01", "101", null);
        EncounterForm renamed = new EncounterForm();
        renamed.setFormName("Clinic Annual Renamed");
        renamed.setFormTable("formAnnual");
        renamed.setFormValue("../form/formannual.jsp?demographic_no=");
        when(encounterFormDao.findByFormName("Clinic Annual Renamed")).thenReturn(List.of(renamed));
        Path printed = Path.of("printed-renamed.pdf");
        when(lifecycle.report(any(), any(), eq(new ReportCommand("note", 7, "5", "formAnnual", null, null, "print", null))))
                .thenReturn(new byte[] {'%', 'P', 'D', 'F'});
        when(files.createTempFile(any(), org.mockito.ArgumentMatchers.argThat(content -> content != null && content.toString().equals("%PDF"))))
                .thenReturn(printed);

        try (var original = mockConstruction(FormTransportContainer.class)) {
            assertThat(manager.renderForm(request, new MockHttpServletResponse(),
                    new EctFormData.PatientForm("", "Clinic Annual Renamed", 5, 7))).isSameAs(printed);
            assertThat(original.constructed()).isEmpty();
        }
    }

    @Test
    void shouldNotFallBackToLegacyPdf_whenTableOwnedNativeFormHasSourceProblem() {
        MockHttpServletRequest request = installedForm("print");
        site.active.clear();
        site.sourceProblems.put("formAnnual", HandlerProblem.of(HandlerState.INVALID, "annual", null, "FAKE damaged source"));
        EncounterForm renamed = new EncounterForm();
        renamed.setFormName("Clinic Annual Renamed");
        renamed.setFormTable("formAnnual");
        renamed.setFormValue("../form/formannual.jsp?demographic_no=");
        when(encounterFormDao.findByFormName("Clinic Annual Renamed")).thenReturn(List.of(renamed));

        try (var original = mockConstruction(FormTransportContainer.class)) {
            assertThatThrownBy(() -> manager.renderForm(request, new MockHttpServletResponse(),
                    new EctFormData.PatientForm("", "Clinic Annual Renamed", 5, 7)))
                    .isInstanceOf(PDFGenerationException.class).hasMessageContaining("[Clinic Annual Renamed] cannot be printed");
            assertThat(original.constructed()).isEmpty();
        }
    }

    @Test
    void shouldNotFallBackToLegacyPdf_whenRouteOwnedNativeFormHasRouteProblem() {
        MockHttpServletRequest request = installedForm("print");
        site.active.clear();
        site.routeProblems.put("/form/formDischargeSummary", HandlerProblem.of(HandlerState.INVALID, "annual", null, "FAKE broken route"));

        try (var original = mockConstruction(FormTransportContainer.class)) {
            assertThatThrownBy(() -> manager.renderForm(request, new MockHttpServletResponse(),
                    new EctFormData.PatientForm("", "Annual", 5, 7)))
                    .isInstanceOf(PDFGenerationException.class).hasMessageContaining("[Annual] cannot be printed");
            assertThat(original.constructed()).isEmpty();
        }
    }

    @Test
    void shouldListEveryFormByName_whenPrintingIsNotAsked() {
        savedForms();

        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, false))
                .extracting(EctFormData.PatientForm::getFormName).containsExactly("Annual", "Annual", "CHF", "FAKE history closed");
        assertThat(manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, false).getLast().problem)
                .contains("The saved record is kept");
    }

    @Test
    void shouldFailAttachmentList_whenAttachableRecordsCannotBeRead() {
        savedForms();
        site.failures.put("formAnnual", new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "formAnnual"));

        assertThatThrownBy(() -> manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, true))
                .isInstanceOf(HistoryUnavailable.class);
    }

    @Test
    void shouldNameAttachedForm_withoutFormsThatCannotBeAttached() {
        savedForms();
        site.row(123, "formchf", 12, "2026-10-01", "101", null);

        assertThat(ticklerAttachments().formNamesByFormId(loggedInInfo, 123)).isEqualTo(Map.of("11", "Annual", "12", "Annual"));
        assertThat(ticklerAttachments().belongsToPatient(loggedInInfo, DocumentType.FORM, 13, null, 123)).isFalse();
    }

    @Test
    void shouldGiveAttachedFormNoName_whenAttachableRecordsCannotBeRead() {
        savedForms();
        site.row(123, "formchf", 12, "2026-10-01", "101", null);
        site.failures.put("formAnnual", new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "formAnnual"));

        assertThat(ticklerAttachments().formNamesByFormId(loggedInInfo, 123)).isEmpty();
        assertThat(ticklerAttachments().belongsToPatient(loggedInInfo, DocumentType.FORM, 12, null, 123)).isTrue();
    }

    @Test
    void shouldGiveAttachedFormNoName_whenNothingCanBeRead() {
        savedForms();
        for (String source : List.of("formAnnual", "formchf", "closed")) {
            site.failures.put(source, new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, source));
        }

        assertThat(ticklerAttachments().formNamesByFormId(loggedInInfo, 123)).isEmpty();
    }

    /** The tickler list over this manager, because the wrong name came from what the two assumed about each other. */
    private TicklerAttachmentService ticklerAttachments() {
        return new TicklerAttachmentService(null, securityInfoManager, null, null, null, null, manager, null, null, null);
    }

    @Test
    void shouldRefusePrinting_whenRecordCannotBeOpened() {
        savedForms();
        EctFormData.PatientForm closed = manager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, false).getLast();

        assertThatThrownBy(() -> manager.renderForm(new MockHttpServletRequest(), new MockHttpServletResponse(), closed))
                .isInstanceOf(PDFGenerationException.class).hasMessageContaining("FAKE history closed");
    }

    @Test
    void shouldPrintReportOfInstalledForm_forAttachment() throws Exception {
        MockHttpServletRequest request = installedForm("print");
        site.saved("note", "m-note", 5, "2026-10-01");
        Path printed = Path.of("printed.pdf");
        when(lifecycle.report(any(), any(), eq(new ReportCommand("note", 7, "5", null, null, null, "print", null)))).thenReturn(new byte[] {'%', 'P', 'D', 'F'});
        when(files.createTempFile(any(), org.mockito.ArgumentMatchers.argThat(content -> content != null && content.toString().equals("%PDF")))).thenReturn(printed);

        assertThat(manager.renderForm(request, new MockHttpServletResponse(), new EctFormData.PatientForm("", "note-alias", 5, 7))).isSameAs(printed);
    }

    @Test
    void shouldRefuseToGuess_whenNumberStandsForTwoRecords() {
        MockHttpServletRequest request = installedForm("print");
        site.describe("old");
        site.granted.put("m-note", java.util.Set.of("old"));
        site.saved("note", "m-note", 5, "2026-10-01");
        site.saved(new io.github.carlos_emr.carlos.form.engine.store.RecordRef("old", 5), "note", "m-note", "2026-10-02", "101");

        assertThatThrownBy(() -> manager.renderForm(request, new MockHttpServletResponse(), new EctFormData.PatientForm("", "note-alias", 5, 7)))
                .isInstanceOf(PDFGenerationException.class);
        org.mockito.Mockito.verifyNoInteractions(lifecycle, files);
    }

    @Test
    void shouldFailPacket_whenInstalledFormRefusesReport() throws Exception {
        MockHttpServletRequest request = installedForm("print");
        site.saved("note", "m-note", 5, "2026-10-01");
        when(lifecycle.report(any(), any(), any())).thenThrow(new FormRefusal(FormRefusal.Code.REPORT, "FAKE refusal"));

        assertThatThrownBy(() -> manager.renderForm(request, new MockHttpServletResponse(), new EctFormData.PatientForm("", "note-alias", 5, 7)))
                .isInstanceOf(PDFGenerationException.class);
    }

    @Test
    void shouldRefuseAttachment_whenFormHasNoReportForIt() {
        MockHttpServletRequest request = installedForm(null);
        site.saved("note", "m-note", 5, "2026-10-01");

        assertThatThrownBy(() -> manager.renderForm(request, new MockHttpServletResponse(), new EctFormData.PatientForm("", "note-alias", 5, 7)))
                .isInstanceOf(PDFGenerationException.class);
        org.mockito.Mockito.verifyNoInteractions(lifecycle, files);
    }

    private MockHttpServletRequest installedForm(String report) {
        site.attachable("note", report);
        when(securityInfoManager.hasPrivilege(any(), eq("_form"), eq(SecurityInfoManager.READ), eq("7"))).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), site.user);
        return request;
    }

    /** Two annual records of which the older was edited last, another form and one that is not installed. */
    private void savedForms() {
        when(securityInfoManager.hasPrivilege(any(), eq("_form"), eq(SecurityInfoManager.READ), eq("123"))).thenReturn(true);
        site.register("Annual", "../form/formannual.jsp?demographic_no=", "formAnnual", 1);
        site.register("CHF", "../form/formchf.jsp?demographic_no=", "formchf", 2);
        site.describe("closed");
        site.row(123, "formAnnual", 11, "2026-10-05", "101", null);
        site.row(123, "formAnnual", 12, "2026-10-01", "101", null);
        site.row(123, "formchf", 13, "2026-10-01", "101", null);
        site.row(123, "closed", 14, "2026-10-01", "101", null);
    }

    @Test
    @DisplayName("should use demographic-scoped form read privilege when rendering transport container")
    void shouldUseDemographicScopedPrivilege_whenRenderingTransportContainer() {
        when(formTransportContainer.getDemographicNo()).thenReturn("123");

        assertThatThrownBy(() -> manager.renderForm(loggedInInfo, formTransportContainer))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should use patient form demographic when rendering patient form")
    void shouldUsePatientFormDemographic_whenRenderingPatientForm() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        EctFormData.PatientForm form = new EctFormData.PatientForm("formAnnual", "Annual", 45, 123);

        assertThatThrownBy(() -> manager.renderForm(request, response, form))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should use patient form demographic before request demographic when rendering patient form")
    void shouldUsePatientFormDemographic_beforeRequestDemographic() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        request.setParameter("demographicNo", "456");
        EctFormData.PatientForm form = new EctFormData.PatientForm("formAnnual", "Annual", 45, 123);

        assertThatThrownBy(() -> manager.renderForm(request, response, form))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "456");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should ignore request form metadata when rendering an attached patient form")
    void shouldIgnoreRequestFormMetadata_whenRenderingPatientForm() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        request.setParameter("formId", "999");
        request.setParameter("formName", "Other");
        request.setParameter("demographicNo", "456");
        EctFormData.PatientForm form = new EctFormData.PatientForm("formAnnual", "Annual", 45, 123);
        Path renderedPath = Path.of("target/form-preview.pdf");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123")).thenReturn(true);

        try (MockedConstruction<FormTransportContainer> transportConstruction =
                     mockConstruction(FormTransportContainer.class);
             MockedStatic<ConvertToEdoc> convertToEdocMock = mockStatic(ConvertToEdoc.class)) {
            convertToEdocMock.when(() -> ConvertToEdoc.saveAsTempPDF(any(FormTransportContainer.class), any()))
                    .thenReturn(renderedPath);

            assertThat(manager.renderForm(request, response, form)).isEqualTo(renderedPath);

            assertThat(transportConstruction.constructed()).hasSize(1);
            FormTransportContainer transport = transportConstruction.constructed().get(0);
            verify(transport).setDemographicNo("123");
            verify(transport).setFormName("Annual");
            verify(transport).setSubject("Annual Form ID 45");
        }

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "456");
        verify(encounterFormDao, atLeastOnce()).findByFormName("Annual");
        verify(encounterFormDao, never()).findByFormName("Other");
    }

    @Test
    @DisplayName("should allow demographic-scoped form read privilege when rendering patient form")
    void shouldAllowDemographicScopedPrivilege_whenRenderingPatientForm() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        EctFormData.PatientForm form = new EctFormData.PatientForm("formAnnual", "Annual", 45, 123);
        Path renderedPath = Path.of("target/form-preview.pdf");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123")).thenReturn(true);

        try (MockedStatic<ConvertToEdoc> convertToEdocMock = mockStatic(ConvertToEdoc.class)) {
            convertToEdocMock.when(() -> ConvertToEdoc.saveAsTempPDF(any(FormTransportContainer.class), any()))
                    .thenReturn(renderedPath);

            assertThat(manager.renderForm(request, response, form)).isEqualTo(renderedPath);
        }

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should throw PDFGenerationException when conversion silently returns null")
    void shouldThrowPdfGenerationException_whenConversionReturnsNull() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        EctFormData.PatientForm form = new EctFormData.PatientForm("formAnnual", "Annual", 45, 123);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123")).thenReturn(true);

        try (MockedStatic<ConvertToEdoc> convertToEdocMock = mockStatic(ConvertToEdoc.class)) {
            // ConvertToEdoc swallows an internal conversion failure and returns null (does not throw).
            convertToEdocMock.when(() -> ConvertToEdoc.saveAsTempPDF(any(FormTransportContainer.class), any()))
                    .thenReturn(null);

            // Must fail with a named exception, not return null (which callers NPE on via path.toString()).
            assertThatThrownBy(() -> manager.renderForm(request, response, form))
                    .isInstanceOf(PDFGenerationException.class)
                    .hasMessageContaining("could not be converted into a PDF");
        }
    }

    @Test
    @DisplayName("should use request demographic when rendering without patient form")
    void shouldUseRequestDemographic_whenRenderingWithoutPatientForm() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoRequest(request, loggedInInfo);
        request.setParameter("demographicNo", "123");

        assertThatThrownBy(() -> manager.renderForm(request, response, null))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should use demographic-scoped form read privilege when fetching form by id")
    void shouldUseDemographicScopedPrivilege_whenFetchingFormById() {
        assertThatThrownBy(() -> manager.getFormById(loggedInInfo, 45, 123))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_form)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, null);
    }
}
