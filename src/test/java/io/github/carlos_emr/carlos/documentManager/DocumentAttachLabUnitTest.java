// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("fast")
class DocumentAttachLabUnitTest extends CarlosUnitTestBase {
    private ConsultDocsDao consultDocs;
    private EFormDocsDao eformDocs;
    private PatientLabRoutingDao routing;
    private ConsultationRequestDao consults;
    private EFormDataDao eforms;
    private PlatformTransactionManager transactions;
    private DocumentAttach attachments;

    @BeforeEach
    void setUp() {
        consultDocs = createAndRegisterMock(ConsultDocsDao.class);
        eformDocs = createAndRegisterMock(EFormDocsDao.class);
        routing = createAndRegisterMock(PatientLabRoutingDao.class);
        consults = createAndRegisterMock(ConsultationRequestDao.class);
        eforms = createAndRegisterMock(EFormDataDao.class);
        transactions = createAndRegisterMock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        attachments = new DocumentAttach(42, false, collaborators(null));
    }

    private DocumentAttach.Collaborators collaborators(AttachmentSelectionAccess access) {
        return new DocumentAttach.Collaborators(
                consultDocs, eformDocs, access, null, transactions, consults, null, null, eforms, routing, null, null);
    }

    private void consultOwner(int patient) {
        ConsultationRequest owner = new ConsultationRequest();
        owner.setDemographicId(patient);
        when(consults.lockForAttachmentSync(12)).thenReturn(owner);
    }

    private void eformOwner(int patient) {
        EFormData owner = new EFormData();
        owner.setCurrent(true);
        owner.setDemographicId(patient);
        when(eforms.lockForAttachmentSync(12)).thenReturn(owner);
    }

    @Test
    void shouldRejectChangesToRetiredParent_whenRevisionWonTheLock() {
        EFormData owner = new EFormData();
        owner.setDemographicId(42);
        owner.setCurrent(false);
        when(eforms.lockForAttachmentSync(12)).thenReturn(owner);
        assertThatThrownBy(() -> attachments.attachToEForm(new String[0], DocumentType.LAB, "provider", 12))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retired");
        verifyNoInteractions(eformDocs, routing);
    }

    private void routed(String source, int id, int patient) {
        PatientLabRouting row = new PatientLabRouting();
        row.setDemographicNo(patient);
        when(routing.findByLabNoAndLabType(id, source)).thenReturn(List.of(row));
    }

    @Test
    void shouldPersistBothSources_whenConsultLabsHaveSameNumericId() {
        consultOwner(42);
        routed("HL7", 7, 42);
        routed("MDS", 7, 42);
        attachments.attachToConsult(new String[]{"HL7:7", "MDS:7", "HL7:7"}, DocumentType.LAB, "provider", 12);
        ArgumentCaptor<ConsultDocs> rows = ArgumentCaptor.forClass(ConsultDocs.class);
        verify(consultDocs, times(2)).persist(rows.capture());
        assertThat(rows.getAllValues()).extracting(ConsultDocs::getLabType).containsExactly("HL7", "MDS");
        assertThat(rows.getAllValues()).allSatisfy(row -> {
            assertThat(row.getDocumentNo()).isEqualTo(7);
            assertThat(row.getRequestId()).isEqualTo(12);
            assertThat(row.getProviderNo()).isEqualTo("provider");
        });
        verify(transactions).commit(any());
    }

    @Test
    void shouldDetachOnlySelectedSource_whenEformLabsHaveSameNumericId() {
        eformOwner(42);
        routed("MDS", 7, 42);
        EFormDocs hl7 = new EFormDocs(12, 7, "L", "provider");
        hl7.setId(1);
        hl7.setLabType("HL7");
        EFormDocs mds = new EFormDocs(12, 7, "L", "provider");
        mds.setId(2);
        mds.setLabType("MDS");
        when(eformDocs.findByFdidIdDocTypeForUpdate(12, "L")).thenReturn(List.of(hl7, mds));
        attachments.attachToEForm(new String[]{"MDS:7"}, DocumentType.LAB, "provider", 12);
        assertThat(hl7.getDeleted()).isEqualTo("Y");
        assertThat(mds.getDeleted()).isNull();
        verify(eformDocs).merge(hl7);
        verify(eformDocs, never()).merge(mds);
        verify(eformDocs, never()).persist(any());
    }

    @Test
    void shouldKeepBothRowsButRejectGroupRemoval_whenThePickerCannotDistinguishUnresolvedLinks() {
        eformOwner(42);
        var first = new EFormDocs(12, 77, "L", "999998");
        first.setId(5);
        first.setLabType("UNRESOLVED");
        var second = new EFormDocs(12, 77, "L", "999997");
        second.setId(6);
        second.setLabType("UNRESOLVED");
        when(eformDocs.findByFdidIdDocTypeForUpdate(12, "L")).thenReturn(List.of(first, second));

        attachments.attachToEForm(new String[]{"UNRESOLVED:77"}, DocumentType.LAB, "provider", 12);
        verify(transactions).commit(any());
        routed("MDS", 77, 42);
        assertThatThrownBy(() -> attachments.attachToEForm(new String[]{"MDS:77"}, DocumentType.LAB, "provider", 12))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Review");
        verify(transactions).rollback(any());
        verify(eformDocs, never()).merge(any());
        verify(eformDocs, never()).persist(any());
        assertThat(first.getDeleted()).isNull();
        assertThat(second.getDeleted()).isNull();
    }

    @Test
    void shouldValidateWholeSelectionBeforeDetach_whenOneLabBelongsToAnotherPatient() {
        consultOwner(42);
        routed("HL7", 8, 99);
        ConsultDocs existing = new ConsultDocs(12, 7, "L", "provider");
        existing.setLabType("MDS");
        when(consultDocs.findByRequestIdDocTypeForUpdate(12, "L")).thenReturn(List.of(existing));
        assertThatThrownBy(() -> attachments.attachToConsult(new String[]{"HL7:8"}, DocumentType.LAB, "provider", 12))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(existing.getDeleted()).isNull();
        verify(consultDocs, never()).merge(any());
        verify(consultDocs, never()).persist(any());
        verify(transactions).rollback(any());
    }

    @Test
    void shouldRejectWrongParentPatient_whenSubmittingEformAttachments() {
        eformOwner(99);
        assertThatThrownBy(() -> attachments.attachToEForm(new String[]{}, DocumentType.LAB, "provider", 12))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(eformDocs, routing);
    }

    @Test
    void shouldKeepUnresolvedLegacyRow_whenAlreadyAttachedAndUnchanged() {
        consultOwner(42);
        ConsultDocs existing = new ConsultDocs(12, 7, "L", "provider");
        when(consultDocs.findByRequestIdDocTypeForUpdate(12, "L")).thenReturn(List.of(existing));
        attachments.attachToConsult(new String[]{"UNRESOLVED:7"}, DocumentType.LAB, "provider", 12);
        verify(consultDocs, never()).merge(any());
        verify(consultDocs, never()).persist(any());
        assertThat(existing.getLabType()).isNull();
    }

    @Test
    void shouldRejectInventedUnresolvedRow_whenNoSuchAttachmentExists() {
        consultOwner(42);
        assertThatThrownBy(() -> attachments.attachToConsult(new String[]{"UNRESOLVED:7"}, DocumentType.LAB, "provider", 12))
                .isInstanceOf(IllegalArgumentException.class);
        verify(consultDocs, never()).persist(any());
    }

    @Test
    void shouldRejectNonHl7BeforeWrites_whenOceanCannotCarryLabSource() {
        consultOwner(42);
        routed("MDS", 7, 42);
        DocumentAttach ocean = new DocumentAttach(42, true, collaborators(null));
        assertThatThrownBy(() -> ocean.attachToConsult(new String[]{"MDS:7"}, DocumentType.LAB, "provider", 12))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Ocean");
        verify(consultDocs, never()).persist(any());
        verify(consultDocs, never()).merge(any());
    }
    @Test
    void shouldRollbackBeforeDetaching_whenDocumentOwnershipValidationFails() {
        consultOwner(42);
        var info = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        var access = createAndRegisterMock(AttachmentSelectionAccess.class);
        ConsultDocs existing = new ConsultDocs(12, 7, "D", "provider");
        when(consultDocs.findByRequestIdDocTypeForUpdate(12, "D")).thenReturn(List.of(existing));
        when(access.validate(eq(info), eq(DocumentType.DOC), eq(42), any(), any()))
                .thenThrow(new IllegalArgumentException("Attachment does not belong to this patient"));
        DocumentAttach secured = new DocumentAttach(info, 42, false, collaborators(access));
        assertThatThrownBy(() -> secured.attachToConsult(new String[]{"8"}, DocumentType.DOC, "provider", 12))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(existing.getDeleted()).isNull();
        verify(consultDocs, never()).persist(any());
        verify(consultDocs, never()).merge(any());
        verify(transactions).rollback(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseCopyingRestrictedLabs_evenIfAccessChangedSinceTheFormWasOpened(boolean canRead) {
        eformOwner(42);
        var info = new LoggedInInfo();
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(info, "_lab", "r", "42")).thenReturn(canRead);
        var access = new AttachmentSelectionAccess(security, null, null, null, null);
        registerMock(AttachmentSelectionAccess.class, access);
        var secured = new DocumentAttach(info, 42, false, collaborators(access));
        // A page opened before the upgrade may still submit its old placeholder.
        String[] selection = {"RESTRICTED"};
        assertThatThrownBy(() -> secured.attachToEForm(selection, DocumentType.LAB, "provider", 12))
                .isInstanceOf(canRead ? IllegalArgumentException.class : SecurityException.class);
        verify(eformDocs, never()).persist(any());
        verify(eformDocs, never()).merge(any());
        verify(transactions).rollback(any());
    }

    @Test
    void shouldPreserveRestrictedEformDocuments_withoutWriting() {
        eformOwner(42);
        var info = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        var access = createAndRegisterMock(AttachmentSelectionAccess.class);
        EFormDocs existing = new EFormDocs(12, 7, "D", "provider");
        when(eformDocs.findByFdidIdDocTypeForUpdate(12, "D")).thenReturn(List.of(existing));
        when(access.validate(info, DocumentType.DOC, 42, List.of("7"), List.of("7"))).thenReturn(false);
        new DocumentAttach(info, 42, false, collaborators(access)).attachToEForm(new String[]{"7"}, DocumentType.DOC, "provider", 12);
        verify(eformDocs, never()).persist(any());
        verify(eformDocs, never()).merge(any());
        assertThat(existing.getDeleted()).isNull();
    }

}
