/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.nio.charset.StandardCharsets;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxSatelliteClinicAddress;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("web")
class RxPrescriptionPdfClinicUnitTest extends CarlosUnitTestBase {
    private SecurityInfoManager security;
    private PrescriptionDao prescriptions;

    @BeforeEach
    void registerRendererDependencies() {
        security = mock(SecurityInfoManager.class);
        prescriptions = mock(PrescriptionDao.class);
        // The renderer's upfront gate: a session with prescription read access.
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        registerMock(ClinicDAO.class, mock(ClinicDAO.class));
        registerMock(DemographicDao.class, mock(DemographicDao.class));
        registerMock(DrugDao.class, mock(DrugDao.class));
        registerMock(PrescriptionDao.class, prescriptions);
        registerMock(ProviderDao.class, mock(ProviderDao.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "PRIVATE_INVALID_ADDRESS", "<b>Dr A</b>",
            "<b>Dr A</b>Clinic<br>Street<br>City<br>Tel: 123<br>Fax: 456",
            "<b>Dr A</b><br>Clinic", "<b>Dr A</b><br>Clinic<br>Street<br>City<br>Tel: 123"})
    void shouldReturnBadRequest_whenSatelliteAddressIsMalformed(String address) throws Exception {
        MockHttpServletRequest request = printRequest();
        request.setParameter("useSC", "TrUe");
        if (address != null) request.setParameter("scAddress", address);
        MockHttpServletResponse response = new MockHttpServletResponse();

        serviceSignedIn(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getErrorMessage()).isEqualTo("Invalid satellite clinic address");
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Content-Disposition")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "TrUe", "false"})
    void shouldGeneratePdf_withValidClinicSelection(String useSatellite) throws Exception {
        MockHttpServletRequest request = printRequest();
        request.setParameter("useSC", useSatellite);
        request.setParameter("scAddress", "false".equals(useSatellite) ? "INVALID_UNUSED_ADDRESS"
                : RxSatelliteClinicAddress.html("Dr A", "Satellite Clinic", "2 North Ave", "Barrie", "ON",
                        "L4M 1A1", "", "", "Tel", "Fax"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        readablePrescription(request);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        try (MockedStatic<LoggedInInfo> login = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCode = mockStatic(PrescriptionQrCodeUIBean.class)) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCode.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);

            send(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentType()).isEqualTo("application/pdf;charset=UTF-8");
            assertThat(response.getContentAsByteArray()).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));
            try (PdfReader reader = new PdfReader(response.getContentAsByteArray())) {
                String text = new PdfTextExtractor(reader).getTextFromPage(1);
                assertThat(text).contains("false".equals(useSatellite) ? "Test Clinic" : "Satellite Clinic");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/form/createcustomedpdf", "/carlosrx/createcustomedpdf"})
    void shouldPreserveMethodRefusal_whenFaxUsesGetWithInvalidSatelliteInput(String uri) throws Exception {
        MockHttpServletRequest request = printRequest();
        request.setRequestURI(uri);
        request.setServletPath(uri);
        request.setParameter("__method", "oscarRxFax");
        request.setParameter("useSC", "true");
        MockHttpServletResponse response = new MockHttpServletResponse();

        serviceSignedIn(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldPreserveSignatureRefusal_whenFaxHasInvalidSatelliteInput() throws Exception {
        MockHttpServletRequest request = printRequest();
        request.setMethod("POST");
        request.setParameter("__method", "oscarRxFax");
        request.setParameter("useSC", "true");
        MockHttpServletResponse response = new MockHttpServletResponse();

        serviceSignedIn(request, response);

        assertThat(response.getContentAsString()).contains("fax-failure", "not signed");
        assertThat(response.getErrorMessage()).isNull();
    }

    /** The right is asked for before the address is read, so nobody without it learns what an address needs. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseBeforeInputValidation_whenCallerIsAnonymousOrLacksPrescriptionRead(boolean signedIn)
            throws Exception {
        MockHttpServletRequest request = printRequest();
        request.setParameter("useSC", "true");
        request.setParameter("scAddress", "PRIVATE_INVALID_ADDRESS");
        MockHttpServletResponse response = new MockHttpServletResponse();
        if (signedIn) {
            when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(false);
            serviceSignedIn(request, response);
        } else {
            send(request, response);
        }

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(prescriptions);
    }

    /** Names prescription 1 of patient 1 in {@code request}, readable by the caller, as the Rx print page does. */
    private void readablePrescription(MockHttpServletRequest request) {
        request.setParameter("scriptId", "1");
        Prescription prescription = new Prescription();
        prescription.setDemographicId(1);
        when(prescriptions.find(1)).thenReturn(prescription);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), eq("1"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(true);
    }

    private void serviceSignedIn(MockHttpServletRequest request, MockHttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        try (MockedStatic<LoggedInInfo> login = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCode = mockStatic(PrescriptionQrCodeUIBean.class)) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCode.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);
            send(request, response);
        }
    }

    private void send(MockHttpServletRequest request, MockHttpServletResponse response) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(security, RxPrescriptionPdfController.class,
                () -> new RxPrescriptionPdfController(security, prescriptions,
                        new RxSignatureResolver(security, mock(DigitalSignatureManager.class)),
                        new RxFaxContentLoader(mock(ProviderDao.class), mock(DemographicManager.class), mock(SiteDao.class)),
                        new RxPrescriptionPdfComposer(mock(RxPharmacyService.class)), mock(RxPrescriptionFaxService.class)))) {
            pages.send(request, response);
        }
    }

    private static MockHttpServletRequest printRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/form/createcustomedpdf");
        request.setServletPath("/form/createcustomedpdf");
        request.setParameter("clinicName", "Test Clinic");
        request.setParameter("clinicPhone", "4165550000");
        request.setParameter("clinicFax", "4165553434");
        request.setParameter("patientName", "Test Patient");
        request.setParameter("patientAddress", "123 Test Street");
        request.setParameter("patientCityPostal", "Toronto ON");
        request.setParameter("patientPhone", "4165559999");
        request.setParameter("sigDoctorName", "Dr Test");
        request.setParameter("rxDate", "2026-06-19");
        request.setParameter("rx", "Test prescription");
        return request;
    }
}
