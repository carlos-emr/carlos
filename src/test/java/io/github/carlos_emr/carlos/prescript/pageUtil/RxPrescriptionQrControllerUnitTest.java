/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;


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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.log.LogAction;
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
class RxPrescriptionQrControllerUnitTest extends CarlosUnitTestBase {

    private static final byte[] QR_PNG = {(byte) 0x89, 'P', 'N', 'G'};

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private PrescriptionDao prescriptions;
    private MockedStatic<LoggedInInfo> sessions;
    private MockedStatic<PrescriptionQrCodeUIBean> qrCodes;
    private PageServletFixture pages;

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
        pages = PageServletFixture.with(security, RxPrescriptionQrController.class,
                () -> new RxPrescriptionQrController(security, prescriptions));
        sessions = mockStatic(LoggedInInfo.class);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(login);
        qrCodes = mockStatic(PrescriptionQrCodeUIBean.class);
        qrCodes.when(() -> PrescriptionQrCodeUIBean.getPrescriptionHl7QrCodeImage(5)).thenReturn(QR_PNG);
        request = pages.request("GET", "/contentRenderingServlet/prescription_qr_code_5.png");
        // As in the application, where this directory belongs to the page servlet.
        request.setServletPath("/contentRenderingServlet");
        request.setPathInfo("/prescription_qr_code_5.png");
        request.setParameter("source", "prescriptionQrCode");
        request.setParameter("prescriptionId", "5");
    }

    @AfterEach
    void tearDown() {
        pages.close();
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
    @DisplayName("should refuse without a session before any lookup")
    void shouldRefuseQrCode_whenThereIsNoSession() throws Exception {
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(security, prescriptions);
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 403 for a caller without prescription read access before any lookup")
    void shouldRefuseQrCode_whenPrescriptionReadIsDenied() throws Exception {
        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull());
        verifyNoInteractions(prescriptions);
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 404 when the caller may not read the prescription's patient")
    void shouldAnswerNotFound_whenPatientPrescriptionReadIsDenied() throws Exception {
        grantPrescriptionRead();
        prescriptionOf(1373);

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq("1373"));
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 404 for a prescription that does not exist")
    void shouldAnswerNotFound_whenPrescriptionDoesNotExist() throws Exception {
        grantPrescriptionRead();

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 404 for a prescription that names no patient")
    void shouldAnswerNotFound_whenPrescriptionHasNoPatient() throws Exception {
        grantPrescriptionRead();
        prescriptionOf(null);

        response = pages.send(request);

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

        response = pages.send(request);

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

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        qrCodes.verifyNoInteractions();
    }

    @Test
    @DisplayName("should answer 404 for a malformed prescription id without a lookup")
    void shouldAnswerNotFound_whenPrescriptionIdIsMalformed() throws Exception {
        grantPrescriptionRead();
        request.setParameter("prescriptionId", "5x");

        response = pages.send(request);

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

        response = pages.send(request);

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

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        qrCodes.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"none", "''", "document"})
    @DisplayName("should answer 404 for another kind of content")
    void shouldAnswerNotFound_forAnotherKindOfContent(String source) throws Exception {
        grantPrescriptionRead();
        if (source == null) {
            request.removeParameter("source");
        } else {
            request.setParameter("source", source);
        }

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(prescriptions);
    }

    @Test
    @DisplayName("should answer 500 when the picture cannot be made")
    void shouldAnswerServerError_whenThePictureCannotBeMade() throws Exception {
        mayReadPrescription();
        qrCodes.when(() -> PrescriptionQrCodeUIBean.getPrescriptionHl7QrCodeImage(5)).thenReturn(null);

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"true", "false", "''"})
    @DisplayName("should let the browser save the picture when asked for a download, whatever the value")
    void shouldSendTheQrCodeAsAFile_whenDownloadIsAsked(String download) throws Exception {
        mayReadPrescription();
        request.setParameter("download", download);

        response = pages.send(request);

        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentType()).isEqualTo("application/octet-stream;charset=UTF-8");
        assertThat(response.getContentAsByteArray()).isEqualTo(QR_PNG);
    }

    private void mayReadPrescription() {
        grantPrescriptionRead();
        prescriptionOf(1373);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq("1373"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373))).thenReturn(true);
    }

    @Test
    @DisplayName("should render only the prescription notes confirmed in the CARLOS Rx preview")
    void shouldRequireReviewedComments_whenThePreviewRequestsItsQrCode() throws Exception {
        grantPrescriptionRead();
        Prescription prescription = new Prescription();
        prescription.setDemographicId(1373);
        prescription.setComments("Hold until Friday");
        when(prescriptions.find(5)).thenReturn(prescription);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq("1373"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373))).thenReturn(true);
        request.addHeader("X-Carlos-Rx-Comment-Hash", RxSourceVersionValidator.commentDigest(prescription.getComments()));
        qrCodes.when(() -> PrescriptionQrCodeUIBean.getReviewedQrCodeImage(prescription)).thenReturn(QR_PNG);

        response = pages.send(request);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentAsByteArray()).isEqualTo(QR_PNG);

        prescription.setComments("Hold until Tuesday");
        var stale = pages.send(request);
        assertThat(stale.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(stale.getContentAsByteArray()).isEmpty();
        qrCodes.verify(() -> PrescriptionQrCodeUIBean.getReviewedQrCodeImage(prescription));
    }

    @Test
    @DisplayName("should render the QR code for a caller who may read the patient's prescriptions and record")
    void shouldRenderQrCode_whenPrescriptionReadIsGranted() throws Exception {
        mayReadPrescription();

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentType()).isEqualTo("image/png;charset=UTF-8");
        assertThat(response.getContentLength()).isEqualTo(QR_PNG.length);
        assertThat(response.getContentAsByteArray()).isEqualTo(QR_PNG);
        logActionMock.verify(() -> LogAction.addLog("999998", "ContentRenderingServlet", "getPrescriptionQrCodeContent",
                "prescriptionId=5"));
    }
}
