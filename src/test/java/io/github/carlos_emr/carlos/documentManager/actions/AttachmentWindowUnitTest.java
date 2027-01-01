/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManagerImpl;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApproval;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.managers.DocumentManagerImpl;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.EformTextOverflowException;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.core.LogEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The window in which a user chooses attachments, and its previews: {@link AttachmentPickerController},
 * {@link AttachmentPreviewController}, {@link EFormPreviewController} and {@link PreparedPdfController}.
 *
 * @since 2026-04-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Attachment window")
@Tag("unit")
@Tag("fast")
@Tag("documentManager")
class AttachmentWindowUnitTest extends CarlosUnitTestBase {

    private static final String PICKER = "documentManager/attachDocument";

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<EDocUtil> eDocUtilMock;
    private MockedStatic<EFormUtil> eFormUtilMock;
    private MockedStatic<HRMUtil> hrmUtilMock;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private DocumentAttachmentManager mockDocumentAttachmentManager;

    @Mock
    private EFormRenderApprovalService mockEFormRenderApprovalService;

    @Mock
    private PdfPreviewCapabilityService mockPdfPreviewCapabilityService;

    @Mock
    private FormsManager mockFormsManager;

    @Mock
    private EFormDataDao mockEFormDataDao;

    @Mock
    private PatientLabRoutingDao mockPatientLabRoutingDao;

    @Mock
    private HRMDocumentToDemographicDao mockHrmDocumentToDemographicDao;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private EDoc mockEDoc;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    @Mock private io.github.carlos_emr.carlos.commn.dao.DocumentDao mockStoredDocumentDao;
    @Mock private io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao mockStoredDocumentLinks;
    @Mock private io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao mockStoredDocumentQueues;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class, mockStoredDocumentDao);
        registerMock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class, mockStoredDocumentLinks);
        registerMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class, mockStoredDocumentQueues);

        registerMock(DocumentAttachmentManager.class, mockDocumentAttachmentManager);
        registerMock(EFormRenderApprovalService.class, mockEFormRenderApprovalService);
        registerMock(PdfPreviewCapabilityService.class, mockPdfPreviewCapabilityService);
        registerMock(FormsManager.class, mockFormsManager);
        registerMock(EFormDataDao.class, mockEFormDataDao);
        registerMock(PatientLabRoutingDao.class, mockPatientLabRoutingDao);
        registerMock(HRMDocumentToDemographicDao.class, mockHrmDocumentToDemographicDao);

        // lenient: not every test exercises a privilege check (e.g. unsupported-method returns 400
        // before any hasPrivilege call), so this shared default must not trip strict-stub checks.
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), any(), any(), any())).thenReturn(true);
        lenient().when(mockSecurityInfoManager.hasPrivilegeReadOnly(any(LoggedInInfo.class), any(), any(), any())).thenReturn(true);

        lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (eDocUtilMock != null) {
            eDocUtilMock.close();
        }
        if (eFormUtilMock != null) {
            eFormUtilMock.close();
        }
        if (hrmUtilMock != null) {
            hrmUtilMock.close();
        }
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            /chooseConsultationAttachments, demographicNo=abc
            /chooseConsultationAttachments, demographicNo=-1
            /chooseEFormAttachments,        demographicNo=abc
            /chooseEFormAttachments,        demographicNo=-2
            /chooseTicklerAttachments,      demographicNo=abc
            /chooseTicklerAttachments,      demographicNo=0
            /chooseTicklerAttachments,      fdid=1
            /previewStoredDocument,         eDocId=invalid&demographicNo=123
            /previewStoredDocument,         eDocId=42
            /previewHrmReport,              demographicNo=123
            /previewLabReport,              segmentId=44&demographicNo=
            /previewEForm,                  eFormId=42
            /previewEncounterForm,          formId=45&demographicNo=123
            /previewEncounterForm,          formId=45&demographicNo=123&formName=
            """)
    void shouldAnswerBadRequest_whenAValueIsMissingOrNoNumber(String address, String parameters) throws Exception {
        observeFallbackReadersWithoutTouchingDatabase();
        try (PageServletFixture pages = with(controllerOf(address))) {
            MockHttpServletRequest sent = pages.signedIn("GET", address);
            UriComponentsBuilder.fromUriString("?" + parameters).build().getQueryParams()
                    .forEach((name, values) -> sent.setParameter(name, values.getFirst() == null ? "" : values.getFirst()));

            assertThat(pages.send(sent).getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(mockDocumentAttachmentManager, mockFormsManager, mockEFormDataDao,
                mockPatientLabRoutingDao, mockHrmDocumentToDemographicDao);
        assertNoFallbackReadersWereCalled();
    }

    private <T> PageServletFixture with(Class<T> controller) {
        return PageServletFixture.with(mockSecurityInfoManager, controller, () -> newController(controller));
    }

    private static Class<?> controllerOf(String address) {
        return address.startsWith("/choose") ? AttachmentPickerController.class
                : address.equals("/previewEForm") ? EFormPreviewController.class : AttachmentPreviewController.class;
    }

    /** Calls the handler with this name, whichever of the four controllers has it. */
    private String call(String handler) throws Exception {
        Object controller = switch (handler) {
            case "chooseForConsultation", "chooseForEForm", "chooseForTickler" ->
                    newController(AttachmentPickerController.class);
            case "preview" -> newController(EFormPreviewController.class);
            case "show" -> newController(PreparedPdfController.class);
            default -> newController(AttachmentPreviewController.class);
        };
        return PageRequests.call(controller, handler, request, response);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"chooseForConsultation", "chooseForEForm", "chooseForTickler"})
    void shouldFilterHrmVersions_whenLoadingAttachmentPicker(String handler) throws Exception {
        request.setParameter("demographicNo", "123");
        observeFallbackReadersWithoutTouchingDatabase();
        var report = new java.util.HashMap<String, Object>();
        report.put("id", 42);
        report.put("duplicateLabIds", "40,41");
        var reports = new ArrayList<java.util.HashMap<String, ? extends Object>>(List.of(report));
        hrmUtilMock.when(() -> HRMUtil.listHRMDocuments(mockLoggedInInfo, "report_date", false, "123", true))
                .thenReturn(reports);

        assertThat(call(handler)).isEqualTo(PICKER);
        assertThat(request.getAttribute("allHRMDocuments")).isEqualTo(reports);
        hrmUtilMock.verify(() -> HRMUtil.listHRMDocuments(mockLoggedInInfo, "report_date", false, "123", true));
        hrmUtilMock.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("should allow consult document fetch when write is denied but read is granted")
    void shouldAllowFetchConsultDocuments_whenConsultWriteDeniedButReadGranted() throws Exception {
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.READ, "123")).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.WRITE, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_hrm", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_form", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform", SecurityInfoManager.READ, "123")).thenReturn(false);

        eDocUtilMock = mockStatic(EDocUtil.class);
        eFormUtilMock = mockStatic(EFormUtil.class);
        hrmUtilMock = mockStatic(HRMUtil.class);

        String result = call("chooseForConsultation");

        assertThat(result).isEqualTo(PICKER);
        assertThat(request.getAttribute("attachmentSecurityObject")).isEqualTo("_con");
        assertThat(request.getAttribute("canManageAttachments")).isEqualTo(false);
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.READ, "123");
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.WRITE, "123");
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.READ, null);
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, null);
        eDocUtilMock.verifyNoInteractions();
        eFormUtilMock.verifyNoInteractions();
        hrmUtilMock.verifyNoInteractions();
        verify(mockDocumentAttachmentManager, never()).getAllLabsSortedByVersions(any(LoggedInInfo.class), any(String.class));
        verify(mockFormsManager, never()).getEncounterFormsbyDemographicNumber(any(LoggedInInfo.class), any(Integer.class), anyBoolean(), anyBoolean());
    }

    @Test
    @DisplayName("should throw security exception when demographic consult read privilege is denied")
    void shouldThrowSecurityException_whenDemographicConsultReadPrivilegeDenied() throws Exception {
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.READ, "123")).thenReturn(false);

        eDocUtilMock = mockStatic(EDocUtil.class);
        eFormUtilMock = mockStatic(EFormUtil.class);
        hrmUtilMock = mockStatic(HRMUtil.class);

        assertThatThrownBy(() -> call("chooseForConsultation"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_con");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.READ, "123");
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.READ, null);
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.WRITE, "123");
        eDocUtilMock.verifyNoInteractions();
        eFormUtilMock.verifyNoInteractions();
        hrmUtilMock.verifyNoInteractions();
        verify(mockDocumentAttachmentManager, never()).getAllLabsSortedByVersions(any(LoggedInInfo.class), any(String.class));
        verify(mockFormsManager, never()).getEncounterFormsbyDemographicNumber(any(LoggedInInfo.class), any(Integer.class), anyBoolean(), anyBoolean());
    }

    @Test
    @DisplayName("should gate the tickler picker on tickler read and enable selection on tickler write")
    void shouldGateTicklerPicker_onTicklerPrivileges() throws Exception {
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_tickler", SecurityInfoManager.READ, "123")).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_tickler", SecurityInfoManager.WRITE, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_hrm", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_form", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform", SecurityInfoManager.READ, "123")).thenReturn(false);

        eDocUtilMock = mockStatic(EDocUtil.class);
        eFormUtilMock = mockStatic(EFormUtil.class);
        hrmUtilMock = mockStatic(HRMUtil.class);

        String result = call("chooseForTickler");

        assertThat(result).isEqualTo(PICKER);
        assertThat(request.getAttribute("attachmentSecurityObject")).isEqualTo("_tickler");
        assertThat(request.getAttribute("canManageAttachments")).isEqualTo(false);
        assertThat(request.getAttribute("demographicNo")).isEqualTo("123");
        // The consultation object is never consulted: a tickler user without _con can use the picker.
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.READ, "123");
        // Per-type read gates still apply to every section of the picker.
        eDocUtilMock.verifyNoInteractions();
        eFormUtilMock.verifyNoInteractions();
        hrmUtilMock.verifyNoInteractions();
        verify(mockDocumentAttachmentManager, never()).getAllLabsSortedByVersions(any(LoggedInInfo.class), any(String.class));
        verify(mockFormsManager, never()).getEncounterFormsbyDemographicNumber(any(LoggedInInfo.class), any(Integer.class), anyBoolean(), anyBoolean());
    }

    @Test
    @DisplayName("should throw security exception when tickler read is denied for the picker")
    void shouldThrowSecurityException_whenTicklerReadDeniedForPicker() throws Exception {
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_tickler", SecurityInfoManager.READ, "123")).thenReturn(false);

        eDocUtilMock = mockStatic(EDocUtil.class);

        assertThatThrownBy(() -> call("chooseForTickler"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_tickler)");
        eDocUtilMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should hide protected metadata when consult access lacks read privileges")
    void shouldHideProtectedMetadata_whenConsultAccessLacksReadPrivileges() throws Exception {
        request.setParameter("demographicNo", "123");

        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.WRITE, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_hrm", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_form", SecurityInfoManager.READ, "123")).thenReturn(false);
        // The window for a consultation also gates eForms on _eform; deny it too so "lacks all access"
        // truly fetches nothing and verifyNoInteractions(EFormUtil) holds.
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform", SecurityInfoManager.READ, "123")).thenReturn(false);

        eDocUtilMock = mockStatic(EDocUtil.class);
        eFormUtilMock = mockStatic(EFormUtil.class);
        hrmUtilMock = mockStatic(HRMUtil.class);

        String result = call("chooseForConsultation");

        assertThat(result).isEqualTo(PICKER);
        assertThat(request.getAttribute("attachmentSecurityObject")).isEqualTo("_con");
        assertThat(request.getAttribute("canManageAttachments")).isEqualTo(false);
        assertThat(request.getAttribute("allDocuments")).isEqualTo(List.of());
        assertThat(request.getAttribute("allHRMDocuments")).isEqualTo(List.of());
        assertThat(request.getAttribute("allLabsSortedByVersions")).isEqualTo(List.of());
        assertThat(request.getAttribute("allForms")).isEqualTo(List.of());
        assertThat(request.getAttribute("allEForms")).isEqualTo(List.of());

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.READ, "123");
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, null);
        eDocUtilMock.verifyNoInteractions();
        eFormUtilMock.verifyNoInteractions();
        hrmUtilMock.verifyNoInteractions();
        verify(mockDocumentAttachmentManager, never()).getAllLabsSortedByVersions(any(LoggedInInfo.class), any(String.class));
        verify(mockFormsManager, never()).getEncounterFormsbyDemographicNumber(any(LoggedInInfo.class), any(Integer.class), anyBoolean(), anyBoolean());
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.WRITE, "123");
    }

    @Test
    @DisplayName("should populate edoc list when edoc read privilege is granted")
    void shouldPopulateEdocList_whenEdocReadPrivilegeIsGranted() throws Exception {
        request.setParameter("demographicNo", "123");

        List<EDoc> expectedDocuments = List.of(mockEDoc);
        when(mockEDoc.getDocId()).thenReturn("42");
        when(mockStoredDocumentDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document(42));

        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_hrm", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", SecurityInfoManager.READ, "123")).thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_form", SecurityInfoManager.READ, "123")).thenReturn(false);

        eDocUtilMock = mockStatic(EDocUtil.class);
        eFormUtilMock = mockStatic(EFormUtil.class);
        hrmUtilMock = mockStatic(HRMUtil.class);
        eDocUtilMock.when(() -> EDocUtil.listDocs(mockLoggedInInfo, "demographic", "123", null, EDocUtil.PRIVATE, EDocUtil.EDocSort.OBSERVATIONDATE))
                .thenReturn(new ArrayList<>(expectedDocuments));

        String result = call("chooseForConsultation");

        assertThat(result).isEqualTo(PICKER);
        assertThat(request.getAttribute("allDocuments")).isEqualTo(expectedDocuments);
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, "123");
        verify(mockSecurityInfoManager, org.mockito.Mockito.atLeastOnce()).hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, null);
        eDocUtilMock.verify(() -> EDocUtil.listDocs(mockLoggedInInfo, "demographic", "123", null, EDocUtil.PRIVATE, EDocUtil.EDocSort.OBSERVATIONDATE));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldGateStoredLabNumbers_whenEformHasNoAvailableLabResults(boolean canReadLabs) throws Exception {
        observeFallbackReadersWithoutTouchingDatabase();

        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", SecurityInfoManager.READ, "123"))
                .thenReturn(canReadLabs);

        assertThat(call("chooseForEForm")).isEqualTo(PICKER);
        assertThat(request.getAttribute("canReadLabs")).isEqualTo(canReadLabs);
        assertThat((java.util.Collection<?>) request.getAttribute("allLabsSortedByVersions")).isEmpty();
        verify(mockDocumentAttachmentManager, org.mockito.Mockito.times(canReadLabs ? 1 : 0))
                .getAllLabsSortedByVersions(mockLoggedInInfo, "123");
    }

    @Test
    @DisplayName("should throw security exception when demographic eForm read privilege is denied")
    void shouldThrowSecurityException_whenDemographicEformReadPrivilegeDenied() throws Exception {
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform", SecurityInfoManager.READ, "123")).thenReturn(false);

        eDocUtilMock = mockStatic(EDocUtil.class);
        eFormUtilMock = mockStatic(EFormUtil.class);
        hrmUtilMock = mockStatic(HRMUtil.class);

        assertThatThrownBy(() -> call("chooseForEForm"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eform");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_eform", SecurityInfoManager.READ, "123");
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, null);
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_con", SecurityInfoManager.WRITE, null);
        eDocUtilMock.verifyNoInteractions();
        eFormUtilMock.verifyNoInteractions();
        hrmUtilMock.verifyNoInteractions();
        verify(mockDocumentAttachmentManager, never()).getAllEFormsExpectFdid(any(LoggedInInfo.class), any(), any());
    }

    /** The message of a failed rendering can hold patient data, such as the description that staff typed. */
    @Test
    void shouldLogWhereTheRenderingFailed_withoutTheTextOfTheFailure() throws Exception {
        request.setParameter("hrmId", "4711");
        request.setParameter("demographicNo", "123");
        HRMDocumentToDemographic filed = new HRMDocumentToDemographic();
        filed.setDemographicNo(123);
        when(mockHrmDocumentToDemographicDao.findByHrmDocumentId(4711)).thenReturn(List.of(filed));
        when(mockDocumentAttachmentManager.renderDocument(mockLoggedInInfo, DocumentType.HRM, 4711)).thenThrow(
                new PDFGenerationException("FAKE Jane", new IllegalStateException("FAKE diagnosis")));

        try (LogCapture log = LogCapture.forLogger(AttachmentPreviewController.class)) {
            call("previewHospitalReport");

            assertThat(log.messages()).singleElement().asString().doesNotContain("FAKE")
                    .contains("4711", "PDFGenerationException", "IllegalStateException", getClass().getName());
            assertThat(log.events()).extracting(LogEvent::getThrown).containsOnlyNulls();
        }
    }

    @Test
    void shouldKeepTheMessageForTheAdministrator_whenAnEformCannotBeRendered() throws Exception {
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, (EFormRenderApproval) null)).thenThrow(
                new PDFGenerationException("The configured browser is missing", new IllegalStateException("FAKE Jane")));

        try (LogCapture log = LogCapture.forLogger(EFormPreviewController.class)) {
            call("preview");

            assertThat(log.messages()).singleElement().asString()
                    .contains("The configured browser is missing", "IllegalStateException").doesNotContain("FAKE");
            assertThat(log.events()).extracting(LogEvent::getThrown).containsOnlyNulls();
        }
    }

    @Test
    @DisplayName("should deny eDoc preview before document lookup when read is missing")
    void shouldDenyEdocPreview_beforeDocumentLookupWhenReadMissing() throws Exception {
        request.setParameter("eDocId", "42");
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, "123"))
                .thenReturn(false);
        eDocUtilMock = mockStatic(EDocUtil.class);

        assertThatThrownBy(() -> call("previewDocument"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_edoc)");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, "123");
        eDocUtilMock.verifyNoInteractions();
        verify(mockDocumentAttachmentManager, never()).renderDocument(eq(mockLoggedInInfo), eq(DocumentType.DOC), any());
    }

    @Test
    @DisplayName("should deny eForm preview before eForm lookup when read is missing")
    void shouldDenyEformPreview_beforeEformLookupWhenReadMissing() throws Exception {
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform", SecurityInfoManager.READ, "123"))
                .thenReturn(false);

        assertThatThrownBy(() -> call("preview"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_eform)");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_eform", SecurityInfoManager.READ, "123");
        verify(mockEFormDataDao, never()).find(42);
        verify(mockDocumentAttachmentManager, never()).renderEform(eq(mockLoggedInInfo), any(), any());
    }

    @Test
    @DisplayName("should deny HRM preview before HRM lookup when read is missing")
    void shouldDenyHrmPreview_beforeHrmLookupWhenReadMissing() throws Exception {
        request.setParameter("hrmId", "43");
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_hrm", SecurityInfoManager.READ, "123"))
                .thenReturn(false);

        assertThatThrownBy(() -> call("previewHospitalReport"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_hrm)");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_hrm", SecurityInfoManager.READ, "123");
        verify(mockHrmDocumentToDemographicDao, never()).findByHrmDocumentId(43);
        verify(mockDocumentAttachmentManager, never()).renderDocument(eq(mockLoggedInInfo), eq(DocumentType.HRM), any());
    }

    @Test
    @DisplayName("should deny lab preview before lab lookup when read is missing")
    void shouldDenyLabPreview_beforeLabLookupWhenReadMissing() throws Exception {
        request.setParameter("segmentId", "44");
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_lab", SecurityInfoManager.READ, "123"))
                .thenReturn(false);

        assertThatThrownBy(() -> call("previewLabReport"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_lab)");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_lab", SecurityInfoManager.READ, "123");
        verifyNoInteractions(mockPatientLabRoutingDao);
        verify(mockDocumentAttachmentManager, never()).renderDocument(eq(mockLoggedInInfo), eq(DocumentType.LAB), any());
    }

    @Test
    @DisplayName("should return error json when render eform pdf generation fails")
    void shouldReturnErrorJson_whenRenderEformPdfGenerationFails() throws Exception {
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));

        // No approval token is present, so the manager receives no incomplete-render capability.
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, (EFormRenderApproval) null))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("render failed"));

        call("preview");

        assertThat(response.getContentAsString())
                .isEqualTo("{\"errorCode\":\"eform_render_failed\","
                        + "\"errorMessage\":\"Failed to render eForm PDF.\"}");
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_eform", SecurityInfoManager.READ, "123");
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_eform", SecurityInfoManager.READ, null);
    }

    @Test
    void shouldExplainClippedTextWithoutOfferingApproval_whenPreviewCannotFit() throws Exception {
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, (EFormRenderApproval) null))
                .thenThrow(new EformTextOverflowException());

        call("preview");
        assertThat(response.getContentAsString())
                .contains("eform_text_overflow", "cut off in print")
                .doesNotContain("renderApproval", "retryable");
    }

    @Test
    @DisplayName("should return the eForm render error in French when the browser prefers French (#6162)")
    void shouldReturnFrenchErrorJson_whenTheBrowserPrefersFrench() throws Exception {
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        request.addHeader("Accept-Language", "fr-CA,fr;q=0.9");
        request.setPreferredLocales(java.util.List.of(java.util.Locale.CANADA_FRENCH, java.util.Locale.FRENCH));
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, (EFormRenderApproval) null))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("render failed"));

        call("preview");

        assertThat(response.getContentAsString())
                .isEqualTo("{\"errorCode\":\"eform_render_failed\","
                        + "\"errorMessage\":\"Le rendu du PDF de l\u2019eForm a \u00e9chou\u00e9.\"}");
    }

    @Test
    @DisplayName("should disclose every incomplete eForm issue before issuing approval")
    void shouldDiscloseEveryIncompleteEformIssue_beforeIssuingApproval() throws Exception {
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));
        EFormRenderCompletenessReport report =
                new EFormRenderCompletenessReport(2, 3, 0, 0, true, true, false, false);
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, (EFormRenderApproval) null))
                .thenThrow(new EformContentUnavailableException("incomplete", 42, report));
        when(mockEFormRenderApprovalService.issue(
                request, mockLoggedInInfo, 42, "123",
                EFormRenderApprovalService.Operation.PREVIEW, report, null, 42))
                .thenReturn("approval-token");

        call("preview");

        assertThat(response.getContentAsString())
                .contains("\"missingContent\":true")
                .contains("\"renderApproval\":\"approval-token\"")
                .contains("\"failedContentResources\":2")
                .contains("\"excludedContentElements\":3")
                .contains("\"signatureMissing\":true")
                .contains("\"timerCompatibilityFailure\":true")
                .doesNotContain("\"errorMessage\":\"incomplete\"");
    }

    @Test
    void capacityResponseIsTypedRetryable503WithoutExposingRendererDetails() throws Exception {
        prepareCapacityRequest();
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, null))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("private renderer details", true));
        call("preview");
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Retry-After")).isEqualTo("2");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(json.path("errorCode").asText()).isEqualTo("eform_render_busy");
        assertThat(json.path("retryable").asBoolean()).isTrue();
        assertThat(json.path("retryAfterSeconds").asInt()).isEqualTo(2);
        assertThat(json.path("renderApproval").isNull()).isTrue();
        assertThat(response.getContentAsString()).doesNotContain("private renderer details", "base64Data");
    }

    @Test
    void capacityResponseRotatesConsumedApprovalForSameScope() throws Exception {
        prepareCapacityRequest();
        request.setParameter("renderApproval", "spent");
        EFormRenderApproval consumed = org.mockito.Mockito.mock(EFormRenderApproval.class);
        when(mockEFormRenderApprovalService.consume(request, mockLoggedInInfo, 42, "123",
                EFormRenderApprovalService.Operation.PREVIEW, "spent")).thenReturn(consumed);
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, consumed))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("busy", true));
        when(mockEFormRenderApprovalService.reissueAfterCapacity(request, mockLoggedInInfo, 42, "123",
                EFormRenderApprovalService.Operation.PREVIEW, consumed)).thenReturn("replacement");
        call("preview");
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("\"renderApproval\":\"replacement\"").doesNotContain("spent");
        verify(mockEFormRenderApprovalService).reissueAfterCapacity(request, mockLoggedInInfo, 42, "123",
                EFormRenderApprovalService.Operation.PREVIEW, consumed);
    }

    @Test
    void capacityResponseDropsConsentThatExpiredWhileAwaitingAdmission() throws Exception {
        prepareCapacityRequest();
        request.setParameter("renderApproval", "spent");
        EFormRenderApproval consumed = org.mockito.Mockito.mock(EFormRenderApproval.class);
        when(mockEFormRenderApprovalService.consume(request, mockLoggedInInfo, 42, "123",
                EFormRenderApprovalService.Operation.PREVIEW, "spent")).thenReturn(consumed);
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, consumed))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("busy", true));
        call("preview");
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("\"renderApproval\":null").doesNotContain("spent");
    }

    @Test
    void permanentFailureDoesNotReissueConsumedConsentOrInviteRetry() throws Exception {
        prepareCapacityRequest();
        request.setParameter("renderApproval", "spent");
        EFormRenderApproval consumed = org.mockito.Mockito.mock(EFormRenderApproval.class);
        when(mockEFormRenderApprovalService.consume(request, mockLoggedInInfo, 42, "123",
                EFormRenderApprovalService.Operation.PREVIEW, "spent")).thenReturn(consumed);
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, consumed))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("bad PDF"));
        call("preview");
        assertThat(response.getContentAsString()).contains("eform_render_failed").doesNotContain("retryable", "renderApproval");
        verify(mockEFormRenderApprovalService, never()).reissueAfterCapacity(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any());
    }

    @Test
    void invalidConsentRemainsForbiddenWithoutRenderingOrRetry() throws Exception {
        prepareCapacityRequest();
        request.setParameter("renderApproval", "invalid");
        call("preview");
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("eform_approval_invalid").doesNotContain("retryable");
        verifyNoInteractions(mockDocumentAttachmentManager);
        verify(mockEFormRenderApprovalService, never()).reissueAfterCapacity(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any());
    }

    private void prepareCapacityRequest() {
        request.setMethod("POST");
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));
    }

    @Test
    @DisplayName("should deliver the eForm PDF and disclose a contained-interaction advisory")
    void shouldDeliverEformPdf_andDiscloseContainedInteractionAdvisory() throws Exception {
        // Suppressed dialogs are advisory because they remove no PDF content, but the client still
        // receives the count. Severe page-script errors are blocking and never reach this success
        // response without an exact approval.

        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));
        EFormRenderCompletenessReport advisoryOnly =
                new EFormRenderCompletenessReport(0, 0, 0, 1, false, false, false, false);
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, (EFormRenderApproval) null))
                .thenReturn(new EformDataManager.EformPdfRender(
                        java.nio.file.Path.of("eform-browser-render-1.pdf"), advisoryOnly));
        when(mockDocumentAttachmentManager.convertPDFToBase64(any())).thenReturn("QUJD");

        call("preview");

        assertThat(response.getContentAsString())
                .contains("\"base64Data\":\"QUJD\"")
                .contains("\"advisoryIssues\":1")
                .doesNotContain("missingContent");
    }

    @Test
    @DisplayName("should omit the advisory field when the eForm rendered cleanly")
    void shouldOmitAdvisoryField_whenEformRenderedCleanly() throws Exception {
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, (EFormRenderApproval) null))
                .thenReturn(new EformDataManager.EformPdfRender(
                        java.nio.file.Path.of("eform-browser-render-1.pdf"),
                        EFormRenderCompletenessReport.complete()));
        when(mockDocumentAttachmentManager.convertPDFToBase64(any())).thenReturn("QUJD");

        call("preview");

        assertThat(response.getContentAsString())
                .contains("\"base64Data\":\"QUJD\"")
                .doesNotContain("advisoryIssues");
    }

    @Test
    @DisplayName("should refuse a stored document preview when the renderer denies the read")
    void shouldReturnForbidden_whenStoredDocumentRenderingIsDenied() throws Exception {
        stubEDocDemographic(42, "123");
        when(mockStoredDocumentDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document(42));
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc",
                SecurityInfoManager.READ, "123")).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc",
                SecurityInfoManager.READ, null)).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_newCasemgmt.documents",
                SecurityInfoManager.READ, null)).thenReturn(false);

        DocumentManagerImpl documents = new DocumentManagerImpl();
        injectDependency(documents, "securityInfoManager", mockSecurityInfoManager);
        DocumentAttachmentManagerImpl attachments = new DocumentAttachmentManagerImpl();
        injectDependency(attachments, "documentManager", documents);
        try (PageServletFixture pages = PageServletFixture.with(mockSecurityInfoManager, AttachmentPreviewController.class,
                () -> newController(AttachmentPreviewController.class, attachments))) {
            MockHttpServletRequest preview = pages.signedIn("POST", "/previewStoredDocument");

            preview.setParameter("eDocId", "42");
            preview.setParameter("demographicNo", "123");

            MockHttpServletResponse result = pages.send(preview);

            verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_newCasemgmt.documents",
                    SecurityInfoManager.READ, null);
            assertThat(result.getStatus()).isEqualTo(403);
            assertThat(result.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        }
    }

    @Test
    @DisplayName("should return error json when render edoc pdf generation fails")
    void shouldReturnErrorJson_whenRenderEdocPdfGenerationFails() throws Exception {
        request.setParameter("eDocId", "42");
        request.setParameter("demographicNo", "123");
        stubEDocDemographic(42, "123");
        when(mockStoredDocumentDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document(42));

        when(mockDocumentAttachmentManager.renderDocument(mockLoggedInInfo, DocumentType.DOC, 42))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("edoc failed"));

        call("previewDocument");

        assertThat(response.getContentAsString())
                .contains("errorMessage")
                .contains("Failed to render document PDF.")
                .doesNotContain("edoc failed");
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, "123");
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should return error json when render hrm pdf generation fails")
    void shouldReturnErrorJson_whenRenderHrmPdfGenerationFails() throws Exception {
        request.setParameter("hrmId", "43");
        request.setParameter("demographicNo", "123");
        when(mockHrmDocumentToDemographicDao.findByHrmDocumentId(43)).thenReturn(List.of(hrmDemographic(43, 123)));

        when(mockDocumentAttachmentManager.renderDocument(mockLoggedInInfo, DocumentType.HRM, 43))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("hrm failed"));

        call("previewHospitalReport");

        assertThat(response.getContentAsString())
                .contains("errorMessage")
                .contains("Failed to render HRM PDF.")
                .doesNotContain("hrm failed");
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_hrm", SecurityInfoManager.READ, "123");
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_hrm", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should return error json when render lab pdf generation fails")
    void shouldReturnErrorJson_whenRenderLabPdfGenerationFails() throws Exception {
        request.setParameter("segmentId", "44");
        request.setParameter("demographicNo", "123");
        when(mockPatientLabRoutingDao.findByLabNoAndLabType(44, "HL7")).thenReturn(List.of(new PatientLabRouting(44, "HL7", 123)));

        when(mockDocumentAttachmentManager.renderDocument(mockLoggedInInfo, DocumentType.LAB, 44))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("lab failed"));

        call("previewLabReport");

        assertThat(response.getContentAsString())
                .contains("errorMessage")
                .contains("Failed to render lab PDF.")
                .doesNotContain("lab failed");
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_lab", SecurityInfoManager.READ, "123");
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_lab", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should return error json when render form pdf generation fails")
    void shouldReturnErrorJson_whenRenderFormPdfGenerationFails() throws Exception {
        request.setParameter("formId", "45");
        request.setParameter("formName", "Annual");
        request.setParameter("demographicNo", "123");
        when(mockFormsManager.getEncounterFormsbyDemographicNumber(mockLoggedInInfo, 123, true, true))
                .thenReturn(List.of(new EctFormData.PatientForm("formAnnual", "Annual", 45, 123)));

        when(mockDocumentAttachmentManager.renderDocument(request, response, DocumentType.FORM))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("form failed"));

        call("previewEncounterForm");

        assertThat(response.getContentAsString())
                .contains("errorMessage")
                .contains("Failed to render form PDF.")
                .doesNotContain("form failed");
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(mockSecurityInfoManager, never()).hasPrivilege(mockLoggedInInfo, "_form", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("should deny render edoc pdf when document demographic does not match request")
    void shouldDenyRenderEdocPdf_whenDocumentDemographicDoesNotMatchRequest() throws Exception {
        request.setParameter("eDocId", "42");
        request.setParameter("demographicNo", "123");
        stubEDocDemographic(42, "456");

        assertThatThrownBy(() -> call("previewDocument"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("document does not match demographic");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_edoc", SecurityInfoManager.READ, "123");
        verify(mockDocumentAttachmentManager, never()).renderDocument(eq(mockLoggedInInfo), eq(DocumentType.DOC), any());
    }

    @Test
    @DisplayName("should deny render eform pdf when eForm demographic does not match request")
    void shouldDenyRenderEformPdf_whenEformDemographicDoesNotMatchRequest() throws Exception {
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(456));

        assertThatThrownBy(() -> call("preview"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("eForm does not match demographic");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_eform", SecurityInfoManager.READ, "123");
        verify(mockDocumentAttachmentManager, never()).renderEform(eq(mockLoggedInInfo), any(), any());
    }

    @Test
    @DisplayName("should deny render hrm pdf when HRM demographic does not match request")
    void shouldDenyRenderHrmPdf_whenHrmDemographicDoesNotMatchRequest() throws Exception {
        request.setParameter("hrmId", "43");
        request.setParameter("demographicNo", "123");
        when(mockHrmDocumentToDemographicDao.findByHrmDocumentId(43)).thenReturn(List.of(hrmDemographic(43, 456)));

        assertThatThrownBy(() -> call("previewHospitalReport"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("HRM document does not match demographic");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_hrm", SecurityInfoManager.READ, "123");
        verify(mockDocumentAttachmentManager, never()).renderDocument(eq(mockLoggedInInfo), eq(DocumentType.HRM), any());
    }

    @Test
    @DisplayName("should deny render lab pdf when lab demographic does not match request")
    void shouldDenyRenderLabPdf_whenLabDemographicDoesNotMatchRequest() throws Exception {
        request.setParameter("segmentId", "44");
        request.setParameter("demographicNo", "123");
        when(mockPatientLabRoutingDao.findByLabNoAndLabType(44, "HL7")).thenReturn(List.of(new PatientLabRouting(44, "HL7", 456)));

        assertThatThrownBy(() -> call("previewLabReport"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("lab does not match demographic");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_lab", SecurityInfoManager.READ, "123");
        verify(mockDocumentAttachmentManager, never()).renderDocument(eq(mockLoggedInInfo), eq(DocumentType.LAB), any());
    }

    @Test
    @DisplayName("should reject other lab sources before the HL7 PDF renderer")
    void shouldRejectPreview_whenLabSourceIsNotHl7() throws Exception {
        request.setParameter("segmentId", "44");
        request.setParameter("demographicNo", "123");
        request.setParameter("labType", "MDS");

        call("previewLabReport");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("lab_source_unsupported");
        verifyNoInteractions(mockPatientLabRoutingDao, mockDocumentAttachmentManager);
    }

    @Test
    @DisplayName("should not authorize an HL7 preview through a colliding MDS route")
    void shouldRejectHl7Preview_withoutOwnPatientRoute() throws Exception {
        request.setParameter("segmentId", "44");
        request.setParameter("demographicNo", "123");
        request.setParameter("labType", "HL7");
        when(mockPatientLabRoutingDao.findByLabNoAndLabType(44, "HL7")).thenReturn(List.of());

        assertThatThrownBy(() -> call("previewLabReport")).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockDocumentAttachmentManager);
    }

    @Test
    @DisplayName("should deny render form pdf when form is not in demographic forms")
    void shouldDenyRenderFormPdf_whenFormDoesNotMatchDemographic() throws Exception {
        request.setParameter("formId", "45");
        request.setParameter("formName", "Annual");
        request.setParameter("demographicNo", "123");
        when(mockFormsManager.getEncounterFormsbyDemographicNumber(mockLoggedInInfo, 123, true, true))
                .thenReturn(List.of(new EctFormData.PatientForm("formAnnual", "Annual", 45, 456)));

        assertThatThrownBy(() -> call("previewEncounterForm"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("form does not match demographic");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_form", SecurityInfoManager.READ, "123");
        verify(mockDocumentAttachmentManager, never()).renderDocument(request, response, DocumentType.FORM);
    }

    @Test
    @DisplayName("should serve pdf bytes only when a preview capability resolves the exact file")
    void shouldServePdfBytes_whenPreviewCapabilityResolves() throws Exception {
        java.nio.file.Path tempRoot =
                java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "carlos-eform-browser-pdf-temp");
        java.nio.file.Files.createDirectories(tempRoot);
        java.nio.file.Path pdf = java.nio.file.Files.createTempFile(tempRoot, "eform-browser-render-", ".pdf");
        try {
            byte[] pdfBytes = "%PDF-1.4 unit-test".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
            java.nio.file.Files.write(pdf, pdfBytes);

            request.setParameter("previewToken", "opaque-token");
            when(mockPdfPreviewCapabilityService.resolve(request, mockLoggedInInfo, "opaque-token"))
                    .thenReturn(pdf.toRealPath());

            call("show");

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(response.getContentAsByteArray())
                    .startsWith("%PDF".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        } finally {
            java.nio.file.Files.deleteIfExists(pdf);
        }
    }

    @Test
    @DisplayName("should reject a raw server path even when it names an application temp file")
    void shouldRejectRawPath_withoutPreviewCapability() throws Exception {
        request.setParameter("pdfPath",
                java.nio.file.Path.of(System.getProperty("java.io.tmpdir"),
                        "carlos-eform-browser-pdf-temp", "eform-browser-render-existing.pdf").toString());

        call("show");

        assertThat(response.getStatus()).isEqualTo(403);
        verify(mockPdfPreviewCapabilityService).resolve(request, mockLoggedInInfo, null);
    }

    private void stubEDocDemographic(Integer eDocId, String demographicNo) {
        eDocUtilMock = mockStatic(EDocUtil.class);
        eDocUtilMock.when(() -> EDocUtil.getEDocFromDocId(String.valueOf(eDocId))).thenReturn(mockEDoc);
        lenient().when(mockEDoc.getModule()).thenReturn("demographic");
        lenient().when(mockEDoc.getModuleId()).thenReturn(demographicNo);
    }

    private HRMDocumentToDemographic hrmDemographic(Integer hrmId, Integer demographicNo) {
        HRMDocumentToDemographic hrmDocumentToDemographic = new HRMDocumentToDemographic();
        hrmDocumentToDemographic.setHrmDocumentId(hrmId);
        hrmDocumentToDemographic.setDemographicNo(demographicNo);
        return hrmDocumentToDemographic;
    }

    private EFormData eFormData(Integer demographicNo) {
        EFormData eFormData = new EFormData();
        eFormData.setDemographicId(demographicNo);
        return eFormData;
    }


    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"chooseForConsultation", "chooseForEForm", "chooseForTickler"})
    void attachmentPickersRefuseLockedPatientsBeforeListReads(String handler) throws Exception {
        observeFallbackReadersWithoutTouchingDatabase();

        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(false);
        assertThatThrownBy(() -> call(handler)).isInstanceOf(SecurityException.class);
        assertThat(request.getAttribute("allDocuments")).isNull();
        assertThat(request.getAttribute("allEForms")).isNull();
        assertThat(request.getAttribute("demographicNo")).isNull();
        verifyNoInteractions(mockDocumentAttachmentManager, mockFormsManager);
    }


    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"chooseForConsultation,0,_con", "chooseForConsultation,,_con",
            "chooseForEForm,0,_eform", "chooseForEForm,-1,_eform", "chooseForEForm,,_eform"})
    void nonpatientNativePickersRemainEmptyAndReadOnlyWithoutDataReads(String handler, String patient, String container) throws Exception {
        observeFallbackReadersWithoutTouchingDatabase();

        if (patient != null) request.setParameter("demographicNo", patient);
        assertThat(call(handler)).isEqualTo(PICKER);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("canManageAttachments")).isEqualTo(false);
        assertThat(request.getAttribute("canReadLabs")).isEqualTo(false);
        for (String list : new String[]{"allDocuments", "allHRMDocuments", "allLabsSortedByVersions", "allForms", "allEForms"}) {
            assertThat((java.util.Collection<?>) request.getAttribute(list)).isEmpty();
        }
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, container, SecurityInfoManager.READ, null);
        verify(mockSecurityInfoManager, never()).isAllowedAccessToPatientRecord(any(), anyInt());
        verifyNoInteractions(mockDocumentAttachmentManager, mockFormsManager);
        assertNoFallbackReadersWereCalled();
    }

    @Test
    void emptyNativePickerStillRequiresItsContainerDomain() throws Exception {
        observeFallbackReadersWithoutTouchingDatabase();
        request.setParameter("demographicNo", "-1");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform", "r", null)).thenReturn(false);
        assertThatThrownBy(() -> call("chooseForEForm")).isInstanceOf(SecurityException.class);
        assertThat(request.getAttribute("allDocuments")).isNull();
        verifyNoInteractions(mockDocumentAttachmentManager, mockFormsManager);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"not-a-number,0", "17,17"})
    void positivePatientKeepsSavedAndNewEformExclusionSemantics(String requestedFdid, int expectedFdid) throws Exception {
        request.setParameter("demographicNo", "123"); request.setParameter("fdid", requestedFdid);
        eDocUtilMock = mockStatic(EDocUtil.class); hrmUtilMock = mockStatic(HRMUtil.class);
        when(mockDocumentAttachmentManager.getAllEFormsExpectFdid(mockLoggedInInfo, 123, expectedFdid))
                .thenReturn(List.of());
        assertThat(call("chooseForEForm")).isEqualTo(PICKER);
        assertThat(request.getAttribute("demographicNo")).isEqualTo("123");
        verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(mockLoggedInInfo, 123);
        verify(mockDocumentAttachmentManager).getAllEFormsExpectFdid(mockLoggedInInfo, 123, expectedFdid);
    }

    @Test
    void emptyPickerDoesNotBecomeAnonymousReadAccess() throws Exception {
        request.setParameter("demographicNo", "-1");
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);
        assertThatThrownBy(() -> call("chooseForEForm")).isInstanceOf(SecurityException.class);
        assertThat(request.getAttribute("allDocuments")).isNull();
        verifyNoInteractions(mockDocumentAttachmentManager, mockFormsManager);
    }

    private void observeFallbackReadersWithoutTouchingDatabase() {
        eDocUtilMock = mockStatic(EDocUtil.class);
        eFormUtilMock = mockStatic(EFormUtil.class);
        hrmUtilMock = mockStatic(HRMUtil.class);
    }

    private void assertNoFallbackReadersWereCalled() {
        eDocUtilMock.verifyNoInteractions(); eFormUtilMock.verifyNoInteractions(); hrmUtilMock.verifyNoInteractions();
    }

    private void prepareSharedPicker(String handler) {
        request.setParameter("demographicNo", "123");
        eDocUtilMock = mockStatic(EDocUtil.class); eFormUtilMock = mockStatic(EFormUtil.class);
        hrmUtilMock = mockStatic(HRMUtil.class);
        when(mockEDoc.getDocId()).thenReturn("42");
        lenient().when(mockStoredDocumentDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document(42));
        eDocUtilMock.when(() -> EDocUtil.listDocs(mockLoggedInInfo, "demographic", "123", null,
                EDocUtil.PRIVATE, EDocUtil.EDocSort.OBSERVATIONDATE)).thenReturn(new ArrayList<>(List.of(mockEDoc)));
        java.util.List<io.github.carlos_emr.carlos.commn.model.CtlDocument> owners = new ArrayList<>();
        for (int patient : new int[]{123,456}) {
            var owner = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
            owner.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", patient, 42));
            owners.add(owner);
        }
        when(mockStoredDocumentLinks.findByDocumentNoAndModule(42, "demographic")).thenReturn(owners);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"chooseForConsultation","chooseForEForm","chooseForTickler"})
    void openPickerCannotExposeDocumentWithAnotherLockedStoredOwner(String handler) throws Exception {
        prepareSharedPicker(handler);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 456)).thenReturn(false);
        assertThat(call(handler)).isEqualTo(PICKER);
        assertThat((java.util.Collection<?>) request.getAttribute("allDocuments")).isEmpty();
        verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(mockLoggedInInfo, 456);
        assertThat(request.getAttribute("attachmentSecurityObject")).isNotNull();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"chooseForConsultation","chooseForEForm","chooseForTickler"})
    void sharedDocumentsRemainVisibleWhenEveryActualOwnerAllowsRead(String handler) throws Exception {
        prepareSharedPicker(handler);
        assertThat(call(handler)).isEqualTo(PICKER);
        assertThat(request.getAttribute("allDocuments")).isEqualTo(List.of(mockEDoc));
        verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(mockLoggedInInfo, 456);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"chooseForConsultation","chooseForEForm","chooseForTickler"})
    void pickerCannotUsePatientSpecificGrantToBypassMissingGlobalDocumentDomain(String handler) throws Exception {
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", "r", null)).thenReturn(false);
        observeFallbackReadersWithoutTouchingDatabase();
        assertThat(call(handler)).isEqualTo(PICKER);
        assertThat((java.util.Collection<?>) request.getAttribute("allDocuments")).isEmpty();
        eDocUtilMock.verifyNoInteractions();
        verifyNoInteractions(mockStoredDocumentDao,mockStoredDocumentLinks);
    }

    private void prepareDirectPreview(String handler, boolean shared) {
        request.setParameter("demographicNo", "123");
        java.nio.file.Path expectedPath = java.nio.file.Path.of("authorized-direct-preview.pdf");
        try {
            lenient().when(mockDocumentAttachmentManager.renderDocument(eq(mockLoggedInInfo),any(DocumentType.class),eq(42))).thenReturn(expectedPath);
            lenient().when(mockDocumentAttachmentManager.renderDocument(request,response,DocumentType.FORM)).thenReturn(expectedPath);
            lenient().when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo,42,(EFormRenderApproval)null))
                    .thenReturn(new EformDataManager.EformPdfRender(expectedPath,EFormRenderCompletenessReport.complete()));
            lenient().when(mockDocumentAttachmentManager.convertPDFToBase64(expectedPath)).thenReturn("QUJD");
        } catch (io.github.carlos_emr.carlos.utility.PDFGenerationException impossible) { throw new AssertionError(impossible); }
        switch (handler) {
            case "previewDocument" -> {
                request.setParameter("eDocId", "42"); stubEDocDemographic(42, "123");
                lenient().when(mockStoredDocumentDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document(42));
                var first = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
                first.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 123, 42));
                var second = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
                second.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 456, 42));
                lenient().when(mockStoredDocumentLinks.findByDocumentNoAndModule(42, "demographic"))
                        .thenReturn(shared ? List.of(first, second) : List.of(first));
            }
            case "preview" -> {
                request.setParameter("eFormId", "42");
                lenient().when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));
            }
            case "previewHospitalReport" -> {
                request.setParameter("hrmId", "42");
                when(mockHrmDocumentToDemographicDao.findByHrmDocumentId(42))
                        .thenReturn(shared ? List.of(hrmDemographic(42,123),hrmDemographic(42,456)) : List.of(hrmDemographic(42,123)));
            }
            case "previewLabReport" -> {
                request.setParameter("segmentId", "42"); request.setParameter("labType", "HL7");
                lenient().when(mockPatientLabRoutingDao.findByLabNoAndLabType(42, "HL7"))
                        .thenReturn(shared ? List.of(new PatientLabRouting(42,"HL7",123),new PatientLabRouting(42,"HL7",456))
                                : List.of(new PatientLabRouting(42,"HL7",123)));
            }
            case "previewEncounterForm" -> {
                request.setParameter("formId", "42"); request.setParameter("formName", "Annual");
                lenient().when(mockFormsManager.getEncounterFormsbyDemographicNumber(mockLoggedInInfo,123,true,true))
                        .thenReturn(List.of(new EctFormData.PatientForm("formAnnual","Annual",42,123)));
            }
            default -> throw new IllegalArgumentException(handler);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"previewDocument","preview","previewHospitalReport","previewLabReport","previewEncounterForm"})
    void directPreviewRefusesActualLockedPatientBeforeApprovalOrRendering(String handler) throws Exception {
        prepareDirectPreview(handler,false);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo,123)).thenReturn(false);
        assertThatThrownBy(() -> call(handler)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockDocumentAttachmentManager,mockEFormRenderApprovalService);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"previewDocument","previewHospitalReport","previewLabReport"})
    void directSharedPreviewCannotNameOpenOwnerToBypassAnotherLockedOwner(String handler) throws Exception {
        prepareDirectPreview(handler,true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo,456)).thenReturn(false);
        assertThatThrownBy(() -> call(handler)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockDocumentAttachmentManager,mockEFormRenderApprovalService);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"previewDocument","previewHospitalReport","previewLabReport"})
    void directSharedPreviewRendersWhenEveryStoredOwnerIsAllowed(String handler) throws Exception {
        prepareDirectPreview(handler,true);
        DocumentType type = handler.equals("previewDocument") ? DocumentType.DOC : handler.equals("previewHospitalReport") ? DocumentType.HRM : DocumentType.LAB;
        java.nio.file.Path rendered = java.nio.file.Path.of("authorized-direct-preview.pdf");
        when(mockDocumentAttachmentManager.renderDocument(mockLoggedInInfo,type,42)).thenReturn(rendered);
        when(mockDocumentAttachmentManager.convertPDFToBase64(rendered)).thenReturn("QUJD");
        call(handler);
        assertThat(response.getContentAsString()).contains("\"base64Data\":\"QUJD\"");
        verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(mockLoggedInInfo,456);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"chooseForConsultation", "chooseForEForm", "chooseForTickler"})
    void shouldDegradeGracefully_whenFormHistoryIsUnavailableInAttachmentPickers(String handler) throws Exception {
        request.setParameter("demographicNo", "123");
        eDocUtilMock = mockStatic(EDocUtil.class);
        hrmUtilMock = mockStatic(HRMUtil.class);
        eDocUtilMock.when(() -> EDocUtil.listDocs(any(), eq("demographic"), eq("123"), any(), any(), any()))
                .thenReturn(new ArrayList<>());
        hrmUtilMock.when(() -> HRMUtil.listHRMDocuments(any(), any(), anyBoolean(), eq("123"), anyBoolean()))
                .thenReturn(new ArrayList<>());
        when(mockDocumentAttachmentManager.getAllLabsSortedByVersions(mockLoggedInInfo, "123")).thenReturn(List.of());
        if ("chooseForEForm".equals(handler)) {
            when(mockDocumentAttachmentManager.getAllEFormsExpectFdid(mockLoggedInInfo, 123, 0)).thenReturn(List.of());
        } else {
            eFormUtilMock = mockStatic(EFormUtil.class);
            eFormUtilMock.when(() -> EFormUtil.listPatientEformsCurrent(123, true)).thenReturn(new ArrayList<>());
        }
        var problem = io.github.carlos_emr.carlos.form.engine.status.HandlerProblem.of(
                io.github.carlos_emr.carlos.form.engine.status.HandlerState.INVALID, "rourke",
                "Encounter forms are temporarily unavailable.", "damaged");
        when(mockFormsManager.getEncounterFormsbyDemographicNumber(mockLoggedInInfo, 123, false, true))
                .thenThrow(new io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable(problem));

        assertThat(call(handler)).isEqualTo(PICKER);
        assertThat((java.util.Collection<?>) request.getAttribute("allForms")).isEmpty();
        assertThat(request.getAttribute("formsUnavailableWarning")).isEqualTo(problem.clinical());
        assertThat(request.getAttribute("allDocuments")).isNotNull();
        assertThat(request.getAttribute("allLabsSortedByVersions")).isNotNull();
    }

    @Test
    void shouldSurfaceWarningAndKeepHealthyForms_whenSingleFormHasProblem() throws Exception {
        request.setParameter("demographicNo", "123");
        eDocUtilMock = mockStatic(EDocUtil.class);
        hrmUtilMock = mockStatic(HRMUtil.class);
        eFormUtilMock = mockStatic(EFormUtil.class);
        eDocUtilMock.when(() -> EDocUtil.listDocs(any(), eq("demographic"), eq("123"), any(), any(), any()))
                .thenReturn(new ArrayList<>());
        hrmUtilMock.when(() -> HRMUtil.listHRMDocuments(any(), any(), anyBoolean(), eq("123"), anyBoolean()))
                .thenReturn(new ArrayList<>());
        eFormUtilMock.when(() -> EFormUtil.listPatientEformsCurrent(123, true)).thenReturn(new ArrayList<>());
        when(mockDocumentAttachmentManager.getAllLabsSortedByVersions(mockLoggedInInfo, "123")).thenReturn(List.of());
        var healthy = new EctFormData.PatientForm("formAnnual", "Annual", 45, 123);
        var damaged = new EctFormData.PatientForm("formRourke2020", "Rourke", 46, 123);
        damaged.problem = "Rourke form package is unavailable.";
        when(mockFormsManager.getEncounterFormsbyDemographicNumber(mockLoggedInInfo, 123, false, true))
                .thenReturn(List.of(healthy, damaged));

        assertThat(call("chooseForConsultation")).isEqualTo(PICKER);
        assertThat(request.getAttribute("allForms")).isEqualTo(List.of(healthy));
        assertThat(request.getAttribute("formsUnavailableWarning")).isEqualTo("Rourke form package is unavailable.");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD", "post"})
    void shouldRejectNonPostEformPreview_whenRenderApprovalIsPresent(String method) throws Exception {
        request.setMethod(method);
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        request.setParameter("renderApproval", "one-use");

        call("preview");

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockEFormDataDao, mockEFormRenderApprovalService, mockDocumentAttachmentManager);
    }

    @Test
    void shouldAllowGetEformPreview_withoutRenderApproval() throws Exception {
        request.setMethod("GET");
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, (EFormRenderApproval) null))
                .thenReturn(new EformDataManager.EformPdfRender(
                        java.nio.file.Path.of("eform-browser-render-get.pdf"),
                        EFormRenderCompletenessReport.complete()));
        when(mockDocumentAttachmentManager.convertPDFToBase64(any())).thenReturn("QUJD");

        call("preview");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"base64Data\":\"QUJD\"");
    }

    @Test
    void shouldDenyEdocPreview_beforeLookupWhenPatientIsRestricted() throws Exception {
        request.setParameter("eDocId", "42");
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(false);
        eDocUtilMock = mockStatic(EDocUtil.class);

        assertThatThrownBy(() -> call("previewDocument"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Patient record access denied");

        eDocUtilMock.verifyNoInteractions();
        verifyNoInteractions(mockDocumentAttachmentManager);
    }

    @Test
    void shouldDenyLabPreview_beforeLookupWhenPatientIsRestricted() throws Exception {
        request.setParameter("segmentId", "44");
        request.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(false);

        assertThatThrownBy(() -> call("previewLabReport"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Patient record access denied");

        verifyNoInteractions(mockPatientLabRoutingDao, mockDocumentAttachmentManager);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0", "123"})
    void shouldDenyEformPreview_beforeLookupWhenPatientIsRestrictedOrNonPositive(String demographicNo) throws Exception {
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", demographicNo);
        lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(false);

        assertThatThrownBy(() -> call("preview"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Patient record access denied");

        verifyNoInteractions(mockEFormDataDao, mockEFormRenderApprovalService, mockDocumentAttachmentManager);
    }

    @ParameterizedTest
    @CsvSource({"doctor, true, 111, true", "doctor, false, 999998, true", "null, false, 111, true",
            "doctor, false, 111, false"})
    void shouldCheckSavedEformRole_whenPreviewingEform(String role, boolean mayReadRole, String savedBy,
            boolean allowed) throws Exception {
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        EFormData eForm = eFormData(123);
        eForm.setRoleType(role);
        eForm.setProviderNo(savedBy);
        when(mockEFormDataDao.find(42)).thenReturn(eForm);
        lenient().when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        lenient().when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform.doctor",
                SecurityInfoManager.READ, null)).thenReturn(mayReadRole);
        if (allowed) {
            when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, (EFormRenderApproval) null))
                    .thenReturn(new EformDataManager.EformPdfRender(
                            java.nio.file.Path.of("eform-browser-render-role.pdf"),
                            EFormRenderCompletenessReport.complete()));
            when(mockDocumentAttachmentManager.convertPDFToBase64(any())).thenReturn("QUJD");

            call("preview");

            assertThat(response.getContentAsString()).contains("\"base64Data\":\"QUJD\"");
        } else {
            assertThatThrownBy(() -> call("preview"))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_eform.doctor");
            verifyNoInteractions(mockDocumentAttachmentManager, mockEFormRenderApprovalService);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldDeleteTempRenderedPdf_afterEformPreviewCompletesOrFails(boolean conversionFails,
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
        java.nio.file.Path tempPdf = java.nio.file.Files.writeString(tempDir.resolve("preview.pdf"), "FAKE");
        request.setParameter("eFormId", "42");
        request.setParameter("demographicNo", "123");
        when(mockEFormDataDao.find(42)).thenReturn(eFormData(123));
        when(mockDocumentAttachmentManager.renderEform(mockLoggedInInfo, 42, (EFormRenderApproval) null))
                .thenReturn(new EformDataManager.EformPdfRender(tempPdf, EFormRenderCompletenessReport.complete()));
        if (conversionFails) {
            when(mockDocumentAttachmentManager.convertPDFToBase64(tempPdf))
                    .thenThrow(new PDFGenerationException("conversion failed"));
        } else {
            when(mockDocumentAttachmentManager.convertPDFToBase64(tempPdf)).thenReturn("QUJD");
        }

        call("preview");

        assertThat(tempPdf).doesNotExist();
        assertThat(response.getContentAsString()).contains(conversionFails ? "eform_render_failed" : "QUJD");
    }
}
