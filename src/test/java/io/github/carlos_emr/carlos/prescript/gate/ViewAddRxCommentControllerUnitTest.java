/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.prescript.gate;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("ViewAddRxCommentController")
@Tag("unit")
@Tag("security")
class ViewAddRxCommentControllerUnitTest extends CarlosUnitTestBase {

    private static final int SCRIPT_NO = 123;
    private static final int DEMOGRAPHIC_NO = 42;
    private static final String PROVIDER_NO = "999998";
    private static final String DIGEST = RxSourceVersionValidator.commentDigest("FAKE notes before");

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private PrescriptionDao prescriptionDao;
    private RxSourceVersionValidator validator;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/rx/ViewAddRxComment");
        request.addParameter("scriptNo", String.valueOf(SCRIPT_NO));
        request.addParameter("comment", "Take with food");
        request.addParameter("originalCommentHash", DIGEST);
        response = new MockHttpServletResponse();
        securityInfoManager = mock(SecurityInfoManager.class);
        prescriptionDao = mock(PrescriptionDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(PrescriptionDao.class, prescriptionDao);
        validator = createAndRegisterMock(RxSourceVersionValidator.class);

        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_rx"),
                eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "post", "PoSt", "POſT"})
    @DisplayName("should reject a non-POST request before looking up a prescription")
    void shouldRejectNonPost_beforeLookup(String method) throws Exception {
        request.setMethod(method);

        DeclaredMethods.refuse(newController(ViewAddRxCommentController.class), "execute", request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(prescriptionDao);
    }

    @Test
    @DisplayName("should deny an unauthenticated GET before returning method information")
    void shouldRejectMissingSession_beforeMethodCheck() {
        request.setMethod("GET");
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(
                any(jakarta.servlet.http.HttpServletRequest.class))).thenReturn(null);

        assertThatThrownBy(() -> DeclaredRights.check(newController(ViewAddRxCommentController.class), "execute", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");

        verifyNoInteractions(securityInfoManager, prescriptionDao);
    }

    @Test
    @DisplayName("should deny a GET without coarse Rx write before returning method information")
    void shouldRejectMissingPrivilege_beforeMethodCheck() {
        request.setMethod("GET");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_rx"),
                eq(SecurityInfoManager.WRITE), isNull())).thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(newController(ViewAddRxCommentController.class), "execute", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");

        verifyNoInteractions(prescriptionDao);
    }

    @Test
    @DisplayName("should reject a malformed script id after coarse authorization but before lookup")
    void shouldRejectMalformedId_afterCoarseAuthorizationBeforeLookup() throws Exception {
        request.setParameter("scriptNo", "not-an-id");

        DeclaredRights.check(newController(ViewAddRxCommentController.class), "execute", securityInfoManager, request);
        assertThat(newController(ViewAddRxCommentController.class).execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.WRITE, null);
        verifyNoInteractions(prescriptionDao);
    }

    @Test
    @DisplayName("should check the coarse Rx role before parsing malformed parameters")
    void shouldRejectMissingCoarsePrivilege_beforeMalformedParameterHandling() {
        request.setParameter("scriptNo", "not-an-id");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_rx"),
                eq(SecurityInfoManager.WRITE), isNull())).thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(newController(ViewAddRxCommentController.class), "execute", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");

        verifyNoInteractions(prescriptionDao);
    }

    @Test
    @DisplayName("should reject a missing session before parsing malformed parameters")
    void shouldRejectMissingSession_beforeMalformedParameterHandling() {
        request.setParameter("scriptNo", "not-an-id");
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(
                any(jakarta.servlet.http.HttpServletRequest.class))).thenReturn(null);

        assertThatThrownBy(() -> DeclaredRights.check(newController(ViewAddRxCommentController.class), "execute", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");

        verifyNoInteractions(securityInfoManager, prescriptionDao);
    }

    @Test
    @DisplayName("should return not found when an authorized caller names no prescription")
    void shouldReturnNotFound_whenPrescriptionMissing() throws Exception {
        when(prescriptionDao.find(SCRIPT_NO)).thenReturn(null);

        assertThat(newController(ViewAddRxCommentController.class).execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(validator);
    }

    @Test
    @DisplayName("should reject an update to another prescriber's signed document")
    void shouldRejectComment_whenCallerDoesNotOwnPrescription() {
        Prescription prescription = prescription(PROVIDER_NO + "-other");
        when(prescriptionDao.find(SCRIPT_NO)).thenReturn(prescription);

        assertThatThrownBy(() -> newController(ViewAddRxCommentController.class).execute(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");

        verifyNoInteractions(validator);
    }

    @Test
    @DisplayName("should reject the owner without patient-specific Rx write")
    void shouldRejectComment_whenPatientWriteMissing() {
        when(prescriptionDao.find(SCRIPT_NO)).thenReturn(prescription(PROVIDER_NO));
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_rx"),
                eq(SecurityInfoManager.WRITE), eq(String.valueOf(DEMOGRAPHIC_NO)))).thenReturn(false);

        assertThatThrownBy(() -> newController(ViewAddRxCommentController.class).execute(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");

        verifyNoInteractions(validator);
    }

    private void allowOwnPrescription() {
        when(prescriptionDao.find(SCRIPT_NO)).thenReturn(prescription(PROVIDER_NO));
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_rx"),
                eq(SecurityInfoManager.WRITE), eq(String.valueOf(DEMOGRAPHIC_NO)))).thenReturn(true);
    }

    @Test
    @DisplayName("should update exactly the caller's prescription and return the new version")
    void shouldUpdateOwnedPrescription_whenAuthorized() throws Exception {
        allowOwnPrescription();
        when(validator.updateCommentDigest(PROVIDER_NO, DEMOGRAPHIC_NO, SCRIPT_NO, null, DIGEST, "Take with food")).thenReturn(4L);

        assertThat(newController(ViewAddRxCommentController.class).execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NO_CONTENT);
        assertThat(response.getHeader("X-Carlos-Rx-Comment")).isEqualTo("written");
        assertThat(response.getHeader("X-Carlos-Rx-Comment-Version")).isEqualTo("4");
        assertThat(response.getHeader("X-Carlos-Rx-Comment-Hash"))
                .isEqualTo(RxSourceVersionValidator.commentDigest("Take with food"));
    }

    @Test
    @DisplayName("should refuse notes that do not say what the user has read")
    void shouldStoreNothing_withoutTheOriginalNotes() throws Exception {
        allowOwnPrescription();
        request.removeParameter("originalCommentHash");

        assertThat(newController(ViewAddRxCommentController.class).execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(prescriptionDao).find(SCRIPT_NO);
        verifyNoMoreInteractions(prescriptionDao);
        verifyNoInteractions(validator);
    }

    @Test
    @DisplayName("should return conflict when somebody else has changed the notes")
    void shouldReturnConflict_whenTheNotesWereChanged() throws Exception {
        allowOwnPrescription();
        when(validator.updateCommentDigest(PROVIDER_NO, DEMOGRAPHIC_NO, SCRIPT_NO, null, DIGEST, "Take with food"))
                .thenThrow(new RxSourceVersionValidator.Conflict());

        assertThat(newController(ViewAddRxCommentController.class).execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getHeader("X-Carlos-Rx-Comment")).isNull();
    }

    private static Prescription prescription(String providerNo) {
        Prescription prescription = new Prescription();
        prescription.setProviderNo(providerNo);
        prescription.setDemographicId(DEMOGRAPHIC_NO);
        return prescription;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"null", "NULL", "", "  "})
    @DisplayName("should preserve literal clinical note text including explicit clearing")
    void shouldPreserveLiteralComment_whenAuthorized(String comment) throws Exception {
        request.setParameter("comment", comment);
        allowOwnPrescription();
        assertThat(newController(ViewAddRxCommentController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NO_CONTENT);
        verify(validator).updateCommentDigest(PROVIDER_NO, DEMOGRAPHIC_NO, SCRIPT_NO, null, DIGEST, comment);
    }

    @Test
    @DisplayName("should reject an absent comment without modifying the prescription")
    void shouldRejectAbsentComment_beforeLookup() throws Exception {
        request.removeParameter("comment");
        assertThat(newController(ViewAddRxCommentController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(prescriptionDao);
    }
}
