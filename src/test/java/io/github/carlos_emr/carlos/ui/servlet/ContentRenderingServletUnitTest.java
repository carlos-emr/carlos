/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.ui.servlet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;

/**
 * The prescription QR code ({@code /contentRenderingServlet/...?source=prescriptionQrCode}) is an
 * HL7 message carrying the patient's identity and medications. The servlet refuses a request
 * without a session (401) or without prescription read access (403) before any lookup. It answers a
 * prescription whose patient the caller may not read, or whose record the caller may not open, like one
 * that does not exist (404), the gate the Rx preview applies; a failed lookup is a 500, not a 404.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("prescription")
@Tag("security")
@DisplayName("Prescription QR code rendering requires prescription read access")
class ContentRenderingServletUnitTest extends CarlosUnitTestBase {

    private static final byte[] QR_PNG = {(byte) 0x89, 'P', 'N', 'G'};

    private final MockHttpServletRequest request =
            new MockHttpServletRequest("GET", "/contentRenderingServlet/prescription_qr_code_5.png");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private SecurityInfoManager security;
    private PrescriptionDao prescriptions;
    private MockedStatic<LoggedInInfo> sessions;
    private MockedStatic<PrescriptionQrCodeUIBean> qrCodes;
    private ContentRenderingServlet servlet;

    @BeforeEach
    void setUp() throws Exception {
        security = mock(SecurityInfoManager.class);
        prescriptions = mock(PrescriptionDao.class);
        // The QR code bean resolves these statically when its class initialises.
        registerMock(ClinicDAO.class, mock(ClinicDAO.class));
        registerMock(ProviderDao.class, mock(ProviderDao.class));
        registerMock(DemographicDao.class, mock(DemographicDao.class));
        registerMock(PrescriptionDao.class, prescriptions);
        registerMock(DrugDao.class, mock(DrugDao.class));
        sessions = mockStatic(LoggedInInfo.class);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(login);
        qrCodes = mockStatic(PrescriptionQrCodeUIBean.class);
        qrCodes.when(() -> PrescriptionQrCodeUIBean.getPrescriptionHl7QrCodeImage(5)).thenReturn(QR_PNG);
        request.setParameter("source", "prescriptionQrCode");
        request.setParameter("prescriptionId", "5");
        servlet = new ContentRenderingServlet(security, prescriptions);
        servlet.init(new MockServletConfig(new MockServletContext()));
    }

    @AfterEach
    void tearDown() {
        qrCodes.close();
        sessions.close();
    }

    private void prescriptionOf(Integer demographicNo) {
        Prescription prescription = new Prescription();
        prescription.setDemographicId(demographicNo);
        when(prescriptions.find(5)).thenReturn(prescription);
    }

    private void grantPrescriptionRead() {
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(true);
    }

    @Test
    @DisplayName("should answer 401 without a session before any lookup")
    void shouldRefuseQrCode_whenThereIsNoSession() throws Exception {
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(security, prescriptions);
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 403 for a caller without prescription read access before any lookup")
    void shouldRefuseQrCode_whenPrescriptionReadIsDenied() throws Exception {
        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull());
        verifyNoInteractions(prescriptions);
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should consult the context's security manager when built by the container")
    void shouldRefuseQrCode_whenBuiltByTheContainerForACallerWithoutPrescriptionRead() throws Exception {
        registerMock(SecurityInfoManager.class, security);
        ContentRenderingServlet containerBuilt = new ContentRenderingServlet();
        containerBuilt.init(new MockServletConfig(new MockServletContext()));

        containerBuilt.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull());
        verifyNoInteractions(prescriptions);
    }

    @Test
    @DisplayName("should answer 404 when the caller may not read the prescription's patient")
    void shouldAnswerNotFound_whenPatientPrescriptionReadIsDenied() throws Exception {
        grantPrescriptionRead();
        prescriptionOf(1373);

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq("1373"));
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 404 for a prescription that does not exist")
    void shouldAnswerNotFound_whenPrescriptionDoesNotExist() throws Exception {
        grantPrescriptionRead();

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 404 for a prescription that names no patient")
    void shouldAnswerNotFound_whenPrescriptionHasNoPatient() throws Exception {
        grantPrescriptionRead();
        prescriptionOf(null);

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(security, org.mockito.Mockito.never()).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"),
                org.mockito.ArgumentMatchers.anyString());
        verify(security, org.mockito.Mockito.never()).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), anyInt());
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 404 when the caller may not open the prescription's patient record")
    void shouldAnswerNotFound_whenPatientRecordIsClosedToCaller() throws Exception {
        grantPrescriptionRead();
        prescriptionOf(1373);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq("1373"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373))).thenReturn(false);

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verify(security).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373));
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 404 when a patient directive refuses the prescription's patient")
    void shouldAnswerNotFound_whenPatientDirectiveRefusesAccess() throws Exception {
        grantPrescriptionRead();
        prescriptionOf(1373);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq("1373")))
                .thenThrow(new PatientDirectiveException("directive"));

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 404 for a malformed prescription id without a lookup")
    void shouldAnswerNotFound_whenPrescriptionIdIsMalformed() throws Exception {
        grantPrescriptionRead();
        request.setParameter("prescriptionId", "5x");

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(prescriptions);
        qrCodes.verifyNoInteractions();
    }

    /**
     * A failed lookup is a server fault, not an absent prescription: answering it 404 would tell the
     * user the prescription does not exist and hide the outage from monitoring.
     */
    @Test
    @DisplayName("should answer 500 when the prescription lookup fails")
    void shouldAnswerServerError_whenPrescriptionLookupFails() throws Exception {
        grantPrescriptionRead();
        when(prescriptions.find(5)).thenThrow(new IllegalStateException("database unavailable"));

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 500 when the patient access check fails")
    void shouldAnswerServerError_whenPatientAccessCheckFails() throws Exception {
        grantPrescriptionRead();
        prescriptionOf(1373);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq("1373"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373)))
                .thenThrow(new IllegalStateException("database unavailable"));

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        qrCodes.verifyNoInteractions();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"no session, 401", "no prescription read, 403", "no such prescription, 404", "failed lookup, 500"})
    @DisplayName("should return quietly when the client is gone before an error status can be sent")
    void shouldReturnQuietly_whenClientIsGoneBeforeAnError(String refusal, int status) {
        switch (refusal) {
            case "no session" -> sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(null);
            case "no prescription read" -> { }
            case "no such prescription" -> grantPrescriptionRead();
            default -> {
                grantPrescriptionRead();
                when(prescriptions.find(5)).thenThrow(new IllegalStateException("database unavailable"));
            }
        }
        List<Integer> attempted = new ArrayList<>();
        MockHttpServletResponse goneClient = new MockHttpServletResponse() {
            @Override
            public void sendError(int code, String message) throws IOException {
                attempted.add(code);
                throw new IOException("Broken pipe");
            }
        };

        assertThatCode(() -> servlet.doGet(request, goneClient)).doesNotThrowAnyException();
        assertThat(attempted).as("one attempt, with the status this refusal earns").containsExactly(status);
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should render only the prescription notes confirmed in the CARLOS Rx preview")
    void shouldRequireReviewedComments_whenThePreviewRequestsItsQrCode() {
        grantPrescriptionRead();
        Prescription prescription = new Prescription();
        prescription.setDemographicId(1373);
        prescription.setComments("Hold until Friday");
        when(prescriptions.find(5)).thenReturn(prescription);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq("1373"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373))).thenReturn(true);
        request.addHeader("X-Carlos-Rx-Comment-Hash", RxSourceVersionValidator.commentDigest(prescription.getComments()));
        qrCodes.when(() -> PrescriptionQrCodeUIBean.getReviewedQrCodeImage(prescription)).thenReturn(QR_PNG);

        servlet.doGet(request, response);
        assertThat(response.getContentAsByteArray()).isEqualTo(QR_PNG);

        prescription.setComments("Hold until Tuesday");
        var stale = new MockHttpServletResponse();
        servlet.doGet(request, stale);
        assertThat(stale.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(stale.getContentAsByteArray()).isEmpty();
        qrCodes.verify(() -> PrescriptionQrCodeUIBean.getReviewedQrCodeImage(prescription));
    }

    @Test
    @DisplayName("should render the QR code for a caller who may read the patient's prescriptions and record")
    void shouldRenderQrCode_whenPrescriptionReadIsGranted() throws Exception {
        grantPrescriptionRead();
        prescriptionOf(1373);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq("1373"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373))).thenReturn(true);

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getContentType()).isEqualTo("image/png");
        assertThat(response.getContentAsByteArray()).isEqualTo(QR_PNG);
    }
}
