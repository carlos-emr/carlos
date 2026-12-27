/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.CopySource;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Patient and eForm ownership checks and packet rendering with saved attachment links. */
@Tag("unit")
@Tag("documentManager")
class DocumentAttachmentManagerEFormAccessUnitTest extends CarlosUnitTestBase {
    private final DocumentAttachmentManagerImpl manager = new DocumentAttachmentManagerImpl();
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final EformDataManager forms = mock(EformDataManager.class);
    private final EFormDataDao originals = mock(EFormDataDao.class);
    private final EFormDocsDao links = mock(EFormDocsDao.class);
    private final LoggedInInfo user = new LoggedInInfo();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "eformDataManager", forms);
        ReflectionTestUtils.setField(manager, "eFormDataDao", originals);
        ReflectionTestUtils.setField(manager, "eFormDocsDao", links);
        when(security.hasPrivilege(user, "_eform", "r", 123)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 123)).thenReturn(true);
        EFormData owner = new EFormData();
        owner.setDemographicId(123);
        owner.setFormId(1);
        owner.setCurrent(true);
        when(originals.lockForAttachmentSync(66)).thenReturn(owner);
        when(forms.findByFdid(user, 66)).thenReturn(owner);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepThePrimaryPdfOnlyForACompletePacket_whenResolvingFormLinks(boolean missing, @TempDir Path directory) throws Exception {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setAttribute("fdid", "66");
        Path primary = Files.createFile(directory.resolve("primary.pdf"));
        when(forms.createEformPdfWithCompleteness(user, 66, null))
                .thenReturn(new EformDataManager.EformPdfRender(primary, EFormRenderCompletenessReport.complete()));
        var failure = new PDFGenerationException("Missing attached form");
        if (missing) {
            when(forms.resolveFormsForPdf(user, "66", "123")).thenThrow(failure);
        } else {
            when(forms.resolveFormsForPdf(user, "66", "123")).thenReturn(List.of());
        }

        // CommonLabResultData requests these beans when the class is first loaded.
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        registerMock(SecurityInfoManager.class, security);
        try (var eforms = mockStatic(EFormUtil.class);
             var documents = mockStatic(EDocUtil.class);
             var labs = mockConstruction(CommonLabResultData.class);
             var paths = mockStatic(PathValidationUtils.class)) {
            paths.when(() -> PathValidationUtils.isInApplicationTempDirectory(primary.toFile())).thenReturn(true);
            if (missing) {
                assertThatThrownBy(() -> manager.renderEFormWithAttachments(request, response)).isSameAs(failure);
                assertThat(primary).doesNotExist();
            } else {
                assertThat(manager.renderEFormWithAttachments(request, response)).isEqualTo(primary);
                assertThat(primary).exists();
            }
            verify(forms).resolveFormsForPdf(user, "66", "123");
        }
    }

    private List<String> readLabs(boolean global, boolean patient) {
        when(security.hasPrivilege(user, "_lab", "r", null)).thenReturn(global);
        when(security.hasPrivilege(user, "_lab", "r", 123)).thenReturn(patient);
        return manager.getEFormAttachments(user, 66, DocumentType.LAB, 123);
    }

    private void storeLabs() {
        EFormDocs resolved = new EFormDocs(66, 77, "L", "999998");
        resolved.setLabType("MDS");
        when(links.findByFdidIdDocType(66, DocumentType.LAB.getType())).thenReturn(List.of(
                resolved, new EFormDocs(66, 78, "L", "999998"), new EFormDocs(66, 79, "L", "999998")));
    }

    @Test
    void shouldReturnQualifiedReferences_whenBothLabReadsAreGranted() {
        storeLabs();
        assertThat(readLabs(true, true)).containsExactly("MDS:77", "UNRESOLVED:78", "UNRESOLVED:79");
    }

    @ParameterizedTest
    @CsvSource({"false,true", "true,false"})
    void shouldConcealNumbersCountsAndSources_whenEitherLabReadIsDenied(boolean global, boolean patient) {
        assertThat(readLabs(global, patient)).isEmpty();
        storeLabs();
        assertThat(readLabs(global, patient)).isEmpty();
        verifyNoInteractions(links);
    }

    @Test
    void shouldRefuseAnOmittedForm_whenItsReportWasUnavailableOnReopen() {
        when(security.hasPrivilege(user, "_form", "r", 123)).thenReturn(true);
        when(links.findByFdidIdDocTypeForUpdate(66, DocumentType.FORM.getType()))
                .thenReturn(List.of(new EFormDocs(66, 12, "F", "999998")));
        var hidden = new CopySource(66, Set.of(), Set.of());
        assertThatThrownBy(() -> manager.prepareLabCopy(user, hidden, 123, 1, new String[0]))
                .isInstanceOf(DocumentAttachmentManager.UnresolvedFormLinksException.class);

        var shown = new CopySource(66, Set.of(), Set.of("12"));
        assertThat(manager.prepareLabCopy(user, shown, 123, 1, new String[0])).isEmpty();
        when(security.hasPrivilege(user, "_form", "r", 123)).thenReturn(false);
        assertThatThrownBy(() -> manager.prepareLabCopy(user, shown, 123, 1, new String[0]))
                .isInstanceOf(SecurityException.class).hasMessageNotContaining("12");
    }

    @Test
    void shouldAllowRestrictedCopy_whenNoActiveLabLinkExists() {
        assertThat(manager.prepareLabCopy(user, new CopySource(66, Set.of()), 123, 1, new String[0])).isEmpty();
        var order = inOrder(originals, links);
        order.verify(originals).lockPatientForSave(123);
        order.verify(originals).lockForAttachmentSync(66);
        order.verify(links).findByFdidIdDocTypeForUpdate(66, DocumentType.LAB.getType());
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false"})
    void shouldPreventDroppingLabs_whenAccessWasMissingAtRenderOrSave(boolean shown, boolean allowed) {
        when(security.hasPrivilege(user, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilege(user, "_lab", "r", 123)).thenReturn(allowed);
        when(links.findByFdidIdDocTypeForUpdate(66, DocumentType.LAB.getType()))
                .thenReturn(List.of(new EFormDocs(66, 77, "L", "999998")));
        var source = new CopySource(66, shown ? Set.of("UNRESOLVED:77") : Set.of());
        assertThatThrownBy(() -> manager.prepareLabCopy(user, source, 123, 1, new String[0]))
                .isInstanceOf(SecurityException.class).hasMessageNotContaining("77");
    }

    @Test
    void shouldSkipCopyWork_whenCreatingANewForm() {
        assertThat(manager.prepareLabCopy(user, null, 123, 1, new String[0])).isEmpty();
        verifyNoInteractions(originals, links);
    }

    private CopySource shownLab(String storedType) {
        when(security.hasPrivilege(user, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilege(user, "_lab", "r", 123)).thenReturn(true);
        var link = new EFormDocs(66, 77, "L", "999998");
        link.setId(5);
        link.setLabType(storedType);
        when(links.findByFdidIdDocTypeForUpdate(66, "L")).thenReturn(List.of(link));
        return new CopySource(66, Set.of("UNRESOLVED:77"));
    }

    @Test
    void shouldRejectChangedLabSource_whenNumberStillMatches() {
        var source = shownLab("HL7");
        assertThatThrownBy(() -> manager.prepareLabCopy(user, source, 123, 1, new String[]{"UNRESOLVED:77"}))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldStopBeforeCopyInEitherOrder_whenTwoImportedLinksShareThePickerKey(boolean reverse) {
        var source = shownLab("UNRESOLVED");
        var first = new EFormDocs(66, 77, "L", "999998");
        first.setId(5);
        first.setLabType("UNRESOLVED");
        first.setAttachDate(new Date(1685577600000L));
        var second = new EFormDocs(66, 77, "L", "999997");
        second.setId(6);
        second.setLabType("UNRESOLVED");
        second.setAttachDate(new Date(1685664000000L));
        var rows = List.of(first, second);
        when(links.findByFdidIdDocTypeForUpdate(66, "L")).thenReturn(reverse ? rows.reversed() : rows);

        String key = "UNRESOLVED:77";
        for (String[] selected : new String[][]{{key, key}, {key}, {}, {"MDS:77"}}) {
            assertThatThrownBy(() -> manager.prepareLabCopy(user, source, 123, 1, selected))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Review")
                    .hasMessageNotContaining("77").hasMessageNotContaining("999998").hasMessageNotContaining("999997");
        }
        verify(links, times(4)).findByFdidIdDocTypeForUpdate(66, DocumentType.FORM.getType());
        verify(links, times(4)).findByFdidIdDocTypeForUpdate(66, "L");
        verifyNoMoreInteractions(links);
        assertThat(rows).extracting(EFormDocs::getId).containsExactly(5, 6);
        assertThat(rows).extracting(EFormDocs::getProviderNo).containsExactly("999998", "999997");
        assertThat(rows).extracting(EFormDocs::getAttachDate)
                .containsExactly(new Date(1685577600000L), new Date(1685664000000L));
        assertThat(rows).allSatisfy(row -> assertThat(row.getDeleted()).isNull());
    }

    @Test
    void shouldRejectNativeOrInventedMarkers_whenClaimedAsImported() {
        var nativeSource = shownLab(null);
        assertThatThrownBy(() -> manager.prepareLabCopy(user, nativeSource, 123, 1, new String[]{"UNRESOLVED:77"}))
                .isInstanceOf(IllegalArgumentException.class);
        var imported = shownLab("UNRESOLVED");
        assertThatThrownBy(() -> manager.prepareLabCopy(user, imported, 123, 1, new String[]{"UNRESOLVED:78"}))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectCopy_whenSourceHasRetired() {
        var source = shownLab("UNRESOLVED");
        originals.lockForAttachmentSync(66).setCurrent(false);
        assertThatThrownBy(() -> manager.prepareLabCopy(user, source, 123, 1, new String[0]))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRequireCurrentEformAndPatientAccess_whenRetainingMarkers(boolean locked) {
        var source = shownLab("UNRESOLVED");
        when(security.isAllowedAccessToPatientRecord(user, 123)).thenReturn(!locked);
        when(security.hasPrivilege(user, "_eform", "r", 123)).thenReturn(locked);
        assertThatThrownBy(() -> manager.prepareLabCopy(user, source, 123, 1, new String[0]))
                .isInstanceOf(SecurityException.class);
    }

    @ParameterizedTest
    @CsvSource({"67,123,1", "66,456,1", "66,123,2"})
    void shouldRefuseCopy_whenSourceIsMissingOrDoesNotMatch(int fdid, int patient, int template) {
        assertThatThrownBy(() -> manager.prepareLabCopy(user, new CopySource(fdid, Set.of()), patient, template, new String[0]))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(links);
    }

    @Test
    void shouldLeaveOtherFamiliesUnchanged_whenNoLabPrivilegeExists() {
        when(links.findByFdidIdDocType(66, DocumentType.DOC.getType()))
                .thenReturn(List.of(new EFormDocs(66, 16, "D", "999998")));
        assertThat(manager.getEFormAttachments(user, 66, DocumentType.DOC, 123)).containsExactly("16");
    }

    @ParameterizedTest
    @CsvSource({"66,", "66,0", ",123", "0,123"})
    void shouldRefuseInvalidLabOwners_beforeLookingUpTheForm(Integer fdid, Integer patient) {
        assertThatThrownBy(() -> manager.getEFormAttachments(user, fdid, DocumentType.LAB, patient))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(forms, links);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRejectLabLookup_whenTheFormIsMissingOrForAnotherPatient(boolean missing) {
        EFormData other = new EFormData();
        other.setDemographicId(456);
        when(forms.findByFdid(user, 66)).thenReturn(missing ? null : other);
        assertThatThrownBy(() -> readLabs(true, true)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(links);
    }

    @Test
    void shouldDenyLabLookup_whenTheFormReadPrivilegeIsMissing() {
        when(security.hasPrivilege(user, "_eform", "r", 123)).thenReturn(false);
        assertThatThrownBy(() -> readLabs(true, true)).isInstanceOf(RuntimeException.class)
                .hasMessageContaining("_eform");
        verifyNoInteractions(forms, links);
    }

    @Test
    void shouldDenyLabLookup_whenThePatientRecordIsLocked() {
        when(security.isAllowedAccessToPatientRecord(user, 123)).thenReturn(false);
        assertThatThrownBy(() -> readLabs(true, true)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(forms, links);
    }
}
