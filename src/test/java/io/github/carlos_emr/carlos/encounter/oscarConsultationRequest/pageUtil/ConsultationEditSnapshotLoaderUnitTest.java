/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.AttachmentSelectionAccess;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.UnavailableHrmAttachmentService;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@Tag("unit")
class ConsultationEditSnapshotLoaderUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"chart", "consultation", "module"})
    void refusesBeforeLoadingClinicalFieldsOrPanelsWhenReadAccessIsMissing(String denied) {
        var requests = mock(ConsultationRequestDao.class);
        var extras = mock(ConsultationRequestExtDao.class);
        var attachments = mock(ConsultDocsDao.class);
        var security = mock(SecurityInfoManager.class);
        var panels = mock(ConsultationManager.class);
        var unavailable = mock(UnavailableHrmAttachmentService.class);
        var user = mock(LoggedInInfo.class);
        var stored = new ConsultationRequest();
        stored.setDemographicId(42);
        when(requests.find(7)).thenReturn(stored);
        when(security.hasPrivilege(user, "_con", "r", "42")).thenReturn(!"consultation".equals(denied));
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(!"chart".equals(denied));
        when(security.hasPrivilege(user, "_con", "r", (String) null)).thenReturn(!"module".equals(denied));

        var loader = new ConsultationEditSnapshotLoader(requests, extras, attachments, security, panels, unavailable,
                mock(AttachmentOwnershipService.class), mock(AttachmentSelectionAccess.class),
                mock(ConsultationFormValuesLoader.class), mock(ConsultationRequestDetailsFactory.class));
        assertThatThrownBy(() -> loader.load(user, "7", "99", null, null)).isInstanceOf(SecurityException.class);
        verify(requests, never()).getConsultation(any());
        verifyNoInteractions(extras, attachments, panels, unavailable);
    }

    /** 11 is the patient's letter, 12 was deleted, 13 is another patient's, 14 is hidden from this user; eForm 22 is gone. */
    @Test
    void shouldSetApartStoredRecordsThatCannotBeShown_withoutNamingAnotherPatients() {
        var requests = mock(ConsultationRequestDao.class);
        var attachments = mock(ConsultDocsDao.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var manager = createAndRegisterMock(ConsultationManager.class);
        var ownership = mock(AttachmentOwnershipService.class);
        var selections = mock(AttachmentSelectionAccess.class);
        var user = mock(LoggedInInfo.class);
        var demographics = createAndRegisterMock(DemographicManager.class);
        when(demographics.getDemographic(user, 42)).thenReturn(mock(Demographic.class));
        // CommonLabResultData looks these up once, when its class is loaded.
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        var providers = createAndRegisterMock(ProviderDao.class);
        var stored = new ConsultationRequest();
        org.springframework.test.util.ReflectionTestUtils.setField(stored, "id", 7);
        stored.setDemographicId(42);
        when(requests.find(7)).thenReturn(stored);
        when(requests.getConsultation(7)).thenReturn(stored);
        when(security.hasPrivilege(user, "_con", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);
        when(security.hasPrivilege(user, "_con", "r", (String) null)).thenReturn(true);
        List<ConsultDocs> rows = new ArrayList<>();
        for (int document : new int[]{11, 12, 13, 14}) rows.add(new ConsultDocs(7, document, ConsultDocs.DOCTYPE_DOC, "999998"));
        for (int eForm : new int[]{21, 22}) rows.add(new ConsultDocs(7, eForm, ConsultDocs.DOCTYPE_EFORM, "999998"));
        rows.forEach(row -> row.setId(100 + row.getDocumentNo()));
        when(attachments.findByRequestId(7)).thenReturn(rows);
        ArrayList<EDoc> listed = new ArrayList<>();
        for (String document : List.of("11", "12", "13")) {
            EDoc row = new EDoc();
            row.setDocId(document);
            row.setDescription("FAKE document " + document);
            listed.add(row);
        }
        EFormData eForm = mock(EFormData.class);
        when(eForm.getId()).thenReturn(21);
        when(manager.getAttachedEForms("7")).thenReturn(List.of(eForm));
        when(ownership.retainOwned(eq(DocumentType.DOC), eq(42), any(), any())).thenReturn(List.of(listed.get(0)));
        when(ownership.retainOwned(eq(DocumentType.EFORM), eq(42), any(), any())).thenReturn(List.of(eForm));
        when(selections.isMissing(DocumentType.DOC, 42, "12")).thenReturn(true);
        var detailsFactory = mock(ConsultationRequestDetailsFactory.class);
        when(detailsFactory.create()).thenReturn(mock(EctConsultationFormRequestUtil.class));
        var loader = new ConsultationEditSnapshotLoader(requests, mock(ConsultationRequestExtDao.class), attachments, security,
                manager, mock(UnavailableHrmAttachmentService.class), ownership, selections,
                new ConsultationFormValuesLoader(manager, demographics, providers), detailsFactory);

        try (var documents = mockStatic(EDocUtil.class);
             var labs = mockConstruction(CommonLabResultData.class, (mock, context) ->
                     when(mock.populateLabResultsData(any(), any(), any(), eq(true))).thenReturn(new ArrayList<>()))) {
            documents.when(() -> EDocUtil.listDocs(user, "42", "7", EDocUtil.ATTACHED)).thenReturn(listed);

            var snapshot = loader.load(user, "7", null, null, null);

            assertThat(snapshot.documents()).extracting(EDoc::getDocId).containsExactly("11");
            assertThat(snapshot.unavailableDocuments()).containsExactly(
                    java.util.Map.entry(12, "FAKE document 12"), java.util.Map.entry(13, ""), java.util.Map.entry(14, ""));
            assertThat(snapshot.eForms()).containsExactly(eForm);
            assertThat(snapshot.unavailableEForms()).containsExactly(java.util.Map.entry(22, ""));
        }
    }

    @Test
    void ordersOnlyStoredHl7VersionsWithoutMatchingCollidingSourcesOrLookingUpUnavailableLabs() {
        var first = new LabResultData(LabResultData.HL7TEXT);
        first.setSegmentID("10");
        var second = new LabResultData(LabResultData.HL7TEXT);
        second.setSegmentID("20");
        var mds = new LabResultData(LabResultData.MDS);
        mds.setSegmentID("10");
        var unavailable = new LabResultData(LabResultData.HL7TEXT);
        unavailable.setSegmentID("40");
        unavailable.setAttachmentUnavailable(true);
        List<String> lookups = new ArrayList<>();
        var sorted = ConsultationEditSnapshotLoader.sortLabVersions(new ArrayList<>(List.of(mds, unavailable, first, second)), id -> {
            lookups.add(id);
            return "10,20";
        });
        assertThat(sorted).containsExactlyInAnyOrder(first, second, mds, unavailable).containsSubsequence(second, first);
        assertThat(first.getDescription()).isEqualTo("v1");
        assertThat(mds.getDescription()).isNotEqualTo("v1");
        assertThat(lookups).containsExactly("20");
    }
}
