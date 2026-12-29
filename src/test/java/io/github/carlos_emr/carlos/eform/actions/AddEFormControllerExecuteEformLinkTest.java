/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.*;
import org.mockito.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.HashMap;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Focused unit tests for {@link AddEFormController#execute} verifying that
 * the eform_link validation is properly wired into the action lifecycle.
 *
 * <p>These tests exercise the full {@code execute()} path (with mocked
 * dependencies) to confirm that invalid eform_link values do <b>not</b>
 * produce a session attribute write, while valid values do.</p>
 *
 * <p>Complements {@link AddEFormControllerEformLinkValidationTest} which tests
 * the {@link AddEFormController#validateEformLink(String)} helper in isolation.</p>
 *
 * @since 2026-04-09
 */
@DisplayName("AddEFormController execute() eform_link session behavior")
@Tag("unit")
@Tag("eform")
@Tag("security")
class AddEFormControllerExecuteEformLinkTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<EFormUtil> eFormUtilMock;
    private MockedStatic<EFormLoader> eFormLoaderMock;
    private AutoCloseable mockitoMocks;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private EformDataManager mockEformDataManager;
    @Mock private DocumentAttachmentManager mockDocumentAttachmentManager;
    @Mock private EmailManager mockEmailManager;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoMocks = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockResponse = new MockHttpServletResponse();

        // Explicitly register only the Spring beans this test expects to use.
        // This preserves CarlosUnitTestBase's fail-fast behavior for any newly
        // introduced dependencies in AddEFormController or related code paths.
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(EformDataManager.class, mockEformDataManager);
        var transactions = spy(new io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager());
        registerMock(org.springframework.transaction.PlatformTransactionManager.class, transactions);
        registerMock(DocumentAttachmentManager.class, mockDocumentAttachmentManager);
        // execute() resolves EmailManager via SpringUtils; register the declared mock here rather
        // than relying on another test in the suite having registered it first (isolation safety).
        registerMock(EmailManager.class, mockEmailManager);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
            .thenReturn(mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("doc1");

        // Mock EFormUtil static methods — EForm constructor calls loadEForm(fid) internally
        eFormUtilMock = mockStatic(EFormUtil.class);
        HashMap<String, Object> eformData = new HashMap<>();
        eformData.put("formName", "TestForm");
        eformData.put("formHtml", "");
        eformData.put("formSubject", "");
        eformData.put("formDate", "");
        eformData.put("formFileName", "test.html");
        eformData.put("formCreator", "doc1");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(eformData);
        eFormUtilMock.when(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()))
            .then(invocation -> null);

        // Mock EFormLoader for getOpenerNames() — with empty formHtml the loop body is unreachable,
        // but getInstance() is still called
        EFormLoader eFormLoader = mock(EFormLoader.class);
        eFormLoaderMock = mockStatic(EFormLoader.class);
        eFormLoaderMock.when(EFormLoader::getInstance).thenReturn(eFormLoader);
        eFormLoaderMock.when(EFormLoader::getOpener).thenReturn("oscarOPEN=");

        // Allow eform write privilege
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
            .thenReturn(true);

        // Return a dummy fdid on save
        when(mockEformDataManager.saveEformData(any(LoggedInInfo.class), any()))
            .thenReturn(42);

        // Set required request parameters — minimal set for a clean execute() path
        mockRequest.setParameter("efmfid", "1");
        mockRequest.setParameter("efmdemographic_no", "123");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), eq("123"))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(Integer.valueOf("123")))).thenReturn(true);
        mockRequest.setParameter(io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.PARAMETER,
                io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.issue(mockRequest.getSession(),
                        mockRequest.getParameter("efmfid"), "123"));
        // Use faxEForm=true to exit cleanly after the session write (the fax branch returns
        // the narrow POST handoff before the EctProgram DB lookup and MatchManager). print=true used to serve
        // this purpose, but it is now the legacy alias of the save-and-download workflow and renders
        // a PDF, which is not what these tests are about.
        mockRequest.setParameter("faxEForm", "true");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (eFormLoaderMock != null) eFormLoaderMock.close();
        if (eFormUtilMock != null) eFormUtilMock.close();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoMocks != null) mockitoMocks.close();
    }

    @Test
    @DisplayName("should refuse the save without a signed-in user before saving")
    void shouldRefuseTheSave_withoutASignedInUser() {
        mockRequest.setMethod("POST");
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
            .thenReturn(null);

        AddEFormController action = newController(AddEFormController.class);

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, PageRequests.messages()))
            .isInstanceOf(SecurityException.class)
            .hasMessage("missing required sec object (_eform)");
        verify(mockEformDataManager, never()).saveEformData(any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "post", "PoSt", "PO\u017fT"})
    @DisplayName("should reject non-POST requests before saving")
    void shouldRejectNonPostRequests_beforeSaving(String verb) throws Exception {
        mockRequest.setMethod(verb);

        AddEFormController action = newController(AddEFormController.class);
        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);

        assertThat(mockResponse.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockEformDataManager, never()).saveEformData(any(), any());
    }

    @Test
    void shouldRejectReplay_whenCommitAcknowledgementIsLost() {
        var transactions = (io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager)
                SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        transactions.failCommit = true;
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
        assertThat(transactions.rollbacks).isZero();
    }

    @Test
    void shouldReportUncertainty_whenCallbackThrowsAfterCommit() throws Exception {
        when(mockEformDataManager.saveEformData(any(), any())).thenAnswer(invocation -> {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() { throw new IllegalArgumentException("synthetic callback failure"); }
                    });
            return 42;
        });
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getContentAsString()).contains("Check").doesNotContain("not saved");
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
    }

    @Test
    void shouldPermitCorrectedRetry_whenAttachmentTransactionRollsBack() {
        doThrow(new IllegalArgumentException("synthetic attachment rejection")).doNothing()
                .when(mockDocumentAttachmentManager).attachToEForm(any(),
                        eq(io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.LAB), any(), any(), any(), any());
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("error");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        verify(mockEformDataManager, times(2)).saveEformData(any(), any());
    }

    @Test
    void shouldPermitRetry_whenTransactionCannotStart() {
        var transactions = (io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager)
                SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        transactions.failBegin = true;
        assertThatThrownBy(() -> newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages()))
                .isInstanceOf(org.springframework.transaction.CannotCreateTransactionException.class);
        transactions.failBegin = false;
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
    }

    private org.mockito.MockedConstruction<io.github.carlos_emr.carlos.eform.data.EForm> openerForms() {
        return mockConstruction(io.github.carlos_emr.carlos.eform.data.EForm.class, (form, construction) -> {
            when(form.getFormFileName()).thenReturn("test.html");
            when(form.getOpenerNames()).thenReturn(new java.util.ArrayList<>(java.util.List.of("referral")));
        });
    }

    @Test
    void shouldRetainOpenerValues_forConfirmedRollbackRetry() {
        String key = "doc1_123_1_referral";
        mockRequest.getSession().setAttribute(key, "synthetic incoming value");
        doThrow(new IllegalArgumentException("synthetic rejection")).doNothing()
                .when(mockDocumentAttachmentManager).attachToEForm(any(),
                        eq(io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.LAB), any(), any(), any(), any());
        try (var forms = openerForms()) {
            assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("error");
            assertThat(mockRequest.getSession().getAttribute(key)).isEqualTo("synthetic incoming value");
            assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
            assertThat(mockRequest.getSession().getAttribute(key)).isNull();
            verify(forms.constructed().get(1)).setOpenerValues(
                    new java.util.ArrayList<>(java.util.List.of("referral")),
                    new java.util.ArrayList<>(java.util.List.of("synthetic incoming value")));
        }
    }

    @Test
    void shouldPreserveNewOpenerValue_whenAnotherWindowReplacesItBeforeCommit() {
        String key = "doc1_123_1_referral";
        mockRequest.getSession().setAttribute(key, "synthetic original");
        doAnswer(invocation -> { mockRequest.getSession().setAttribute(key, "synthetic replacement"); return null; })
                .when(mockDocumentAttachmentManager).attachToEForm(any(),
                        eq(io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.LAB), any(), any(), any(), any());
        try (var forms = openerForms()) {
            assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
            verify(forms.constructed().getFirst()).setOpenerValues(any(),
                    eq(new java.util.ArrayList<>(java.util.List.of("synthetic original"))));
            assertThat(mockRequest.getSession().getAttribute(key)).isEqualTo("synthetic replacement");
        }
    }

    @Test
    void shouldConsumeCommittedOpener_whenAfterCommitCallbackThrows() {
        String key = "doc1_123_1_referral";
        mockRequest.getSession().setAttribute(key, "synthetic incoming value");
        when(mockEformDataManager.saveEformData(any(), any())).thenAnswer(invocation -> {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() { throw new IllegalArgumentException("synthetic callback failure"); }
                    });
            return 42;
        });
        try (var forms = openerForms()) {
            assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(409);
            assertThat(mockRequest.getSession().getAttribute(key)).isNull();
            verify(forms.constructed().getFirst()).setOpenerValues(any(), any());
        }
    }

    @Test
    void shouldSaveOnlyOnce_whenSamePostIsReplayed() {
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
        verify(mockDocumentAttachmentManager, times(1)).attachToEForm(any(),
                eq(io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.LAB), any(), any(), any(), any());
    }

    @Test
    void shouldRejectMissingIdentity_beforeSavingOrAttaching() throws Exception {
        mockRequest.removeParameter(io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.PARAMETER);
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getContentAsString()).contains("This request was not processed", "copy your changes");
        assertThat(mockResponse.getContentType()).isEqualTo("text/plain;charset=UTF-8");
        assertThat(mockResponse.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        verifyNoInteractions(mockEformDataManager, mockDocumentAttachmentManager);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "efmdemographic_no,not-a-patient", "efmdemographic_no,0123", "efmdemographic_no,2147483648",
            "efmfid,not-a-form", "efmfid,2147483648"
    })
    void shouldRejectMalformedIdentity_beforeLoadingOrSavingAndAllowCorrection(String name, String invalid) throws Exception {
        String valid = mockRequest.getParameter(name);
        mockRequest.setParameter(name, invalid);
        String token = io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.PARAMETER;
        String original = mockRequest.getParameter(token);
        mockRequest.setParameter(token, io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.issue(
                mockRequest.getSession(), mockRequest.getParameter("efmfid"), mockRequest.getParameter("efmdemographic_no")));
        AddEFormController action = newController(AddEFormController.class);
        assertThat(action.execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getContentAsString()).endsWith("Check the patient and reopen the form.");
        eFormUtilMock.verify(() -> EFormUtil.loadEForm(anyString()), never());
        verifyNoInteractions(mockEformDataManager, mockDocumentAttachmentManager);

        mockRequest.setParameter(name, valid);
        mockRequest.setParameter(token, original);
        mockResponse.reset();
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        verify(mockEformDataManager).saveEformData(any(), any());
    }

    @Test
    void shouldRejectCrossPatientIdentity_beforeSaving() {
        mockRequest.setParameter("efmdemographic_no", "456");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), eq("456"))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(456))).thenReturn(true);
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verifyNoInteractions(mockEformDataManager, mockDocumentAttachmentManager);
    }

    @Test
    void shouldSaveNewRevision_whenPageHasFreshIdentity() {
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        mockRequest.setParameter(io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.PARAMETER,
                io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.issue(mockRequest.getSession(), "1", "123"));
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        verify(mockEformDataManager, times(2)).saveEformData(any(), any());
    }

    @Test
    void shouldRejectReplay_whenEdocFailsAfterClinicalSave() throws Exception {
        mockRequest.setParameter("saveAsEdoc", "true");
        doThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("synthetic render failure"))
                .when(mockDocumentAttachmentManager).saveEFormAsEDoc(any(), any());
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("error");
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
        verify(mockDocumentAttachmentManager, times(1)).saveEFormAsEDoc(any(), any());
    }

    @Test
    void shouldRollBackClinicalSave_whenLabAttachmentIsRejected() {
        doThrow(new IllegalArgumentException("ambiguous lab source"))
                .when(mockDocumentAttachmentManager).attachToEForm(any(),
                        eq(io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.LAB), any(), any(), any(), any());
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo(PageSupport.ERROR);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        var transactions = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        verify(transactions, atLeastOnce()).rollback(any());
        verify(transactions, never()).commit(any());
        assertThat(mockRequest.getAttribute("error")).isEqualTo("true");
        assertThat(mockRequest.getAttribute("errorMessage")).asString().contains("not saved");
    }

    @Test
    @DisplayName("should roll back and show a toolbar error when attachment access is denied")
    void shouldRollBackAndShowError_whenAttachmentAccessDenied() {
        String validLink = issueOpenerLink("1");
        mockRequest.setParameter("eform_link", validLink);
        doThrow(new SecurityException("PRIVATE_ATTACHMENT_DETAILS"))
                .when(mockDocumentAttachmentManager).attachToEForm(any(),
                        eq(io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.DOC), any(), any(), any(), any());

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo(PageSupport.ERROR);

        assertThat(mockResponse.getStatus()).isEqualTo(403);
        var transactions = SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        verify(transactions, atLeastOnce()).rollback(any());
        verify(transactions, never()).commit(any());
        assertThat(mockRequest.getAttribute("error")).isEqualTo("true");
        assertThat(mockRequest.getAttribute("errorMessage")).asString()
                .contains("not saved", "permission").doesNotContain("PRIVATE_ATTACHMENT_DETAILS");
        assertThat(mockRequest.getSession().getAttribute(validLink)).isNull();
        assertThat(mockRequest.getAttribute("fdid")).isNull();
    }

    @Test
    @DisplayName("should expose toolbar error state when saveAsEdoc generation fails")
    void shouldExposeToolbarErrorState_whenSaveAsEdocGenerationFails() throws Exception {
        mockRequest.setParameter("saveAsEdoc", "true");
        doThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("save failed"))
                .when(mockDocumentAttachmentManager).saveEFormAsEDoc(any(), any());

        AddEFormController action = newController(AddEFormController.class);
        String result = action.execute(mockRequest, mockResponse, PageRequests.messages());

        assertThat(result).isEqualTo("error");
        assertThat(mockRequest.getAttribute("error")).isEqualTo("true");
        assertThat(mockRequest.getAttribute("errorMessage"))
                .isEqualTo("This eForm (and attachments, if applicable) could not be added to this patient’s documents.");
    }

    /**
     * The link an opener eForm (fid 13) issued to its "referralForm" button, which opens {@code targetFid}.
     * It names the opener, not the eForm being saved here (fid 1).
     */
    private String issueOpenerLink(String targetFid) {
        return io.github.carlos_emr.carlos.eform.EFormOpenerLinks.issue(
                mockRequest.getSession(), "doc1", "123", "13", "referralForm", targetFid);
    }

    @Test
    @DisplayName("should write fdid to session when eform_link was issued by an opener of this eForm")
    void shouldWriteFdidToSession_whenEformLinkIsValid() {
        String validLink = issueOpenerLink("1");
        mockRequest.setParameter("eform_link", validLink);

        AddEFormController action = newController(AddEFormController.class);
        assertThat(action.execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");

        HttpSession session = mockRequest.getSession();
        assertThat(session.getAttribute(validLink))
            .as("Session should have fdid stored under valid eform_link key")
            .isEqualTo("42");
    }

    @Test
    @DisplayName("should not write to session when a well-formed eform_link was never issued")
    void shouldNotWriteToSession_whenEformLinkWasNeverIssued() {
        String unissued = "doc1_123_1_referralForm";
        mockRequest.setParameter("eform_link", unissued);

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");

        assertThat(mockRequest.getSession().getAttribute(unissued)).isNull();
    }

    @Test
    @DisplayName("should not write to session when eform_link was issued for a button that opens another eForm")
    void shouldNotWriteToSession_whenEformLinkOpensAnotherEForm() {
        String otherTarget = issueOpenerLink("99");
        mockRequest.setParameter("eform_link", otherTarget);

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");

        assertThat(mockRequest.getSession().getAttribute(otherTarget)).isNull();
    }

    @Test
    @DisplayName("should restore all CARLOS image links without saving them as form fields")
    void shouldRestoreImageLinks_withoutPersistingTransportFields() throws Exception {
        String[] images = {
                "{\"id\":\"signature\",\"value\":\"data:image/png;base64,AQID\"}",
                "{\"id\":\"letterhead\",\"value\":\"/carlos/eform/displayImage?imagefile=logo.png\"}"
        };
        mockRequest.setParameter("carlos-image-link", images);
        mockRequest.setParameter("clinicalNote", "Synthetic follow-up");
        try (var forms = mockConstruction(io.github.carlos_emr.carlos.eform.data.EForm.class,
                (form, construction) -> {
                    when(form.getFormFileName()).thenReturn("test.html");
                    when(form.getOpenerNames()).thenReturn(new java.util.ArrayList<>());
                })) {
            assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
            assertThat(forms.constructed()).hasSize(1);
            verify(forms.constructed().getFirst()).addImagePathPlaceholders(images);
            eFormUtilMock.verify(() -> EFormUtil.addEFormValues(
                    argThat(names -> names.contains("clinicalNote") && !names.contains("carlos-image-link")),
                    argThat(values -> values.contains("Synthetic follow-up") && !values.contains(images[0])
                            && !values.contains(images[1])), eq(42), eq(1), eq(123)));
        }
    }

    @Test
    void shouldKeepImageFailuresAndRejectedLinkValuesOutOfDiagnostics() {
        mockRequest.setParameter("carlos-image-link", "PRIVATE_IMAGE_CONTENT");
        mockRequest.setParameter("eform_link", "PRIVATE_LINK_VALUE");
        var failure = new IllegalArgumentException("PRIVATE_IMAGE_MESSAGE",
                new IllegalStateException("PRIVATE_IMAGE_CAUSE"));
        try (var forms = mockConstruction(
                io.github.carlos_emr.carlos.eform.data.EForm.class, (form, construction) -> {
                    when(form.getFormFileName()).thenReturn("test.html");
                    when(form.getOpenerNames()).thenReturn(new java.util.ArrayList<>());
                    doThrow(failure).when(form).addImagePathPlaceholders(any());
                });
             var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(AddEFormController.class)) {
            assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
            assertThat(forms.constructed()).hasSize(1);
            verify(mockEformDataManager).saveEformData(any(), any());
            assertThat(logs.messages()).anyMatch(message -> message.contains("image placeholders (IllegalArgumentException)"));
            assertThat(logs.messages()).anyMatch(message -> message.contains("Invalid eform_link"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_IMAGE_CONTENT", "PRIVATE_LINK_VALUE",
                    "PRIVATE_IMAGE_MESSAGE", "PRIVATE_IMAGE_CAUSE");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @Test
    @DisplayName("should not write to session when eform_link is invalid")
    void shouldNotWriteToSession_whenEformLinkIsInvalid() {
        String invalidLink = "user";
        mockRequest.setParameter("eform_link", invalidLink);

        AddEFormController action = newController(AddEFormController.class);
        assertThat(action.execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");

        HttpSession session = mockRequest.getSession();
        assertThat(session.getAttribute(invalidLink))
            .as("Session should NOT have any attribute for invalid eform_link")
            .isNull();
    }

    @Test
    @DisplayName("should not write to session when eform_link is absent")
    void shouldNotWriteToSession_whenEformLinkIsAbsent() {
        // No eform_link parameter set

        // Capture session attribute names before execute
        HttpSession session = mockRequest.getSession();
        java.util.Set<String> attrsBefore = new java.util.HashSet<>();
        java.util.Enumeration<String> namesBefore = session.getAttributeNames();
        while (namesBefore.hasMoreElements()) {
            attrsBefore.add(namesBefore.nextElement());
        }

        AddEFormController action = newController(AddEFormController.class);
        assertThat(action.execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");

        // Capture session attribute names after execute
        java.util.Set<String> attrsAfter = new java.util.HashSet<>();
        java.util.Enumeration<String> namesAfter = session.getAttributeNames();
        while (namesAfter.hasMoreElements()) {
            attrsAfter.add(namesAfter.nextElement());
        }

        assertThat(attrsAfter)
            .as("No new session attributes should be added when eform_link parameter is absent")
            .isEqualTo(attrsBefore);
    }

    @Test
    @DisplayName("should not write to session when eform_link is a session poisoning attempt")
    void shouldNotWriteToSession_whenEformLinkIsSessionPoisoningAttempt() {
        String poisonKey = "CURRENT_FACILITY";
        mockRequest.setParameter("eform_link", poisonKey);

        AddEFormController action = newController(AddEFormController.class);
        assertThat(action.execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");

        HttpSession session = mockRequest.getSession();
        assertThat(session.getAttribute(poisonKey))
            .as("Session attribute '%s' should NOT be overwritten by eform_link injection", poisonKey)
            .isNull();
    }

    @Test
    void shouldRefuseSubmission_whenTheChartIsRestricted() {
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(false);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockEformDataManager, mockDocumentAttachmentManager);
    }
}
