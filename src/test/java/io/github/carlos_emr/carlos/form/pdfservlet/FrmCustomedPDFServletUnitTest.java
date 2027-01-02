/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.form.pdfservlet;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxSatelliteClinicAddress;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.QrCodeUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.apache.commons.lang3.StringUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.DocumentException;
import org.openpdf.text.pdf.PdfWriter;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;

@DisplayName("FrmCustomedPDFServlet path validation")
@Tag("unit")
@Tag("web")
@Tag("security")
@ExtendWith(MockInvocationReleaseExtension.class)
class FrmCustomedPDFServletUnitTest extends CarlosUnitTestBase {

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("should report fixed fax errors without logging clinical exception messages or causes")
    void shouldKeepClinicalExceptionsPrivate_whenReportingFaxFailure(boolean uncertain) throws Exception {
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        var failure = new IllegalStateException("PRIVATE_CLINICAL_MESSAGE",
                new IllegalArgumentException("PRIVATE_CLINICAL_CAUSE"));
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FrmCustomedPDFServlet.class)) {
            var servlet = new FrmCustomedPDFServlet();
            if (uncertain) {
                org.springframework.test.util.ReflectionTestUtils.invokeMethod(servlet,
                        "reportFaxUncertain", response, response.getWriter(), failure);
            } else {
                org.springframework.test.util.ReflectionTestUtils.invokeMethod(servlet,
                        "reportFaxFailure", response, response.getWriter(), "Preparing prescription fax", failure);
            }
            assertThat(response.getStatus()).isEqualTo(uncertain ? 503 : 500);
            assertThat(response.getContentAsString()).contains(uncertain ? "fax-uncertain" : "fax-failure")
                    .doesNotContain("PRIVATE_CLINICAL");
            assertThat(logs.events()).isNotEmpty().allSatisfy(event -> {
                assertThat(event.getMessage().getFormattedMessage()).contains("IllegalStateException")
                        .doesNotContain("PRIVATE_CLINICAL");
                assertThat(event.getThrown()).isNull();
            });
        }
    }

    private static <T> T privateDiagnostics(java.util.concurrent.Callable<T> operation) throws Exception {
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FrmCustomedPDFServlet.class)) {
            T result = operation.call();
            assertThat(logs.events()).isNotEmpty().allSatisfy(event -> {
                assertThat(event.getMessage().getFormattedMessage())
                        .doesNotContainPattern("\\b(?:1|77|999998)\\b")
                        .doesNotContain(RECORD_DRUG_LINE, SECOND_DRUG_LINE);
                assertThat(event.getThrown()).isNull();
                Object[] parameters = event.getMessage().getParameters();
                if (parameters != null) {
                    assertThat(parameters).allSatisfy(parameter ->
                            assertThat(String.valueOf(parameter)).isIn("r", "w"));
                }
            });
            return result;
        }
    }

    private static final int SCRIPT_ID = 1;
    private static final int DEMOGRAPHIC_NO = 1;
    private static final int SIGNATURE_ID = 77;
    // The typed ten-digit number is queued and written to the spool with SRFax's country prefix.
    private static final String SRFAX_DESTINATION = "14165551212";

    private FaxConfigDao faxConfigDao;
    private FaxJobDao faxJobDao;
    private FaxManager faxManager;
    private PrescriptionDao prescriptionDao;
    private DigitalSignatureManager digitalSignatureManager;
    private SecurityInfoManager securityInfoManager;
    private DrugDao drugDao;
    private ProviderExtDao providerExtDao;
    private DemographicManager demographicManager;
    private ProviderDao providerDao;
    private ClinicDAO clinicDao;
    private UserPropertyDAO userPropertyDao;
    private SiteDao siteDao;

    @BeforeEach
    void setUp() {
        faxConfigDao = mock(FaxConfigDao.class);
        faxJobDao = mock(FaxJobDao.class);
        registerMock(FaxJobDao.class, faxJobDao);
        prescriptionDao = mock(PrescriptionDao.class);
        digitalSignatureManager = mock(DigitalSignatureManager.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(FaxConfigDao.class, faxConfigDao);
        registerMock(DigitalSignatureManager.class, digitalSignatureManager);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        faxManager = mock(FaxManager.class);
        registerMock(FaxManager.class, faxManager);
        clinicDao = mock(ClinicDAO.class);
        registerMock(ClinicDAO.class, clinicDao);
        providerDao = mock(ProviderDao.class);
        registerMock(ProviderDao.class, providerDao);
        userPropertyDao = mock(UserPropertyDAO.class);
        registerMock(UserPropertyDAO.class, userPropertyDao);
        siteDao = mock(SiteDao.class);
        registerMock(SiteDao.class, siteDao);
        registerMock(DemographicDao.class, mock(DemographicDao.class));
        demographicManager = mock(DemographicManager.class);
        registerMock(DemographicManager.class, demographicManager);
        registerMock(PrescriptionDao.class, prescriptionDao);
        drugDao = mock(DrugDao.class);
        registerMock(DrugDao.class, drugDao);
        providerExtDao = mock(ProviderExtDao.class);
        registerMock(ProviderExtDao.class, providerExtDao);
        // Every render first needs a session with prescription read access (the upfront gate);
        // the per-patient checks each scenario stubs come after it.
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
    }

    /**
     * The renderer refuses an anonymous request (401) and a caller without prescription read access
     * (403) on its own, before it reads the prescription, the signature or the patient, should
     * LoginFilter ever be bypassed. Both the print and the fax path are covered; a GET fax is still
     * answered 405 first (see {@link #shouldRejectFax_whenRequestMethodIsNotPost()}).
     */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"false, false", "false, true", "true, false", "true, true"})
    @DisplayName("should refuse a render without a session or without prescription read before any lookup")
    void shouldRefuseRender_whenCallerIsAnonymousOrLacksPrescriptionRead(boolean fax, boolean signedIn)
            throws Exception {
        MockHttpServletRequest request = fax ? createFaxRequest() : createPreviewRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = signedIn ? mock(LoggedInInfo.class) : null;
        if (signedIn) {
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq(SecurityInfoManager.READ), isNull()))
                    .thenReturn(false);
        }
        FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
        servlet.init(new MockServletConfig(new MockServletContext()));

        serviceAs(servlet, request, response, loggedInInfo);

        assertThat(response.getStatus()).isEqualTo(signedIn ? HttpServletResponse.SC_FORBIDDEN
                : HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        // The error page shows the reason through the refusal key, as for the renderer's other refusals.
        assertThat(request.getAttribute(io.github.carlos_emr.carlos.utility.RefusalNotice.KEY_ATTRIBUTE))
                .isEqualTo(signedIn ? "error.refusal.prescriptionReadRequired" : "error.refusal.loginRequired");
        org.mockito.Mockito.verifyNoInteractions(prescriptionDao, digitalSignatureManager, demographicManager,
                drugDao, faxConfigDao, faxManager, faxJobDao, providerDao);
        if (signedIn) {
            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.READ, null);
            org.mockito.Mockito.verifyNoMoreInteractions(securityInfoManager);
        } else {
            org.mockito.Mockito.verifyNoInteractions(securityInfoManager);
        }
    }

    /**
     * Serves {@code request} as a provider whose prescriptions print a QR code: the HL7 message of the
     * prescription the request names, carrying its patient's identity and medications.
     */
    private void serviceWithQrCode(MockHttpServletRequest request,
            MockHttpServletResponse response, java.util.function.Consumer<MockedStatic<PrescriptionQrCodeUIBean>> check)
            throws Exception {
        serviceWithQrCode(request, response, tinyPng(), check);
    }

    private void serviceWithQrCode(MockHttpServletRequest request, MockHttpServletResponse response,
            byte[] qr, java.util.function.Consumer<MockedStatic<PrescriptionQrCodeUIBean>> check) throws Exception {
        serviceWithQrCode(request, response, qr != null, qr, check);
    }

    private void serviceWithQrCode(MockHttpServletRequest request, MockHttpServletResponse response,
            boolean enabled, byte[] qr, java.util.function.Consumer<MockedStatic<PrescriptionQrCodeUIBean>> check)
            throws Exception {
        LoggedInInfo loggedInInfo = providerSession("999998", "Ann", "Prescriber");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(enabled);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.getReviewedQrCodeImage(any(Prescription.class)))
                    .thenReturn(qr);
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));
            servlet.service(request, response);
            check.accept(qrCodeMock);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PageSize.LETTER", "PageSize.A4", "PageSize.A6", "PageSize.HALFLETTER"})
    void shouldKeepSignatureClearOfTextAndQrCode_onEveryPage(String paper) throws Exception {
        stubStoredSignature();
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(true);
        byte[] qr = QrCodeUtils.toSingleQrCodePng("Synthetic prescription", ErrorCorrectionLevel.M, 2);
        String drug = "Ramipril 10 mg\nTake 1 capsule daily for 30 days\nQty:30 Repeats:3\n\n";
        for (int count : new int[] {1, 3, 6, 10, 14}) {
            MockHttpServletRequest request = createPreviewRequest();
            request.setParameter("rxPageSize", paper);
            request.setParameter("rx", drug.repeat(count));
            if (count == 3) {
                request.setParameter("additNotes", "Blister pack, no childproof caps, deliver to the side door");
            }
            if (count == 6) {
                request.setParameter("rxReprint", "true");
                request.setParameter("origPrintDate", "2026-05-12");
                request.setParameter("numPrints", "2");
            }
            boolean pad = count == 3 || count == 14;
            if (pad) {
                var session = request.getSession();
                String key = DigitalSignatureUtils.issue(session, "999998", ModuleType.PRESCRIPTION, DEMOGRAPHIC_NO);
                DigitalSignatureUtils.find(session, "999998", key).write(otherPng());
                request.setParameter("imgFile", key);
            }
            storeLayoutFixture(request);
            boolean printQr = count >= 10;
            var response = new MockHttpServletResponse();
            serviceWithQrCode(request, response, printQr ? qr : null, ignored -> { });
            try (var pdf = Loader.loadPDF(response.getContentAsByteArray())) {
                String text = new PDFTextStripper().getText(pdf);
                assertThat(StringUtils.countMatches(text, "Repeats:3")).isEqualTo(count);
                if (count == 3) {
                    assertThat(text).contains("door");
                }
                if (count == 6) {
                    assertThat(text).contains("2026-05-12");
                }
                for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                    assertThat(assertSignatureClear(pdf, page, pad ? 8 : 4))
                            .hasSize(printQr && page == pdf.getNumberOfPages() ? 1 : 0);
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"PageSize.LETTER, false", "PageSize.LETTER, true",
            "PageSize.HALFLETTER, false", "PageSize.HALFLETTER, true"})
    void shouldFitTheSignerAboveTheReprintAndBesideThePageNumber_whenPrintingOneMedication(
            String paper, boolean longSignature) throws Exception {
        String signer = longSignature
                ? "Dr FAKE-김민준 Élise Łukasz García Fernández de la Cruz\nFamily Medicine Montréal"
                : "Ann Prescriber";
        stubStoredSignature();
        var request = createPreviewRequest();
        request.setPreferredLocales(List.of(java.util.Locale.ENGLISH));
        request.setParameter("rxPageSize", paper);
        providerDao.getProvider("999998").setFirstName(signer);
        providerDao.getProvider("999998").setLastName("");
        request.setParameter("sigDoctorName", "Ignored");
        request.setParameter("rxReprint", "true");
        request.setParameter("origPrintDate", "2026-05-12");
        request.setParameter("numPrints", "2");
        storeLayoutFixture(request);
        var response = new MockHttpServletResponse();
        serviceWithQrCode(request, response, null, ignored -> { });

        try (var pdf = Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(pdf.getNumberOfPages()).isOne();
            assertSignatureClear(pdf, 1, 4);
            List<TextPosition> glyphs = new ArrayList<>();
            String text = new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition glyph) {
                    glyphs.add(glyph);
                    super.processTextPosition(glyph);
                }
            }.getText(pdf);
            assertThat(text).contains("Test prescription", "2026-05-12", "Times Printed: 2");
            // The small reprint annotation is the only six-point text. Check the actual name
            // below the signature line, independently of its copy in the prescriber heading.
            var annotation = glyphs.stream().filter(g -> g.getFontSizeInPt() == 6).toList();
            assertThat(annotation).isNotEmpty();
            float firstLine = annotation.getFirst().getY();
            float signatureLine = glyphs.stream().filter(g -> g.getX() == 20f && g.getUnicode().equals("S"))
                    .findFirst().orElseThrow().getY();
            var name = glyphs.stream().filter(g -> g.getY() > signatureLine && g.getY() < firstLine
                    && g.getX() < 260f).toList();
            assertThat(name.stream().map(TextPosition::getUnicode).collect(java.util.stream.Collectors.joining())
                    .replaceAll("\\s+", "")).isEqualTo(signer.replaceAll("\\s+", ""));
            assertThat(name).allSatisfy(g -> {
                assertThat(g.getX() + g.getWidth()).isLessThanOrEqualTo(254.1f);
                assertThat(g.getY()).isLessThan(firstLine - 6f);
            });
            assertThat(glyphs).anyMatch(g -> "1".equals(g.getUnicode()) && g.getX() > 260f
                    && g.getY() >= annotation.getLast().getY() && g.getY() < pdf.getPage(0).getMediaBox().getHeight());
        }
    }

    @Test
    void shouldWithholdAnUnprintablePrescription_whenTheSignerWouldFillThePage() throws Exception {
        stubStoredSignature();
        var request = createPreviewRequest();
        request.setParameter("rxPageSize", "PageSize.HALFLETTER");
        providerDao.getProvider("999998").setFirstName("FAKE signing clinician\n".repeat(40));
        var response = new MockHttpServletResponse();
        serviceWithQrCode(request, response, null, ignored -> { });
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getContentType()).doesNotContain("application/pdf");
    }

    @Test
    void shouldPrintTheSelectedSiteAddress_whenItBelongsToThePrescriber() throws Exception {
        String previous = CarlosProperties.getInstance().getProperty("multisites");
        stubStoredSignature();
        MockHttpServletRequest request = createPreviewRequest();
        request.setParameter("useSC", "true");
        request.setParameter("scAddress", RxSatelliteClinicAddress.html("Dr A", "North Site", "2 North Ave",
                "Barrie", "ON", "L4M 1A1", "705-555-1111", "705-555-2222", telLabel(request), faxLabel(request)));
        storeLayoutFixture(request);
        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(northSite()));
        var response = new MockHttpServletResponse();
        try {
            CarlosProperties.getInstance().setProperty("multisites", "true");
            serviceWithQrCode(request, response, null, ignored -> { });
            assertThat(response.getStatus()).isEqualTo(200);
            try (var pdf = Loader.loadPDF(response.getContentAsByteArray())) {
                assertThat(new PDFTextStripper().getText(pdf)).contains("North Site", "2 North Ave", "Barrie");
            }
        } finally {
            restoreProperty("multisites", previous);
        }
    }

    @Test
    void shouldKeepPrescriptionText_whenPrintingWithoutSignature() throws Exception {
        stubStoredSignature();
        when(digitalSignatureManager.getDigitalSignatureMetadata(SIGNATURE_ID)).thenReturn(null);
        MockHttpServletRequest request = createPreviewRequest();
        request.setParameter("rx", "Ramipril 10 mg\nQty:30 Repeats:3");
        request.setParameter("additNotes", "Deliver to side door");
        storeLayoutFixture(request);
        var response = new MockHttpServletResponse();
        String comment = CarlosProperties.getInstance().getProperty("DEFAULT_FAX_COVERPAGE_COMMENT");
        try {
            CarlosProperties.getInstance().setProperty("DEFAULT_FAX_COVERPAGE_COMMENT", "");
            serviceWithQrCode(request, response, null, ignored -> { });
        } finally {
            restoreProperty("DEFAULT_FAX_COVERPAGE_COMMENT", comment);
        }
        try (var pdf = Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(new PDFTextStripper().getText(pdf)).contains("Ramipril 10 mg", "Repeats:3", "Deliver to side door");
            assertThat(pdf.getPage(0).getResources().getXObjectNames()).isEmpty();
        }
    }

    private void stubPrescriptionPharmacy() {
        io.github.carlos_emr.carlos.commn.model.PharmacyInfo pharmacy =
                new io.github.carlos_emr.carlos.commn.model.PharmacyInfo();
        pharmacy.setName("Łukasz Nguyễn Pharmacy");
        pharmacy.setAddress("1 Main St");
        pharmacy.setCity("Toronto");
        pharmacy.setProvince("ON");
        pharmacy.setPostalCode("M1M 1M1");
        pharmacy.setPhone1("416-555-0101");
        pharmacy.setFax("4165551212");
        io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao pharmacyInfoDao =
                mock(io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao.class);
        when(pharmacyInfoDao.getPharmacy(7)).thenReturn(pharmacy);
        registerMock(io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao.class, pharmacyInfoDao);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao.class));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"PageSize.A6,false", "PageSize.A6,true", "PageSize.HALFLETTER,false", "PageSize.LETTER,false"})
    void shouldPrintDecodableQrChunksInOrder_acrossPages(String paper, boolean withPharmacy) throws Exception {
        stubStoredSignature();
        String payload = "MSH|Synthetic prescription|\r" + "RXE|Synthetic medication|\r".repeat(100);
        // Letter fits the first full chunk and the short tail, but not two full chunks.
        int chunkSize = paper.equals("PageSize.LETTER") ? 1200 : 600;
        byte[] qr = QrCodeUtils.toMultipleQrCodePngs(payload, ErrorCorrectionLevel.M,
                QrCodeUtils.QrCodesOrientation.VERTICAL, null, chunkSize, 2);
        MockHttpServletRequest request = createPreviewRequest();
        request.setParameter("rxPageSize", paper);
        if (withPharmacy) {
            stubPrescriptionPharmacy();
            request.setParameter("pharmacyInfo", "7");
        }
        var response = new MockHttpServletResponse();
        serviceWithQrCode(request, response, qr, ignored -> { });

        try (var pdf = Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            var renderer = new org.apache.pdfbox.rendering.PDFRenderer(pdf);
            var restored = new StringBuilder();
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                var codes = assertSignatureClear(pdf, page, 4);
                if (codes.isEmpty()) continue;
                // Decode the painted page at printer resolution, not the original embedded PNG.
                BufferedImage sheet = renderer.renderImageWithDPI(page - 1, 288);
                for (Rectangle2D code : codes) {
                    assertThat(code.getWidth()).isGreaterThanOrEqualTo(110);
                    int size = (int) Math.round(code.getWidth() * 4);
                    int[] pixels = sheet.getRGB((int) Math.round(code.getX() * 4),
                            (int) Math.round(code.getY() * 4), size, size, null, 0, size);
                    var source = new com.google.zxing.RGBLuminanceSource(size, size, pixels);
                    var bitmap = new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(source));
                    restored.append(new com.google.zxing.qrcode.QRCodeReader().decode(bitmap).getText());
                }
            }
            assertThat(restored.toString()).isEqualTo(payload);
        }
    }

    @Test
    void shouldLeavePharmacySheetUnsigned_whenFirstMedicationMovesToNextPage() throws Exception {
        stubStoredSignature();
        stubPrescriptionPharmacy();
        var request = createPreviewRequest();
        request.setParameter("rxPageSize", "PageSize.A6");
        request.setParameter("pharmacyInfo", "7");
        request.setParameter("rx", "Synthetic drug\nTake once daily\nWith food\nFor seven days\nQty:7 Repeats:0");
        storeLayoutFixture(request);
        var response = new MockHttpServletResponse();
        serviceWithQrCode(request, response, null, ignored -> { });
        try (var pdf = Loader.loadPDF(response.getContentAsByteArray())) {
            var reader = new PDFTextStripper();
            reader.setEndPage(1);
            assertThat(reader.getText(pdf)).contains("ATTENTION:").doesNotContain("Synthetic drug");
            assertThat(pdf.getPage(0).getResources().getXObjectNames()).isEmpty();
            assertThat(new PDFTextStripper().getText(pdf)).contains("Synthetic drug", "Repeats:0");
            assertSignatureClear(pdf, 2, 4);
        }
    }

    @Test
    void shouldPrintAllMedicationAndDisclaimerLines_whenFooterWouldFillSignedA6Page() throws Exception {
        stubStoredSignature();
        var request = createPreviewRequest();
        request.setParameter("rxPageSize", "PageSize.A6");
        request.setParameter("rx", "Synthetic drug\nTake daily\nQty:30 Repeats:3\n\n".repeat(6));
        storeLayoutFixture(request);
        var response = new MockHttpServletResponse();
        String key = "DEFAULT_FAX_COVERPAGE_COMMENT";
        String previous = CarlosProperties.getInstance().getProperty(key);
        try {
            CarlosProperties.getInstance().setProperty(key, "Confidential\n".repeat(40) + "End of disclaimer");
            serviceWithQrCode(request, response, null, ignored -> { });
        } finally {
            restoreProperty(key, previous);
        }
        try (var pdf = Loader.loadPDF(response.getContentAsByteArray())) {
            String text = new PDFTextStripper().getText(pdf);
            assertThat(StringUtils.countMatches(text, "Repeats:3")).isEqualTo(6);
            assertThat(StringUtils.countMatches(text, "Confidential")).isEqualTo(40);
            assertThat(text).contains("End of disclaimer");
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                PDFTextStripper reader = new PDFTextStripper();
                reader.setStartPage(page);
                reader.setEndPage(page);
                String content = reader.getText(pdf);
                if (content.contains("Confidential") || content.contains("End of disclaimer")) {
                    assertThat(content).doesNotContain("Synthetic drug");
                    assertThat(pdf.getPage(page - 1).getResources().getXObjectNames()).isEmpty();
                } else {
                    assertSignatureClear(pdf, page, 4);
                }
            }
        }
    }

    @Test
    void shouldCenterDisclaimer_whenConfigured() throws Exception {
        stubStoredSignature();
        MockHttpServletRequest request = createPreviewRequest();
        request.setParameter("rxPageSize", "PageSize.LETTER");
        var response = new MockHttpServletResponse();
        String previous = CarlosProperties.getInstance().getProperty("DEFAULT_FAX_COVERPAGE_COMMENT");
        try {
            CarlosProperties.getInstance().setProperty("DEFAULT_FAX_COVERPAGE_COMMENT", "Confidential");
            serviceWithQrCode(request, response, null, ignored -> { });
        } finally {
            restoreProperty("DEFAULT_FAX_COVERPAGE_COMMENT", previous);
        }
        try (var pdf = Loader.loadPDF(response.getContentAsByteArray())) {
            var centers = new ArrayList<Float>();
            new PDFTextStripper() {
                @Override
                protected void writeString(String text, List<TextPosition> glyphs) {
                    if (text.equals("Confidential")) {
                        TextPosition last = glyphs.getLast();
                        centers.add((glyphs.getFirst().getX() + last.getX() + last.getWidth()) / 2);
                    }
                }
            }.getText(pdf);
            assertThat(centers).singleElement().satisfies(center ->
                    assertThat(center).isCloseTo(pdf.getPage(0).getMediaBox().getWidth() / 2, org.assertj.core.data.Offset.offset(1f)));
        }
    }

    /** Inspect painted image bounds as well as glyphs. Covered text still extracts correctly. */
    private static List<Rectangle2D> assertSignatureClear(PDDocument pdf, int page, int signaturePixels) throws IOException {
        List<Rectangle2D> text = new ArrayList<>();
        List<Rectangle2D> signatures = new ArrayList<>();
        List<Rectangle2D> codes = new ArrayList<>();
        PDFTextStripper stripper = new PDFTextStripper() {
            @Override
            protected void processTextPosition(TextPosition glyph) {
                text.add(new Rectangle2D.Float(glyph.getX(), glyph.getY() - glyph.getHeight(),
                        glyph.getWidth(), glyph.getHeight() + 2));
            }

            @Override
            protected void processOperator(Operator op, List<COSBase> args) throws IOException {
                if ("Do".equals(op.getName()) && getResources().getXObject((COSName) args.get(0)) instanceof PDImageXObject image) {
                    var matrix = getGraphicsState().getCurrentTransformationMatrix();
                    float top = getCurrentPage().getMediaBox().getHeight() - matrix.getTranslateY() - matrix.getScaleY();
                    var bounds = new Rectangle2D.Float(matrix.getTranslateX(), top, matrix.getScaleX(), matrix.getScaleY());
                    (image.getWidth() == signaturePixels ? signatures : codes).add(bounds);
                }
                super.processOperator(op, args);
            }
        };
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        stripper.getText(pdf);
        assertThat(signatures).as("signature on page %d", page).hasSize(1);
        Rectangle2D signature = signatures.getFirst();
        assertThat(signature.getMaxY()).isLessThan(pdf.getPage(page - 1).getMediaBox().getHeight());
        assertThat(text).isNotEmpty().noneMatch(signature::intersects);
        assertThat(codes).allMatch(code -> code.getMaxY() < signature.getMinY());
        return codes;
    }

    /** The print path's refusal of a prescription it may not render: a 404 with nothing rendered. */
    private static void assertPrintRefused(MockHttpServletRequest request, MockHttpServletResponse response,
            MockedStatic<PrescriptionQrCodeUIBean> qrCodes) {
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getContentType()).isNotEqualTo("application/pdf");
        assertThat(request.getAttribute(io.github.carlos_emr.carlos.utility.RefusalNotice.KEY_ATTRIBUTE))
                .isEqualTo("error.refusal.prescriptionUnavailable");
        qrCodes.verify(() -> PrescriptionQrCodeUIBean.getReviewedQrCodeImage(any()), never());
    }

    /**
     * A print renders the QR code of the prescription it names, an HL7 message with that patient's identity and
     * medications. Withholding only the signature left the rest of the page rendering for a caller who may not read
     * the patient's prescriptions; the print is refused like a prescription that does not exist.
     */
    @Test
    @DisplayName("should refuse a print of a prescription whose patient the caller may not read")
    void shouldRefusePrint_whenCallerMayNotReadPrescriptionPatient() throws Exception {
        MockHttpServletRequest request = createPreviewRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.READ),
                eq(String.valueOf(DEMOGRAPHIC_NO)))).thenReturn(false);

        serviceWithQrCode(request, response, qrCodes -> assertPrintRefused(request, response, qrCodes));

        verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
    }

    @Test
    @DisplayName("should refuse a print of a prescription whose patient record the caller may not open")
    void shouldRefusePrint_whenPatientRecordIsClosedToCaller() throws Exception {
        MockHttpServletRequest request = createPreviewRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(false);

        serviceWithQrCode(request, response, qrCodes -> assertPrintRefused(request, response, qrCodes));

        verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
    }

    /**
     * A patient directive that closes the patient to the caller surfaces as an exception from the record check.
     * It is a refusal like a closed record, not a server error, so the print answers exactly as for a
     * prescription that does not exist.
     */
    @Test
    @DisplayName("should refuse a print when a patient directive closes the prescription's patient")
    void shouldRefusePrint_whenPatientDirectiveRefusesPatient() throws Exception {
        MockHttpServletRequest request = createPreviewRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO)))
                .thenThrow(new PatientDirectiveException("directive"));

        serviceWithQrCode(request, response, qrCodes -> assertPrintRefused(request, response, qrCodes));

        verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
    }

    /**
     * The QR code used to re-read {@code scriptId} with {@code Integer.parseInt}, so {@code +1} printed
     * prescription 1 although no prescription was loaded or authorized for it.
     */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @ValueSource(strings = {"abc", "+1", "99"})
    @DisplayName("should refuse a print that names no prescription")
    void shouldRefusePrint_whenScriptIdNamesNoPrescription(String scriptId) throws Exception {
        MockHttpServletRequest request = createPreviewRequest();
        request.removeParameter("scriptId");
        if (scriptId != null) {
            request.addParameter("scriptId", scriptId);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();

        serviceWithQrCode(request, response, qrCodes -> assertPrintRefused(request, response, qrCodes));
    }

    private void reviewRows(MockHttpServletRequest request) {
        var record = prescriptionDao.find(SCRIPT_ID);
        var lines = new RxPrescriptionData().getPrescriptionsByScriptNo(SCRIPT_ID, DEMOGRAPHIC_NO);
        request.setParameter("previewReview", RxPreviewSnapshot.printReview(record, lines));
        request.setParameter("previewMedication", RxPrescriptionData.getFullOutLine(RECORD_DRUG_LINE));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseOldPreview_whenCorrectionArchivesUnchangedDrugText(boolean fax) throws Exception {
        stubStoredSignature();
        var request = fax ? createFaxRequest() : createPreviewRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        request.setParameter("previewSignatureId", String.valueOf(SIGNATURE_ID));
        request.setParameter("previewCommentHash", RxSourceVersionValidator.commentDigest(null));
        request.setParameter("previewMedication", RxPrescriptionData.getFullOutLine(RECORD_DRUG_LINE));
        var record = prescriptionDao.find(SCRIPT_ID);
        Drug original = drugRow(5, RECORD_DRUG_LINE);
        original.setRowVersion(1L);
        stubRecordDrugs(record, original);
        reviewRows(request);

        original.setArchived(true);
        original.setArchivedReason(Drug.REPRESCRIBED);
        original.setRowVersion(2L);
        var response = new MockHttpServletResponse();
        serviceAs(new FrmCustomedPDFServlet(), request, response, providerSession("999998", "Ann", "Prescriber"));

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        if (fax) {
            assertThat(response.getContentAsString()).contains("data-stale-preview");
            verifyFaxWasNotQueued();
        } else {
            assertThat(response.getContentType()).startsWith("text/plain");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"same", "unsigned", "changed", "added", "removed", "missing"})
    void shouldPrintCarlosRxPdf_onlyWithReviewedSignature(String scenario) throws Exception {
        var request = createPreviewRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        var response = new MockHttpServletResponse();
        stubStoredSignature();
        reviewRows(request);
        var record = prescriptionDao.find(SCRIPT_ID);
        int original = record.getDigitalSignatureId();
        if (scenario.equals("unsigned") || scenario.equals("removed")) record.setDigitalSignatureId(null);
        if (!scenario.equals("missing")) {
            request.setParameter("previewSignatureId", switch (scenario) {
                case "unsigned", "added" -> "";
                case "changed" -> Integer.toString(original + 1);
                default -> Integer.toString(original);
            });
        }
        serviceWithQrCode(request, response, qrCodes -> {
            if (scenario.equals("same") || scenario.equals("unsigned")) {
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
                assertThat(response.getContentType()).isEqualTo("application/pdf");
            } else {
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
                qrCodes.verifyNoInteractions();
            }
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "enteredInError", Drug.DELETED, Drug.PRESCRIBING_ERROR, "cds:Nullified"})
    void shouldRefuseHalfLetterPrint_whenAnOrderHasBeenVoidedSincePreview(String change) throws Exception {
        stubStoredSignature();
        var request = createPreviewRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        reviewRows(request);
        request.setParameter("previewSignatureId", String.valueOf(SIGNATURE_ID));
        var record = prescriptionDao.find(SCRIPT_ID);
        if ("missing".equals(change)) {
            stubRecordDrugs(record);
        } else {
            Drug corrected = drugRow(6, SECOND_DRUG_LINE);
            corrected.setArchived(true);
            corrected.setArchivedReason(change);
            stubRecordDrugs(record, drugRow(5, RECORD_DRUG_LINE), corrected);
        }
        var response = new MockHttpServletResponse();
        serviceWithQrCode(request, response, qrCodes -> {
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            assertThat(response.getContentType()).startsWith("text/plain");
            assertThat(new String(response.getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8)).doesNotContain(RECORD_DRUG_LINE, SECOND_DRUG_LINE);
            qrCodes.verifyNoInteractions();
        });
    }

    @Test
    void shouldReportPrintFailure_whenRequestedQrCodeCannotBeGenerated() throws Exception {
        stubStoredSignature();
        var response = new MockHttpServletResponse();
        serviceWithQrCode(createPreviewRequest(), response, true, null, qrCodes -> {
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertThat(response.getContentType()).startsWith("text/html");
        });
    }

    @ParameterizedTest
    @CsvSource({"true, true", "true, false", "false, true", "false, false"})
    void shouldOnlyPrintNotesThatMatchTheCarlosRxPreview(boolean changed, boolean qrEnabled) throws Exception {
        stubStoredSignature();
        Prescription reviewed = prescriptionDao.find(SCRIPT_ID);
        reviewed.setComments("First line\nSecond line");
        var request = createPreviewRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        reviewRows(request);
        request.setParameter("previewSignatureId", String.valueOf(SIGNATURE_ID));
        request.setParameter("additNotes", changed ? "Old version" : "First line\r\nSecond line");
        var response = new MockHttpServletResponse();
        serviceWithQrCode(request, response, qrEnabled, tinyPng(), qrCodes -> {
            if (changed) {
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
                assertThat(response.getContentType()).startsWith("text/plain");
                qrCodes.verify(() -> PrescriptionQrCodeUIBean.getReviewedQrCodeImage(any()), never());
            } else {
                assertThat(response.getContentType()).isEqualTo("application/pdf");
                qrCodes.verify(() -> PrescriptionQrCodeUIBean.getReviewedQrCodeImage(reviewed),
                        org.mockito.Mockito.times(qrEnabled ? 1 : 0));
            }
        });
    }

    @Test
    @DisplayName("should print a prescription with its QR code for a caller who may read its patient")
    void shouldPrintPrescription_whenCallerMayReadPrescriptionPatient() throws Exception {
        MockHttpServletRequest request = createPreviewRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();

        serviceWithQrCode(request, response, qrCodes -> {
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            Prescription reviewed = prescriptionDao.find(SCRIPT_ID);
            qrCodes.verify(() -> PrescriptionQrCodeUIBean.getReviewedQrCodeImage(reviewed));
        });

        verify(securityInfoManager).isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO));
    }

    /**
     * A fax renders the same page, so it too needs the record of the prescription's patient open to the caller.
     * It answers exactly as for a script that does not exist, which keeps the wording from telling them apart.
     */
    @Test
    @DisplayName("should refuse a fax of a prescription whose patient record the caller may not open")
    void shouldRefuseFax_whenPatientRecordIsClosedToCaller(@TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(false);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            serviceAs(servlet, request, response, loggedInInfo);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString()).contains("fax-failure").contains("not signed");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
            verifyFaxWasNotQueued();
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    private static final String RECORD_DRUG_LINE = "Amoxicillin 500 mg capsule\n1 cap PO TID x 7 days";
    private static final String SECOND_DRUG_LINE = "Ibuprofen 400 mg tablet\n1 tab PO q6h PRN pain";

    /** A persisted drugs row of script {@value #SCRIPT_ID} whose full out line is {@code special}. */
    private static Drug drugRow(int id, String special) {
        Drug drug = new Drug();
        drug.setId(id);
        drug.setScriptNo(SCRIPT_ID);
        drug.setDemographicId(DEMOGRAPHIC_NO);
        drug.setProviderNo("999998");
        drug.setSpecial(special);
        return drug;
    }

    /** Makes the record of script {@value #SCRIPT_ID} carry the given drug rows. */
    private void stubRecordDrugs(Prescription prescription, Drug... drugs) {
        List<Object[]> pairs = new java.util.ArrayList<>();
        for (Drug drug : drugs) {
            pairs.add(new Object[] {drug, prescription});
        }
        when(drugDao.findDrugsAndPrescriptionsByScriptNumber(SCRIPT_ID, DEMOGRAPHIC_NO)).thenReturn(pairs);
    }

    /**
     * Makes script {@value #SCRIPT_ID} carry stored signature {@value #SIGNATURE_ID} for patient
     * {@value #DEMOGRAPHIC_NO}, readable by a caller with {@code _rx} read privilege. Fax requests
     * need this: the servlet refuses to fax an unsigned prescription.
     */
    private void stubStoredSignature() throws Exception {
        stubStoredSignature("999998");
    }

    /**
     * As {@link #stubStoredSignature()}, but the persisted row records {@code prescriberNo} as its
     * prescriber — used to separate the signing caller from the provider who wrote the script.
     */
    private void stubStoredSignature(String prescriberNo) throws Exception {
        Prescription prescription = new Prescription();
        org.springframework.test.util.ReflectionTestUtils.setField(prescription, "id", SCRIPT_ID);
        prescription.setDemographicId(DEMOGRAPHIC_NO);
        prescription.setProviderNo(prescriberNo);
        prescription.setDigitalSignatureId(SIGNATURE_ID);
        when(prescriptionDao.find(SCRIPT_ID)).thenReturn(prescription);
        // The record has one drug, so a fax has something legitimate to render.
        stubRecordDrugs(prescription, drugRow(5, RECORD_DRUG_LINE));

        DigitalSignature metadata = new DigitalSignature();
        metadata.setProviderNo(prescriberNo);
        metadata.setDemographicId(DEMOGRAPHIC_NO);
        metadata.setModuleType(ModuleType.PRESCRIPTION);
        when(digitalSignatureManager.getDigitalSignatureMetadata(SIGNATURE_ID)).thenReturn(metadata);

        DigitalSignature signature = new DigitalSignature();
        signature.setProviderNo(prescriberNo);
        signature.setDemographicId(DEMOGRAPHIC_NO);
        signature.setModuleType(ModuleType.PRESCRIPTION);
        signature.setSignatureImage(tinyPng());
        when(digitalSignatureManager.getDigitalSignature(SIGNATURE_ID)).thenReturn(signature);

        // Grant both READ and WRITE for the patient; the fax path requires WRITE, a preview READ.
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), anyString(), eq(String.valueOf(DEMOGRAPHIC_NO))))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_fax"), eq(SecurityInfoManager.WRITE), eq(String.valueOf(DEMOGRAPHIC_NO))))
                .thenReturn(true);
        // The fax also heads the page with the demographic record, so faxing needs _demographic READ.
        when(securityInfoManager.hasPrivilege(any(), eq("_demographic"), eq(SecurityInfoManager.READ), eq(String.valueOf(DEMOGRAPHIC_NO))))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_fax"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(true);
        // Both paths render only a prescription whose patient record the caller may open.
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(true);
    }

    private void stubActiveFaxConfig() {
        FaxConfig config = new FaxConfig();
        config.setProviderType(FaxConfig.ProviderType.SRFAX);
        config.setFaxNumber("4165553434");
        config.setFaxUser("fax-user");
        config.setSenderEmail("fax@example.invalid");
        config.setActive(true);
        when(faxConfigDao.getActiveConfigByNumber("4165553434")).thenReturn(config);
    }

    private void verifyFaxWasNotQueued() {
        verify(faxManager, never()).persistAndLogFaxJob(
                any(), any(), any(), anyInt());
    }

    private void serviceAs(FrmCustomedPDFServlet servlet, MockHttpServletRequest request,
            MockHttpServletResponse response, LoggedInInfo loggedInInfo) throws Exception {
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
                MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);
            servlet.service(request, response);
        }
    }

    /** Legacy pad paths must no longer be accepted as signature references. */
    private static Path padFileFor(String providerNo) {
        // providerNo + a 13-digit timestamp, the exact shape the servlet accepts.
        return Path.of(System.getProperty("java.io.tmpdir"), "signature_" + providerNo + System.currentTimeMillis() + ".jpg");
    }

    /** A decodable PNG that is distinct from {@link #tinyPng()} so byte assertions can tell them apart. */
    private static byte[] otherPng() throws Exception {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        g.setColor(java.awt.Color.RED);
        g.fillRect(0, 0, 8, 8);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static byte[] tinyPng() throws Exception {
        BufferedImage image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @Test
    @DisplayName("should return server error when document directory is invalid")
    void shouldReturnServerError_whenDocumentDirectoryIsInvalid() throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", " ");

            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertThat(response.getContentAsString()).contains("Unable to generate fax");
            verify(faxConfigDao).getActiveConfigByNumber("4165553434");
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "changed", "another copy", "different duplicate", "enteredInError",
            Drug.DELETED, Drug.PRESCRIBING_ERROR, "cds:Nullified"})
    void shouldRequireFreshCarlosRxReview_whenMedicationLinesChange(String change) throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        stubStoredSignature();
        reviewRows(request);
        Prescription record = prescriptionDao.find(SCRIPT_ID);
        request.setParameter("previewCommentHash", RxSourceVersionValidator.commentDigest(record.getComments()));
        request.setParameter("previewSignatureId", String.valueOf(record.getDigitalSignatureId()));
        String original = RxPrescriptionData.getFullOutLine(RECORD_DRUG_LINE);
        if ("missing".equals(change)) request.removeParameter("previewMedication");
        else request.setParameter("previewMedication", original);
        if ("changed".equals(change)) {
            stubRecordDrugs(record, drugRow(5, SECOND_DRUG_LINE));
        } else if ("another copy".equals(change)) {
            stubRecordDrugs(record, drugRow(5, RECORD_DRUG_LINE), drugRow(6, RECORD_DRUG_LINE));
        } else if ("different duplicate".equals(change)) {
            request.addParameter("previewMedication", original);
            stubRecordDrugs(record, drugRow(5, RECORD_DRUG_LINE), drugRow(6, SECOND_DRUG_LINE));
        } else if (!"missing".equals(change)) {
            Drug voided = drugRow(6, SECOND_DRUG_LINE);
            voided.setArchived(true);
            voided.setArchivedReason(change);
            request.addParameter("previewMedication", RxPrescriptionData.getFullOutLine(SECOND_DRUG_LINE));
            stubRecordDrugs(record, drugRow(5, RECORD_DRUG_LINE), voided);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(caller.getLoggedInProviderNo()).thenReturn("999998");

        serviceAs(new FrmCustomedPDFServlet(), request, response, caller);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getContentAsString()).contains("fax-failure", "data-stale-preview")
                .doesNotContain("Amoxicillin", "Ibuprofen");
        verifyFaxWasNotQueued();
    }

    @Test
    void shouldKeepEveryReviewedLineInOrder_whenTheRecordHasLegitimateDuplicates() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        stubStoredSignature();
        stubRecordDrugs(prescriptionDao.find(SCRIPT_ID), drugRow(5, RECORD_DRUG_LINE),
                drugRow(6, SECOND_DRUG_LINE), drugRow(7, RECORD_DRUG_LINE));
        reviewRows(request);
        String original = RxPrescriptionData.getFullOutLine(RECORD_DRUG_LINE);
        request.setParameter("previewMedication", new String[]{RxPrescriptionData.getFullOutLine(SECOND_DRUG_LINE),
                original, original});

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        assertThat(bound.getParameter("rx")).containsSubsequence(SECOND_DRUG_LINE, RECORD_DRUG_LINE, RECORD_DRUG_LINE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"changed notes", "missing notes", "changed signature", "missing signature"})
    @DisplayName("CARLOS Rx refuses a fax when the preview notes or signature changed or were never confirmed")
    void shouldRefuseFax_whenCarlosRxPreviewIsUnconfirmed(String mismatch) throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        stubStoredSignature();
        reviewRows(request);
        request.setParameter("previewMedication", RxPrescriptionData.getFullOutLine(RECORD_DRUG_LINE));
        if (!mismatch.equals("missing notes")) {
            request.setParameter("previewCommentHash", RxSourceVersionValidator.commentDigest(
                    mismatch.equals("changed notes") ? "First note" : "Updated in another window"));
        }
        if (!mismatch.equals("missing signature")) {
            int id = prescriptionDao.find(SCRIPT_ID).getDigitalSignatureId();
            request.setParameter("previewSignatureId", Integer.toString(mismatch.equals("changed signature") ? id + 1 : id));
        }
        prescriptionDao.find(SCRIPT_ID).setComments("Updated in another window");
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        serviceAs(new FrmCustomedPDFServlet(), request, response, loggedInInfo);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getContentAsString()).contains("fax-failure", "data-stale-preview")
                .doesNotContain("Updated in another window");
        verifyFaxWasNotQueued();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "false, /form/createcustomedpdf", "true, /form/createcustomedpdf", "false, /carlosrx/createcustomedpdf"
    })
    @DisplayName("should write fax files when configured directories are valid")
    void shouldWriteValidatedFaxFiles_whenConfiguredDirectoriesAreValid(boolean omitPharmacyName, String path, @TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        MockHttpServletRequest request = createFaxRequest();
        request.setServletPath(path);
        if (omitPharmacyName) request.removeParameter("pharmaName");
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        if (path.startsWith("/carlosrx/")) {
            reviewRows(request);
            prescriptionDao.find(SCRIPT_ID).setComments("Confirmed note");
            request.setParameter("previewSignatureId", String.valueOf(prescriptionDao.find(SCRIPT_ID).getDigitalSignatureId()));
            request.setParameter("previewCommentHash", RxSourceVersionValidator.commentDigest("Confirmed note"));
            request.setParameter("previewMedication", RxPrescriptionData.getFullOutLine(RECORD_DRUG_LINE));
        }
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());

            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString()).contains("fax-success").doesNotContain("<p>null (");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).exists();
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).exists();
            assertThat(faxDir.resolve("prescription_rx-123.txt")).hasContent(SRFAX_DESTINATION);
            verify(faxConfigDao).getActiveConfigByNumber("4165553434");
            ArgumentCaptor<FaxJob> faxJobCaptor = ArgumentCaptor.forClass(FaxJob.class);
            verify(faxManager).persistAndLogFaxJob(any(), faxJobCaptor.capture(), eq(TransactionType.RX), eq(SCRIPT_ID));
            assertThat(response.getContentAsString()).contains("data-queued-at='" + faxJobCaptor.getValue().getStamp().toInstant() + "'");
            assertThat(faxJobCaptor.getValue().getDemographicNo()).isEqualTo(DEMOGRAPHIC_NO);
            assertThat(faxJobCaptor.getValue().getDestination()).isEqualTo(SRFAX_DESTINATION);
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(nullValues = "NULL", value = {
            "PageSize.LETTER, en, 416-555-0101, 416-555-0102, Tel: 416-555-0101 416-555-0102",
            "PageSize.LETTER, en, NULL, 416-555-0102, Tel: 416-555-0102",
            "PageSize.LETTER, en, '  ', NULL, NULL",
            "PageSize.A4, fr, 416-555-0101, 416-555-0102, Téléphone: 416-555-0101 416-555-0102",
            "PageSize.LETTER, en, WWWWWWWWWWWWWWWWWWWW, WWWWWWWWWWWWWWWWWWWW, Tel: WWWWWWWWWWWWWWWWWWWW WWWWWWWWWWWWWWWWWWWW",
            "PageSize.A4, fr, WWWWWWWWWWWWWWWWWWWW, WWWWWWWWWWWWWWWWWWWW, Téléphone: WWWWWWWWWWWWWWWWWWWW WWWWWWWWWWWWWWWWWWWW",
            "PageSize.A6, fr, 416-555-0101, 416-555-0102, Téléphone: 416-555-0101 416-555-0102",
            "PageSize.HALFLETTER, en, 416-555-0101, 416-555-0102, Tel: 416-555-0101 416-555-0102"})
    @DisplayName("should print the pharmacy phone numbers labelled in the Rx PDF, and never null")
    void shouldPrintLabelledPharmacyPhones_inRxPdfPharmacyBlock(String paper, String language, String phone1, String phone2, String expectedTelLine,
                                                               @TempDir Path tempDir) throws Exception {
        // Issue #3974: the pharmacy block printed getPhone1() bare, never printed phone2, and wrote
        // a null item when phone1 was absent. It now prints "Tel: <phone1 phone2>" or no line.
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        io.github.carlos_emr.carlos.commn.model.PharmacyInfo pharmacy =
                new io.github.carlos_emr.carlos.commn.model.PharmacyInfo();
        pharmacy.setName("Łukasz Nguyễn Pharmacy");
        // The no-phone case also drops the street line, so the skip of an absent field is exercised.
        pharmacy.setAddress(expectedTelLine == null ? null : "1 Main St");
        pharmacy.setCity(expectedTelLine == null ? null : "Toronto");
        pharmacy.setProvince(null);
        pharmacy.setPostalCode("  ");
        pharmacy.setPhone1(phone1);
        pharmacy.setPhone2(phone2);
        pharmacy.setFax("4165551212");
        io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao pharmacyInfoDao =
                mock(io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao.class);
        when(pharmacyInfoDao.getPharmacy(7)).thenReturn(pharmacy);
        registerMock(io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao.class, pharmacyInfoDao);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao.class));
        MockHttpServletRequest request = createFaxRequest();
        request.addParameter("pharmacyInfo", "7");
        request.addParameter("rxPageSize", paper);
        request.setPreferredLocales("fr".equals(language)
                ? List.of(java.util.Locale.GERMANY, java.util.Locale.FRENCH)
                : List.of(java.util.Locale.ENGLISH));
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        boolean narrow = paper.equals("PageSize.A6") || paper.equals("PageSize.HALFLETTER");
        if (narrow) {
            demographicManager.getDemographic(null, DEMOGRAPHIC_NO).setAddress(
                    "123 Long Residential Avenue Building Three Apartment Twenty Four");
        }
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());

            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));
            servlet.service(request, response);

            assertThat(response.getContentAsString()).contains("fax-success");
            String pdfText;
            try (org.apache.pdfbox.pdmodel.PDDocument pdf = org.apache.pdfbox.Loader.loadPDF(
                    documentDir.resolve("prescription_rx-123.pdf").toFile())) {
                float[] headerPositions = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
                pdfText = new org.apache.pdfbox.text.PDFTextStripper() {
                    @Override
                    protected void writeString(String text, List<org.apache.pdfbox.text.TextPosition> positions)
                            throws java.io.IOException {
                        if (!positions.isEmpty()) {
                            float top = (float) positions.stream().mapToDouble(
                                    position -> position.getYDirAdj() - position.getHeightDir()).min().orElseThrow();
                            float bottom = (float) positions.stream().mapToDouble(
                                    org.apache.pdfbox.text.TextPosition::getYDirAdj).max().orElseThrow();
                            if (text.contains("1234567890")) headerPositions[0] = bottom;
                            if (text.contains("ATTENTION:")) headerPositions[1] = top;
                            if (text.contains("416-555-1212")) headerPositions[2] = bottom;
                            if (text.contains("Amoxicillin")) headerPositions[3] = top;
                        }
                        super.writeString(text, positions);
                    }

                    @Override
                    protected void processTextPosition(org.apache.pdfbox.text.TextPosition text) {
                        if (text.getDir() == 0) {
                            assertThat(text.getXDirAdj() + text.getWidthDirAdj())
                                    .as("glyph %s at y=%s stays inside the right page margin", text.getUnicode(), text.getYDirAdj())
                                    .isLessThanOrEqualTo(pdf.getPage(0).getMediaBox().getWidth() - 12f);
                        }
                        super.processTextPosition(text);
                    }
                }.getText(pdf);
                if (narrow) {
                    for (float position : headerPositions) {
                        assertThat(Float.isFinite(position)).as("patient, pharmacy and drug text position exists").isTrue();
                    }
                    assertThat(headerPositions[1]).as("pharmacy starts below the complete patient header")
                            .isGreaterThan(headerPositions[0]);
                    assertThat(headerPositions[3]).as("drug text starts below the complete pharmacy block")
                            .isGreaterThan(headerPositions[2]);
                }
            }
            if ("fr".equals(language)) assertThat(pdfText).doesNotContain("Tel:");
            assertThat(pdfText).doesNotContain("Toronto,", ", ,");
            assertThat(pdfText).contains("ATTENTION:").contains("Łukasz Nguyễn Pharmacy").contains("416-555-1212");
            assertThat(pdfText).doesNotContainIgnoringCase("null");
            String disclaimer = CarlosProperties.getInstance().getProperty("DEFAULT_FAX_COVERPAGE_COMMENT", "");
            assertThat(pdfText.replaceAll("\\s+", " "))
                    .contains(disclaimer.replaceAll("\\s+", " "));
            // The prescriber heading carries its own "Tel: <clinic phone>" line, so the pharmacy
            // assertions are on the pharmacy's numbers and on a dangling label, not on "Tel:" itself.
            assertThat(pdfText.lines().map(String::strip)).noneMatch("Tel:"::equals);
            if (expectedTelLine == null) {
                assertThat(pdfText).doesNotContain("416-555-01");
            } else {
                // Not preceded by a word character or a dot, so an unresolved message key such as
                // "RxPreview.msgTel: ..." cannot pass for the "Tel: ..." label.
                assertThat(pdfText.replaceAll("\\s+", ""))
                        .contains(expectedTelLine.replaceAll("\\s+", ""));
                assertThat(pdfText).doesNotContain("RxPreview.msgTel");
            }
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PageSize.A6", "PageSize.HALFLETTER"})
    @DisplayName("should place the narrow-page pharmacy block below a full patient heading and above the drugs")
    void shouldPlacePharmacyBelowPatientHeading_onNarrowPaper(String paper, @TempDir Path tempDir) throws Exception {
        // A full patient heading (date, name, DOB, address, city, phone, HIN) runs past the
        // pharmacy block's historical fixed position on A6/half-letter; the block must follow
        // the measured heading and the prescription body must start beneath the block.
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        stubPrescriptionPharmacy();
        MockHttpServletRequest request = createFaxRequest();
        request.addParameter("pharmacyInfo", "7");
        request.addParameter("rxPageSize", paper);
        request.addParameter("showPatientDOB", "true");
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());

            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));
            servlet.service(request, response);

            assertThat(response.getContentAsString()).contains("fax-success");
            // Each run of horizontal text with its top and bottom, measured down from the page top.
            List<Object[]> runs = new java.util.ArrayList<>();
            try (org.apache.pdfbox.pdmodel.PDDocument pdf = org.apache.pdfbox.Loader.loadPDF(
                    documentDir.resolve("prescription_rx-123.pdf").toFile())) {
                new org.apache.pdfbox.text.PDFTextStripper() {
                    @Override
                    protected void writeString(String text, List<org.apache.pdfbox.text.TextPosition> positions) {
                        List<org.apache.pdfbox.text.TextPosition> horizontal =
                                positions.stream().filter(position -> position.getDir() == 0).toList();
                        if (!horizontal.isEmpty()) {
                            double top = horizontal.stream().mapToDouble(p -> p.getYDirAdj() - p.getHeightDir()).min().orElseThrow();
                            double bottom = horizontal.stream().mapToDouble(org.apache.pdfbox.text.TextPosition::getYDirAdj).max().orElseThrow();
                            runs.add(new Object[] {text.strip(), top, bottom});
                        }
                    }
                }.getText(pdf);
            }
            double hinBottom = bottomOf(runs, "1234567890");
            double attentionTop = topOf(runs, "ATTENTION:");
            double pharmacyFaxBottom = bottomOf(runs, "416-555-1212");
            double drugTop = topOf(runs, "Amoxicillin 500 mg capsule");
            assertThat(attentionTop).as("pharmacy block starts below the patient HIN line").isGreaterThan(hinBottom);
            assertThat(drugTop).as("prescription body starts below the pharmacy block").isGreaterThan(pharmacyFaxBottom);
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PageSize.LETTER", "PageSize.A4", "PageSize.HALFLETTER", "PageSize.A6"})
    @DisplayName("should start the drugs below a patient heading that is taller than usual")
    void shouldStartDrugsBelowPatientHeading_whenNoPharmacyIsPrinted(String paper, @TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        MockHttpServletRequest request = createFaxRequest();
        request.addParameter("rxPageSize", paper);
        request.addParameter("showPatientDOB", "true");
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        // The heading needs one line more when the address wraps.
        demographicManager.getDemographic(null, DEMOGRAPHIC_NO)
                .setAddress("FAKE Unit 1204, Building North, 98765 Long Example Boulevard West");
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());

            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));
            servlet.service(request, response);

            assertThat(response.getContentAsString()).contains("fax-success");
            // Each run of text with its top and bottom, measured down from the page top.
            List<Object[]> runs = new java.util.ArrayList<>();
            try (org.apache.pdfbox.pdmodel.PDDocument pdf = org.apache.pdfbox.Loader.loadPDF(
                    documentDir.resolve("prescription_rx-123.pdf").toFile())) {
                new org.apache.pdfbox.text.PDFTextStripper() {
                    @Override
                    protected void writeString(String text, List<org.apache.pdfbox.text.TextPosition> positions) {
                        var first = positions.get(0);
                        double top = first.getYDirAdj() - first.getHeightDir();
                        runs.add(new Object[] {text.strip(), top, (double) first.getYDirAdj()});
                    }
                }.getText(pdf);
            }
            double hinBottom = bottomOf(runs, "1234567890");
            assertThat(topOf(runs, "Amoxicillin 500 mg capsule"))
                    .as("first drug starts below the patient's health number").isGreaterThan(hinBottom);
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    private static double topOf(List<Object[]> runs, String fragment) {
        return runs.stream().filter(run -> ((String) run[0]).contains(fragment))
                .mapToDouble(run -> (double) run[1]).findFirst()
                .orElseThrow(() -> new AssertionError("PDF text not found: " + fragment));
    }

    private static double bottomOf(List<Object[]> runs, String fragment) {
        return runs.stream().filter(run -> ((String) run[0]).contains(fragment))
                .mapToDouble(run -> (double) run[2]).findFirst()
                .orElseThrow(() -> new AssertionError("PDF text not found: " + fragment));
    }

    @ParameterizedTest
    @ValueSource(strings = {"document", "missing-file", "io", "runtime"})
    @DisplayName("should report a definite fax failure when PDF generation fails before persistence")
    void shouldReportDefiniteFaxFailure_whenPdfGenerationFails(String failureType) throws Exception {
        Exception failure = switch (failureType) {
            case "document" -> new DocumentException("fixture rendering failure");
            case "missing-file" -> new java.io.FileNotFoundException("fixture missing file");
            case "io" -> new java.io.IOException("fixture read failure");
            default -> new IllegalStateException("fixture rendering state");
        };
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class);
             MockedStatic<PdfWriter> pdfWriterMock = mockStatic(PdfWriter.class)) {
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            pdfWriterMock.when(() -> PdfWriter.getInstance(any(), any())).thenAnswer(invocation -> { throw failure; });
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertThat(response.getContentAsString()).contains("fax-failure")
                    .doesNotContain("fax-uncertain", "fax-success", "fixture");
            verifyFaxWasNotQueued();
            verify(faxConfigDao, never()).getActiveConfigByNumber(anyString());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"prescription", "privilege", "binding", "config"})
    @DisplayName("should report definite failure for pre-persistence record preparation exceptions")
    void shouldReportDefiniteFaxFailure_whenRecordPreparationFails(String stage) throws Exception {
        stubStoredSignature();
        stubRecordDemographic();
        IllegalStateException failure = new IllegalStateException("fixture private diagnostic");
        if ("prescription".equals(stage)) {
            when(prescriptionDao.find(SCRIPT_ID)).thenThrow(failure);
        } else if ("privilege".equals(stage)) {
            when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.READ), eq(String.valueOf(DEMOGRAPHIC_NO))))
                    .thenThrow(failure);
        } else if ("binding".equals(stage)) {
            when(demographicManager.getDemographic(any(), eq(DEMOGRAPHIC_NO))).thenThrow(failure);
        } else {
            when(faxConfigDao.getActiveConfigByNumber(anyString())).thenThrow(failure);
        }
        FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
        servlet.init(new MockServletConfig(new MockServletContext()));
        MockHttpServletResponse response = new MockHttpServletResponse();
        serviceAs(servlet, createFaxRequest(), response, mock(LoggedInInfo.class));
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).contains("fax-failure")
                .doesNotContain("fax-uncertain", "fax-success", "fixture", "private diagnostic");
        verifyFaxWasNotQueued();
        if (!"config".equals(stage)) {
            verify(faxConfigDao, never()).getActiveConfigByNumber(anyString());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should reserve spool artifacts before publishing the sender-visible document")
    void shouldReserveSpoolArtifacts_whenPublishingDocument(boolean sharedDirectory, @TempDir Path tempDir) throws Exception {
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = sharedDirectory ? documentDir : Files.createDirectory(tempDir.resolve("fax"));
        Path documentPdf = documentDir.resolve("prescription_rx-123.pdf");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream() {
            @Override
            public synchronized void writeTo(java.io.OutputStream output) throws java.io.IOException {
                // Observe the publication boundary itself, not just final cleanup. The
                // background sender can open DOCUMENT_DIR as soon as this path exists.
                if (Files.exists(documentPdf)) {
                    assertThat(faxDir.resolve("prescription_rx-123.txt")).hasContent(SRFAX_DESTINATION);
                    assertThat(faxDir.resolve("prescription_rx-123.pdf")).exists();
                }
                super.writeTo(output);
            }
        };
        bytes.write("test pdf".getBytes(StandardCharsets.UTF_8));
        try {
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(new FrmCustomedPDFServlet(),
                    "prepareValidatedFaxFiles", documentDir.toString(), "rx-123", "prescription_rx-123.pdf",
                    SRFAX_DESTINATION, bytes);
            assertThat(documentPdf).hasContent("test pdf");
        } finally {
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should not republish a filename when existing fax ownership cannot be ruled out")
    void shouldRejectPublication_whenFaxOwnershipIsExistingOrUnknown(boolean lookupFails, @TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        if (lookupFails) {
            when(faxJobDao.findByFileName("prescription_rx-123.pdf"))
                    .thenThrow(new IllegalStateException("fixture lookup failure"));
        } else {
            FaxJob existing = new FaxJob();
            existing.setFile_name("prescription_rx-123.pdf");
            existing.setStatus(FaxJob.STATUS.WAITING);
            when(faxJobDao.findByFileName("prescription_rx-123.pdf")).thenReturn(List.of(existing));
        }
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));
            MockHttpServletResponse response = new MockHttpServletResponse();
            serviceAs(servlet, createFaxRequest(), response, loggedInInfo);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            assertThat(response.getContentAsString()).contains("fax-uncertain")
                    .doesNotContain("fax-failure", "fax-success", "fixture");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            assertThat(faxDir.resolve("prescription_rx-123.txt")).doesNotExist();
            verifyFaxWasNotQueued();
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @Test
    @DisplayName("should reject a fax identifier collision without reusing the existing prescription PDF")
    void shouldRejectFax_whenDocumentFileAlreadyExists(@TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        Path existingPdf = documentDir.resolve("prescription_rx-123.pdf");
        Files.writeString(existingPdf, "existing pdf", StandardCharsets.UTF_8);
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());

            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            assertThat(response.getContentAsString()).contains("fax-uncertain")
                    .doesNotContain("fax-failure", "fax-success");
            assertThat(existingPdf).hasContent("existing pdf");
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            assertThat(faxDir.resolve("prescription_rx-123.txt")).doesNotExist();
            verify(faxConfigDao).getActiveConfigByNumber("4165553434");
            verifyFaxWasNotQueued();
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @Test
    @DisplayName("should reject an existing spool PDF without reusing or changing it")
    void shouldRejectFax_whenSpoolPdfAlreadyExists(@TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        Path existingSpoolPdf = faxDir.resolve("prescription_rx-123.pdf");
        Files.writeString(existingSpoolPdf, "existing spool pdf", StandardCharsets.UTF_8);
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            serviceAs(servlet, request, response, loggedInInfo);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            assertThat(response.getContentAsString()).contains("fax-uncertain")
                    .doesNotContain("fax-failure", "fax-success");
            assertThat(existingSpoolPdf).hasContent("existing spool pdf");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            assertThat(faxDir.resolve("prescription_rx-123.txt")).doesNotExist();
            verifyFaxWasNotQueued();
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @Test
    @DisplayName("should reject an existing tracking file without truncating it")
    void shouldRejectFax_whenTrackingFileAlreadyExists(@TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        Path existingTrackingFile = faxDir.resolve("prescription_rx-123.txt");
        Files.writeString(existingTrackingFile, "9055550100", StandardCharsets.UTF_8);
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            serviceAs(servlet, request, response, loggedInInfo);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            assertThat(response.getContentAsString()).contains("fax-uncertain")
                    .doesNotContain("fax-failure", "fax-success");
            assertThat(existingTrackingFile).hasContent("9055550100");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            verifyFaxWasNotQueued();
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @Test
    @DisplayName("should validate the spool directory before creating the document PDF")
    void shouldLeaveNoDocument_whenFaxDirectoryIsInvalid(@TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", " ");
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            serviceAs(servlet, request, response, loggedInInfo);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertThat(response.getContentAsString()).contains("fax-failure").contains("Unable to generate fax");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            verifyFaxWasNotQueued();
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @Test
    @DisplayName("should preserve uncertainty until an operator clears a tracking path collision")
    void shouldReportUncertainty_whenFaxTrackingPathAlreadyExists(@TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        Files.createDirectory(faxDir.resolve("prescription_rx-123.txt"));
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());

            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            assertThat(response.getContentAsString()).contains("fax-uncertain")
                    .doesNotContain("fax-failure", "fax-success");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            assertThat(faxDir.resolve("prescription_rx-123.txt")).isDirectory();
            verify(faxConfigDao).getActiveConfigByNumber("4165553434");
            verifyFaxWasNotQueued();

            // Removing the operator-side blocker and submitting the SAME attempt id must work.
            // A leaked DOCUMENT_DIR PDF used to make this retry collide forever.
            Files.delete(faxDir.resolve("prescription_rx-123.txt"));
            MockHttpServletResponse retryResponse = new MockHttpServletResponse();
            servlet.service(request, retryResponse);

            assertThat(retryResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(retryResponse.getContentAsString()).contains("fax-success");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).exists();
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).exists();
            assertThat(faxDir.resolve("prescription_rx-123.txt")).hasContent(SRFAX_DESTINATION);
            verify(faxManager).persistAndLogFaxJob(any(), any(FaxJob.class), eq(TransactionType.RX), eq(SCRIPT_ID));
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @Test
    @DisplayName("should preserve fax files and reject replay when persistence outcome is uncertain")
    void shouldKeepFilesAndRejectReplay_whenPersistenceOutcomeIsUncertain(@TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse failedResponse = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        doThrow(new IllegalStateException("commit acknowledgement lost")).when(faxManager)
                .persistAndLogFaxJob(any(), any(FaxJob.class), eq(TransactionType.RX), eq(SCRIPT_ID));

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            serviceAs(servlet, request, failedResponse, loggedInInfo);

            assertThat(failedResponse.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            assertThat(failedResponse.getContentAsString()).contains("fax-uncertain")
                    .doesNotContain("fax-failure", "fax-success");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).exists();
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).exists();
            assertThat(faxDir.resolve("prescription_rx-123.txt")).hasContent(SRFAX_DESTINATION);

            MockHttpServletResponse retryResponse = new MockHttpServletResponse();
            serviceAs(servlet, request, retryResponse, loggedInInfo);

            assertThat(retryResponse.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            assertThat(retryResponse.getContentAsString()).contains("fax-uncertain")
                    .doesNotContain("fax-failure", "fax-success");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).exists();
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).exists();
            assertThat(faxDir.resolve("prescription_rx-123.txt")).hasContent(SRFAX_DESTINATION);
            verify(faxManager).persistAndLogFaxJob(
                    any(), any(FaxJob.class), eq(TransactionType.RX), eq(SCRIPT_ID));
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @Test
    @DisplayName("should keep committed fax files and report success when the secondary audit fails")
    void shouldKeepCommittedFiles_whenLegacyAuditFails(@TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        MockHttpServletRequest request = createFaxRequest();
        request.setParameter("pharmaFax", "416-555-1212 ext. 2");
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());
            logActionMock.when(() -> LogAction.addLog("999998", LogConst.SENT, LogConst.CON_FAX,
                            "PRESCRIPTION prescription_rx-123.pdf"))
                    .thenThrow(new IllegalStateException("PRIVATE_AUDIT_MESSAGE", new IllegalArgumentException("PRIVATE_AUDIT_CAUSE")));
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(FrmCustomedPDFServlet.class)) {
                serviceAs(servlet, request, response, loggedInInfo);
                assertThat(logs.messages()).anyMatch(message -> message.contains("legacy SENT audit entry failed"));
                assertThat(logs.messages().toString()).doesNotContain("PRIVATE_AUDIT", "prescription_rx-123.pdf", documentDir.toString());
                assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
            }

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString()).contains("fax-success").doesNotContain("fax-failure");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).exists();
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).exists();
            assertThat(faxDir.resolve("prescription_rx-123.txt")).hasContent(SRFAX_DESTINATION);
            verify(faxManager).persistAndLogFaxJob(
                    any(), org.mockito.ArgumentMatchers.argThat(job -> SRFAX_DESTINATION.equals(job.getDestination())),
                    eq(TransactionType.RX), eq(SCRIPT_ID));
            logActionMock.verify(() -> LogAction.addLog("999998", LogConst.SENT, LogConst.CON_FAX,
                    "PRESCRIPTION prescription_rx-123.pdf"));
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"604-555-0123 office", "604-555-0123 ext. 55", "stale"})
    @DisplayName("should use the saved pharmacy base number only while the preview matches")
    void shouldRecheckSavedPharmacyBeforeFax(String fax, @TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        boolean stale = "stale".equals(fax);
        var pharmacy = new io.github.carlos_emr.carlos.commn.model.PharmacyInfo();
        pharmacy.setName("FAKE Pharmacy");
        pharmacy.setFax(stale ? "604-555-0199" : fax);
        var pharmacies = mock(io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao.class);
        when(pharmacies.getPharmacy(7)).thenReturn(pharmacy);
        registerMock(io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao.class, pharmacies);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao.class));
        MockHttpServletRequest request = createFaxRequest();
        request.setParameter("pharmaFax", stale ? "604-555-0123" : pharmacy.getFax());
        request.setParameter("faxPharmacyId", "7");
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubActiveFaxConfig();
        stubRecordDemographic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));
            serviceAs(servlet, request, response, loggedInInfo);

            if (stale) {
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
                assertThat(response.getContentAsString()).contains("Pharmacy fax changed");
                verifyFaxWasNotQueued();
                assertThat(faxDir).isEmptyDirectory();
            } else {
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
                verify(faxManager).persistAndLogFaxJob(
                        any(), org.mockito.ArgumentMatchers.argThat(job -> "16045550123".equals(job.getDestination())
                                && "FAKE Pharmacy".equals(job.getRecipient())), eq(TransactionType.RX), eq(SCRIPT_ID));
            }
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"SRFAX,12345678", "MIDDLEWARE,123456789012", "MIDDLEWARE,4165551212"})
    @DisplayName("should reject an undialable destination or retired account before writing files")
    void shouldRejectFaxBeforeWriting_whenDestinationOrProviderIsUnavailable(
            FaxConfig.ProviderType providerType, String destination, @TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        MockHttpServletRequest request = createFaxRequest();
        request.setParameter("pharmaFax", destination);
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        stubRecordDemographic();
        stubActiveFaxConfig();
        faxConfigDao.getActiveConfigByNumber("4165553434").setProviderType(providerType);
        org.mockito.Mockito.clearInvocations(faxConfigDao);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            serviceAs(servlet, request, response, loggedInInfo);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(response.getContentAsString()).contains("fax-failure").contains("Valid fax number not found");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            assertThat(faxDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            assertThat(faxDir.resolve("prescription_rx-123.txt")).doesNotExist();
            verify(faxConfigDao, org.mockito.Mockito.atLeastOnce()).getActiveConfigByNumber("4165553434");
            verifyFaxWasNotQueued();
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

    @Test
    @DisplayName("should refuse to fax when the prescription does not exist")
    void shouldRefuseFax_whenPrescriptionNotFound(@TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        // No stubStoredSignature(): PrescriptionDao.find returns null, and no pad file is named.

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString()).contains("fax-failure").contains("not signed");
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            verify(faxConfigDao, never()).findAll(any(), any());
            verifyFaxWasNotQueued();
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
        }
    }

    @Test
    @DisplayName("should refuse a fax from a caller without _rx write as a permission error, not as unsigned")
    void shouldRefuseFaxAsPermissionError_whenCallerLacksRxWrite() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature(); // the script IS signed
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.WRITE), anyString())).thenReturn(false);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString()).contains("fax-failure").contains("permission").doesNotContain("not signed");
            verifyFaxWasNotQueued();
            verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
        }
    }

    @Test
    @DisplayName("should refuse a fax from a caller without global _fax write")
    void shouldRefuseFaxAsPermissionError_whenCallerLacksFaxWrite() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        when(securityInfoManager.hasPrivilege(any(), eq("_fax"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(false);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString()).contains("fax-failure").contains("permission");
            verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
            verify(faxConfigDao, never()).findAll(any(), any());
            verifyFaxWasNotQueued();
        }
    }

    @Test
    @DisplayName("should fax the drug lines and prescriber of the prescription record, not the request body")
    void shouldBindFaxBody_toPrescriptionRecord() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        // A caller with _rx write on the patient posts their OWN text and name with the scriptId
        // of a signed prescription: the fax must carry the record, not the request.
        request.setParameter("rx", "Oxycodone 80 mg tablet" + System.lineSeparator() + "#100, refills x 5" + System.lineSeparator() + System.lineSeparator());
        request.setParameter("sigDoctorName", "Dr Somebody Else");
        stubStoredSignature();
        stubRecordDemographic();
        ProviderExt ext = new ProviderExt();
        ext.setSignature("Dr A. Prescriber");
        when(providerExtDao.find("999998")).thenReturn(ext);

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(
                request, prescriptionDao.find(SCRIPT_ID));

        assertThat(bound).isNotNull();
        assertThat(bound.getParameter("rx")).contains("Amoxicillin 500 mg capsule").contains("1 cap PO TID x 7 days").doesNotContain("Oxycodone");
        assertThat(bound.getParameter("sigDoctorName")).isEqualTo("Dr A. Prescriber");
        assertThat(bound.getParameter("pharmaFax")).isEqualTo("4165551212"); // untouched
        assertThat(bound.getParameterMap().get("rx")).containsExactly(bound.getParameter("rx"));
    }

    @Test
    @DisplayName("should keep the previewed drug order when the request body is a reordering of the record")
    void shouldKeepPreviewOrder_whenRequestBodyMatchesRecord() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        stubRecordDemographic();
        Prescription prescription = prescriptionDao.find(SCRIPT_ID);
        stubRecordDrugs(prescription, drugRow(5, RECORD_DRUG_LINE), drugRow(6, SECOND_DRUG_LINE));
        String nl = System.lineSeparator();
        // Preview2.jsp posts getFullOutLine() per drug joined by ";;" with ";" -> newline; the second
        // drug first here, i.e. the reverse of the record's order.
        String posted = (SECOND_DRUG_LINE.replace("\n", "; ") + ";;" + RECORD_DRUG_LINE.replace("\n", "; ") + ";;").replace(";", nl);
        request.setParameter("rx", posted);

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(
                request, prescriptionDao.find(SCRIPT_ID));

        String rx = bound.getParameter("rx");
        assertThat(rx.indexOf("Ibuprofen")).isLessThan(rx.indexOf("Amoxicillin"));
        assertThat(rx).contains("Amoxicillin 500 mg capsule").contains("Ibuprofen 400 mg tablet");
    }

    @Test
    @DisplayName("should fax the record in record order when the request body only partly matches it")
    void shouldUseRecordOrder_whenRequestBodyPartlyMatchesRecord() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        stubRecordDemographic();
        Prescription prescription = prescriptionDao.find(SCRIPT_ID);
        stubRecordDrugs(prescription, drugRow(5, RECORD_DRUG_LINE), drugRow(6, SECOND_DRUG_LINE));
        String nl = System.lineSeparator();
        // The second record drug first, then a block that is NOT in the record: a tampered body
        // that happens to contain one real line must not keep even that line's request position.
        String posted = (SECOND_DRUG_LINE.replace("\n", "; ") + ";;Oxycodone 80 mg; #100;;").replace(";", nl);
        request.setParameter("rx", posted);

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(
                request, prescriptionDao.find(SCRIPT_ID));

        String rx = bound.getParameter("rx");
        assertThat(rx).doesNotContain("Oxycodone");
        assertThat(rx.indexOf("Amoxicillin")).isLessThan(rx.indexOf("Ibuprofen"));
    }

    @Test
    @DisplayName("should render a multi-line direction on separate lines while keeping a typed semicolon whole")
    void shouldRestoreRecordLineBreaks_whenBindingFaxContentToRecord() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        stubRecordDemographic();
        Prescription prescription = prescriptionDao.find(SCRIPT_ID);
        // Both properties at once: the drug's own line breaks must survive to the fax, AND the
        // semicolon inside the second line must not be mistaken for one of them. Decoding the
        // flattened "; " form cannot do both, so the block is rebuilt from the record's own text.
        String multiLineSig = "Metoprolol 25 mg tablet\n1 tab PO BID; hold if SBP<100\nQty 60";
        stubRecordDrugs(prescription, drugRow(8, multiLineSig));
        String nl = System.lineSeparator();

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(
                request, prescriptionDao.find(SCRIPT_ID));

        String rx = bound.getParameter("rx");
        assertThat(rx).contains("Metoprolol 25 mg tablet" + nl + "1 tab PO BID; hold if SBP<100");
        assertThat(rx).contains("1 tab PO BID; hold if SBP<100" + nl + "Qty 60");
    }

    @Test
    @DisplayName("should keep a semicolon a prescriber typed inside an instruction intact in the faxed body")
    void shouldPreserveTypedSemicolon_whenBindingFaxContentToRecord() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        Prescription prescription = prescriptionDao.find(SCRIPT_ID);
        // A conditional Sig, which is exactly the phrasing that carries a semicolon. The old body
        // encoding joined blocks with ";;" and then replaced EVERY ";" with a line separator, so
        // this instruction was split mid-sentence and reached the PDF as two rendered lines. (A
        // remainder that happened to be a single character would additionally have started a new
        // drug block, per generatePDFDocumentBytes; this fixture pins the split itself.)
        String conditionalSig = "Metoprolol 25 mg tablet\n1 tab PO BID; hold if SBP<100";
        stubRecordDrugs(prescription, drugRow(7, conditionalSig));

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        String rx = bound.getParameter("rx");
        assertThat(rx).contains("1 tab PO BID; hold if SBP<100");
        assertThat(rx).doesNotContain("BID" + System.lineSeparator() + " hold");
    }

    @Test
    @DisplayName("should keep a one-character line inside its drug block and split only on blank lines")
    void shouldSplitRxBlocks_onBlankLinesOnly() {
        String nl = System.lineSeparator();
        String body = "Amoxicillin 500 mg" + nl + "1" + nl + "cap PO TID" + nl + nl + "Ibuprofen 400 mg" + nl + "\r" + nl + "1 tab PRN" + nl + "   " + nl;

        List<String> blocks = FrmCustomedPDFServlet.splitRxBlocks(body, nl);

        assertThat(blocks).hasSize(3);
        assertThat(blocks.get(0)).contains("Amoxicillin 500 mg").contains(nl + "1" + nl).contains("cap PO TID");
        assertThat(blocks.get(1)).contains("Ibuprofen 400 mg").doesNotContain("1 tab PRN");
        assertThat(blocks.get(2)).contains("1 tab PRN");
    }

    /**
     * The demographic row of patient {@value #DEMOGRAPHIC_NO}, as the record holds it. Every value
     * here is deliberately different from what {@link #createFaxRequest()} posts, so an assertion
     * that finds the record's value proves the binding rather than a coincidence.
     */
    private void stubRecordDemographic() {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(DEMOGRAPHIC_NO);
        demographic.setFirstName("Real");
        demographic.setLastName("Patient");
        demographic.setAddress("1 Record Lane");
        demographic.setCity("Hamilton");
        demographic.setProvince("CA-ON");
        demographic.setPostal("L8S 4L8");
        demographic.setPhone("9055550101");
        demographic.setHin("1234567890");
        demographic.setBirthDay(new GregorianCalendar(1980, 2, 4));
        when(demographicManager.getDemographic(any(), eq(DEMOGRAPHIC_NO))).thenReturn(demographic);
    }

    @Test
    @DisplayName("should fax the patient identity of the prescription record, not the request")
    void shouldBindPatientIdentity_toPrescriptionDemographic() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        // A caller who legitimately holds _rx write on this patient posts someone else's identity
        // alongside the signed script's id. The verified drugs and stored signature must never go
        // out under it.
        request.setParameter("patientName", "Someone Else");
        request.setParameter("patientDOB", "Jan 1, 1900");
        request.setParameter("patientHIN", "9999999999");
        request.setParameter("patientAddress", "999 Attacker Ave");
        request.setParameter("patientCityPostal", "Nowhere ZZ");
        request.setParameter("patientPhone", "Tel: 4165559999");
        request.setParameter("patientChartNo", "INJECTED");
        stubStoredSignature();
        stubRecordDemographic();

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        assertThat(bound).isNotNull();
        assertThat(bound.getParameter("patientName")).isEqualTo("Real Patient");
        assertThat(bound.getParameter("patientDOB")).isEqualTo("Mar 4, 1980");
        assertThat(bound.getParameter("patientHIN")).isEqualTo("1234567890");
        assertThat(bound.getParameter("patientAddress")).isEqualTo("1 Record Lane");
        assertThat(bound.getParameter("patientCityPostal")).isEqualTo("Hamilton, ON L8S 4L8");
        // The label is whatever RxPreview.msgTel resolves to on this classpath (the key itself when the
        // bundle is absent); resolving it the way production does keeps the assertion exact either way.
        assertThat(bound.getParameter("patientPhone"))
                .isEqualTo(LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(request), "RxPreview.msgTel") + ": 905-555-0101");
        // Never populated by the Rx preview, so the only thing it could carry is chosen text.
        assertThat(bound.getParameter("patientChartNo")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"false,,yes", "true,,yes", "false,false,yes", "true,false,yes",
            "false,true,no", "true,true,no"})
    void shouldRespectHeaderPreferences_whenPrintingOrFaxing(boolean fax, String showHin, String showClinicFax,
                                                            @TempDir Path tempDir) throws Exception {
        stubStoredSignature();
        stubRecordDemographic();
        stubPrescriberClinic();
        stubActiveFaxConfig();
        MockHttpServletRequest request = fax ? createFaxRequest() : createPreviewRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        reviewRows(request);
        request.setParameter("rxPageSize", fax ? "PageSize.A6" : "PageSize.HALFLETTER");
        request.setParameter("previewSignatureId", String.valueOf(SIGNATURE_ID));
        request.setParameter("previewCommentHash", RxSourceVersionValidator.commentDigest(null));
        request.setParameter("previewMedication", RxPrescriptionData.getFullOutLine(RECORD_DRUG_LINE));
        request.setParameter("patientHIN", fax ? "9999999999" : "1234567890");
        if (!fax) request.setParameter("clinicFax", "905-555-0009");

        CarlosProperties props = CarlosProperties.getInstance();
        String oldHin = props.getProperty("showRxHin");
        String oldFax = props.getProperty("RXFAX");
        try {
            restoreProperty("showRxHin", showHin);
            props.setProperty("RXFAX", showClinicFax);
            if (fax) {
                HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);
                assertThat(bound.getParameter("patientHIN")).isEqualTo("1234567890");
                assertThat(bound.getParameter("clinicFax")).isEqualTo("905-555-0009");
            }
            byte[] bytes = renderPrescription(request, providerSession("999998", "Ann", "Prescriber"), fax, tempDir);
            try (PDDocument pdf = Loader.loadPDF(bytes)) {
                String text = new PDFTextStripper().getText(pdf);
                assertThat(text).contains("Real Patient").doesNotContain("Test Patient")
                        .doesNotContain("9999999999", "4165553434");
                assertThat(text.contains("1234567890")).isEqualTo(!"false".equals(showHin));
                assertThat(text.contains("905-555-0009")).isEqualTo("yes".equals(showClinicFax));
            }
        } finally {
            restoreProperty("showRxHin", oldHin);
            restoreProperty("RXFAX", oldFax);
        }
    }

    @Test
    @DisplayName("should reject the fax when the prescription's demographic row is missing")
    void shouldRejectFaxBinding_whenDemographicRowMissing() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.setParameter("patientName", "Someone Else");
        request.setParameter("patientHIN", "9999999999");
        stubStoredSignature();
        when(demographicManager.getDemographic(any(), eq(DEMOGRAPHIC_NO))).thenReturn(null);

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(
                request, prescriptionDao.find(SCRIPT_ID));

        assertThat(bound).isNull();
    }

    @Test
    @DisplayName("should reject the fax when a directive refuses the demographic read")
    void shouldRejectFaxBinding_whenDirectiveRefusesDemographicRead() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.setParameter("patientName", "Someone Else");
        stubStoredSignature();
        // getDemographic declares PatientDirectiveException from its own privilege check. It must
        // fail closed without falling back to the caller-supplied identity.
        when(demographicManager.getDemographic(any(), eq(DEMOGRAPHIC_NO))).thenThrow(new PatientDirectiveException("directive"));

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(
                request, prescriptionDao.find(SCRIPT_ID));

        assertThat(bound).isNull();
    }

    @Test
    @DisplayName("should abort the fax, not send a blank heading, when the demographic read fails for any other reason")
    void shouldPropagateFailure_whenDemographicReadFailsUnexpectedly() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        // A database or wiring failure is not a directive. Absorbing it would fax a prescription with no
        // patient on it while masking an outage; it must propagate and stop the fax.
        when(demographicManager.getDemographic(any(), eq(DEMOGRAPHIC_NO))).thenThrow(new IllegalStateException("datasource down"));

        assertThatThrownBy(() -> new FrmCustomedPDFServlet().bindFaxContentToRecord(request))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("should compose the city line the way the Rx preview does, by which parts are present")
    void shouldComposeCityPostal_byWhichPartsArePresent() {
        assertThat(FrmCustomedPDFServlet.formatCityPostal("Hamilton", "ON", "L8S 4L8")).isEqualTo("Hamilton, ON L8S 4L8");
        assertThat(FrmCustomedPDFServlet.formatCityPostal("", "ON", "L8S 4L8")).isEqualTo("ON L8S 4L8");
        assertThat(FrmCustomedPDFServlet.formatCityPostal("Hamilton", "", "L8S 4L8")).isEqualTo("Hamilton  L8S 4L8");
    }

    @Test
    @DisplayName("should keep a one-character prescription line in the rendered fax body")
    void shouldKeepOneCharacterLine_whenSplittingRenderedBlocks() {
        String nl = System.lineSeparator();
        // The record-bound fax body is written server-side with plain platform newlines, so a
        // standalone dose line is a real line, not the CRLF remnant the separator test looks for.
        String body = "Amoxicillin 500 mg" + nl + "1" + nl + "cap PO TID" + nl + nl + "Ibuprofen 400 mg" + nl + nl;

        List<String> blocks = FrmCustomedPDFServlet.splitRenderedRxBlocks(body, nl);

        assertThat(blocks).hasSize(2);
        assertThat(blocks.get(0)).contains("Amoxicillin 500 mg").contains("1").contains("cap PO TID");
        assertThat(blocks.get(1)).contains("Ibuprofen 400 mg");
    }

    @Test
    @DisplayName("should still break blocks on the lone carriage return left by a browser-submitted body")
    void shouldSplitRenderedBlocks_onLoneCarriageReturn() {
        String nl = "\n";
        // A CRLF body split on "\n": every line keeps a trailing "\r", and a blank line is "\r"
        // alone. That remnant is the only one-character separator, and it must keep working.
        String body = "Amoxicillin 500 mg\r" + nl + "\r" + nl + "Ibuprofen 400 mg\r" + nl;

        List<String> blocks = FrmCustomedPDFServlet.splitRenderedRxBlocks(body, nl);

        assertThat(blocks).hasSize(2);
        assertThat(blocks.get(0)).contains("Amoxicillin 500 mg").doesNotContain("Ibuprofen");
        assertThat(blocks.get(1)).contains("Ibuprofen 400 mg");
    }

    @Test
    @DisplayName("should fall back to the prescriber's provider name when no signature text is on file")
    void shouldUsePrescriberName_whenNoSignatureTextOnFile() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        io.github.carlos_emr.carlos.commn.model.Provider provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setFirstName("Ada");
        provider.setLastName("Prescriber");
        ProviderDao providerDao = mock(ProviderDao.class);
        when(providerDao.getProvider("999998")).thenReturn(provider);
        registerMock(ProviderDao.class, providerDao);

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        assertThat(bound.getParameter("sigDoctorName")).isEqualTo("Ada Prescriber");
    }

    @Test
    void shouldRefuseTheEntireFaxWhenOneDrugOnlyHasChartDisplayFields() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        Drug missing = drugRow(6, null);
        missing.setBrandName("Synthetic product");
        missing.setImportedArchiveRegimen("30", null, "", null);
        missing.setRepeat(2);
        stubRecordDrugs(prescriptionDao.find(SCRIPT_ID), drugRow(5, RECORD_DRUG_LINE), missing);
        assertThat(new FrmCustomedPDFServlet().bindFaxContentToRecord(request)).isNull();
    }

    @Test
    @DisplayName("should refuse to fax when the prescription record has no drug lines")
    void shouldRefuseFax_whenPrescriptionRecordHasNoDrugs() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        when(drugDao.findDrugsAndPrescriptionsByScriptNumber(SCRIPT_ID, DEMOGRAPHIC_NO)).thenReturn(Collections.emptyList());
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString()).contains("fax-failure").contains("incomplete");
            verifyFaxWasNotQueued();
        }
    }

    @Test
    @DisplayName("should refuse to fax a prescription that carries no signature")
    void shouldRefuseFax_whenPrescriptionUnsigned(@TempDir Path tempDir) throws Exception {
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        // The row exists, the caller is authorized for its patient, but digital_signature_id is
        // null and no pad file is named: the "no signature" guard itself must refuse the fax.
        Prescription unsigned = new Prescription();
        unsigned.setDemographicId(DEMOGRAPHIC_NO);
        when(prescriptionDao.find(SCRIPT_ID)).thenReturn(unsigned);
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), anyString(), eq(String.valueOf(DEMOGRAPHIC_NO))))
                .thenReturn(true);
        // The patient record must be open too. Without this the patient gate refuses first with the
        // same "not signed" reply, and the signature guard this test is about never runs.
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_demographic"), eq(SecurityInfoManager.READ), eq(String.valueOf(DEMOGRAPHIC_NO))))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_fax"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(true);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString()).contains("fax-failure").contains("not signed");
            verify(securityInfoManager).isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO));
            assertThat(documentDir.resolve("prescription_rx-123.pdf")).doesNotExist();
            verify(faxConfigDao, never()).findAll(any(), any());
            verifyFaxWasNotQueued();
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
        }
    }

    @Test
    @DisplayName("should sign the fax from the stored prescription signature when no pad file is named")
    void shouldUseStoredSignature_whenPadFileAbsent() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
        byte[] resolved = servlet.resolveSignatureImage(request, loggedInInfo);

        assertThat(resolved).isEqualTo(tinyPng());
        verify(digitalSignatureManager).getDigitalSignature(SIGNATURE_ID);
    }

    @Test
    @DisplayName("should reject a stored signature captured by another provider")
    void shouldRejectStoredSignature_whenProviderDoesNotMatchPrescription() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        DigitalSignature foreignMetadata = new DigitalSignature();
        foreignMetadata.setProviderNo("888888");
        foreignMetadata.setDemographicId(DEMOGRAPHIC_NO);
        foreignMetadata.setModuleType(ModuleType.PRESCRIPTION);
        when(digitalSignatureManager.getDigitalSignatureMetadata(SIGNATURE_ID))
                .thenReturn(foreignMetadata);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        assertThat(new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo)).isNull();

        verify(digitalSignatureManager, never()).getDigitalSignature(SIGNATURE_ID);
    }

    @Test
    @DisplayName("should prefer a valid pad capture image over the stored signature when it exists")
    void shouldPreferSessionCapture_whenOwnedByThePrescriber() throws Exception {
        byte[] padBytes = otherPng();
        MockHttpServletRequest request = createFaxRequest();
        var session = request.getSession();
        String key = io.github.carlos_emr.carlos.utility.DigitalSignatureUtils.issue(
                session, "999998", ModuleType.PRESCRIPTION, DEMOGRAPHIC_NO);
        try {
            io.github.carlos_emr.carlos.utility.DigitalSignatureUtils.find(session, "999998", key).write(padBytes);
            request.addParameter("imgFile", key);
            stubStoredSignature();
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "w", (String) null)).thenReturn(true);
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(true);
            byte[] resolved = new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo);
            assertThat(resolved).isEqualTo(padBytes);
            assertThat(io.github.carlos_emr.carlos.utility.DigitalSignatureUtils.find(session, "999998", key)).isNull();
            verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
        } finally {
            session.invalidate();
        }
    }

    @Test
    @DisplayName("should reject another provider's pad capture and use the stored signature")
    void shouldRejectAnotherProvidersPadFile_andUseStoredSignature() throws Exception {
        Path foreignPad = padFileFor("888888"); // a different provider's capture
        try {
            byte[] foreignBytes = otherPng(); // a real, decodable image — distinct from the stored one
            Files.write(foreignPad, foreignBytes);
            MockHttpServletRequest request = createFaxRequest();
            request.addParameter("imgFile", foreignPad.toString());
            stubStoredSignature();
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

            byte[] resolved = new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo);

            // The stored signature (tinyPng) is rendered, NOT the foreign pad (otherPng) — the byte
            // assertion itself proves the foreign capture was rejected.
            assertThat(resolved).isEqualTo(tinyPng());
            assertThat(resolved).isNotEqualTo(foreignBytes);
            verify(digitalSignatureManager).getDigitalSignature(SIGNATURE_ID);
        } finally {
            Files.deleteIfExists(foreignPad);
        }
    }

    @Test
    @DisplayName("should reject the caller's own pad capture when they did not write the prescription")
    void shouldRejectOwnPadFile_whenCallerIsNotThePersistedPrescriber() throws Exception {
        // A covering provider with _rx write on the same patient re-faxes another prescriber's
        // script and draws on the pad. The document names the PERSISTED prescriber (the fax body is
        // bound to the record), so honouring this capture would put provider B's ink under provider
        // A's name. The stored signature — the one A actually left on the script — is used instead.
        Path ownPad = padFileFor("999998");
        try {
            byte[] ownBytes = otherPng(); // a real, decodable image, and this caller's own capture
            Files.write(ownPad, ownBytes);
            MockHttpServletRequest request = createFaxRequest();
            request.addParameter("imgFile", ownPad.toString());
            stubStoredSignature("111111"); // the script was written by a DIFFERENT provider
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

            byte[] resolved = new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo);

            assertThat(resolved).isEqualTo(tinyPng());
            assertThat(resolved).isNotEqualTo(ownBytes);
            verify(digitalSignatureManager).getDigitalSignature(SIGNATURE_ID);
        } finally {
            Files.deleteIfExists(ownPad);
        }
    }

    @Test
    @DisplayName("should fall back to the stored signature when the pad file is not a decodable image")
    void shouldFallBackToStoredSignature_whenPadFileNotAnImage() throws Exception {
        Path padFile = padFileFor("999998");
        try {
            Files.write(padFile, "not-an-image".getBytes(StandardCharsets.UTF_8));
            MockHttpServletRequest request = createFaxRequest();
            request.addParameter("imgFile", padFile.toString());
            stubStoredSignature();
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

            byte[] resolved = new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo);

            assertThat(resolved).isEqualTo(tinyPng());
        } finally {
            Files.deleteIfExists(padFile);
        }
    }

    @Test
    @DisplayName("should ignore an imgFile that is not a signature-pad capture and use the stored signature")
    void shouldIgnoreNonPadImgFile_andUseStoredSignature() throws Exception {
        Path stray = Files.createTempFile("stray-", ".jpg");
        try {
            Files.write(stray, tinyPng());
            MockHttpServletRequest request = createFaxRequest();
            request.addParameter("imgFile", stray.toString());
            stubStoredSignature();
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

            byte[] resolved = new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo);

            assertThat(resolved).isEqualTo(tinyPng());
            verify(digitalSignatureManager).getDigitalSignature(SIGNATURE_ID);
        } finally {
            Files.deleteIfExists(stray);
        }
    }

    @Test
    @DisplayName("should fall back to the stored signature when the named pad file does not exist")
    void shouldFallBackToStoredSignature_whenPadFileMissing() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        // A well-formed pad name for THIS provider that was never written.
        request.addParameter("imgFile", padFileFor("999998").getFileName().toString());
        stubStoredSignature();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        byte[] resolved = new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo);

        assertThat(resolved).isEqualTo(tinyPng());
        verify(digitalSignatureManager).getDigitalSignature(SIGNATURE_ID);
    }

    @Test
    @DisplayName("should ignore paths completely when resolving a capture token")
    void shouldUseStoredSignature_whenPadParameterContainsAPath() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.addParameter("imgFile", "../../etc/passwd");
        stubStoredSignature();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        try (MockedStatic<PathValidationUtils> validator = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS)) {
            assertThat(new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo)).isEqualTo(tinyPng());
            validator.verifyNoInteractions();
        }
        verify(digitalSignatureManager).getDigitalSignature(SIGNATURE_ID);
    }

    @Test
    void shouldUseStoredSignature_whenCaptureBelongsToAnotherPatient() throws Exception {
        var request = createFaxRequest();
        var session = request.getSession();
        String token = io.github.carlos_emr.carlos.utility.DigitalSignatureUtils.issue(
                session, "999998", ModuleType.PRESCRIPTION, DEMOGRAPHIC_NO + 1);
        try {
            io.github.carlos_emr.carlos.utility.DigitalSignatureUtils.find(session, "999998", token).write(otherPng());
            request.addParameter("imgFile", token);
            stubStoredSignature();
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            assertThat(new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo)).isEqualTo(tinyPng());
            verify(digitalSignatureManager).getDigitalSignature(SIGNATURE_ID);
        } finally {
            session.invalidate();
        }
    }

    @Test
    @DisplayName("should treat a stored signature that is not a decodable image as absent")
    void shouldWithholdStoredSignature_whenImageNotRenderable() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        DigitalSignature corrupt = new DigitalSignature();
        corrupt.setDemographicId(DEMOGRAPHIC_NO);
        corrupt.setModuleType(ModuleType.PRESCRIPTION);
        corrupt.setSignatureImage("not an image".getBytes(StandardCharsets.UTF_8));
        when(digitalSignatureManager.getDigitalSignature(SIGNATURE_ID)).thenReturn(corrupt);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        byte[] resolved = privateDiagnostics(() -> new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo));

        // The fax gate keys off this result, so an undecodable blob must refuse the fax rather
        // than let EndPage drop it silently and send a "signed" fax with a blank signature line.
        assertThat(resolved).isNull();
    }

    @Test
    @DisplayName("should withhold a stored signature that belongs to another patient's record")
    void shouldWithholdStoredSignature_whenPatientMismatch() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        DigitalSignature foreign = new DigitalSignature();
        foreign.setDemographicId(DEMOGRAPHIC_NO + 1);
        foreign.setModuleType(ModuleType.PRESCRIPTION);
        when(digitalSignatureManager.getDigitalSignatureMetadata(SIGNATURE_ID)).thenReturn(foreign);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        byte[] resolved = privateDiagnostics(() -> new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo));

        assertThat(resolved).isNull();
        verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
    }

    @Test
    @DisplayName("should withhold stored signatures when both ownership values are missing")
    void shouldWithholdStoredSignature_whenPrescriberIsUnknown() throws Exception {
        for (String providerNo : new String[] {null, "", " "}) {
            MockHttpServletRequest request = createFaxRequest();
            stubStoredSignature(providerNo);
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

            assertThat(new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo)).isNull();
            verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
        }
    }

    @Test
    @DisplayName("should withhold a stored signature from a print/preview when the caller lacks _rx read for the patient")
    void shouldWithholdStoredSignature_whenPreviewCallerLacksRxRead() throws Exception {
        MockHttpServletRequest request = createPreviewRequest(); // no __method → READ gate
        stubStoredSignature();
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.READ), anyString())).thenReturn(false);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        byte[] resolved = privateDiagnostics(() -> new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo));

        assertThat(resolved).isNull();
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.READ, String.valueOf(DEMOGRAPHIC_NO));
        verify(securityInfoManager, never()).hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.WRITE), anyString());
        verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
    }

    @Test
    @DisplayName("should render a stored signature on a print/preview for a caller with only _rx read")
    void shouldRenderStoredSignature_whenPreviewCallerHasOnlyRxRead() throws Exception {
        MockHttpServletRequest request = createPreviewRequest();
        stubStoredSignature(); // grants READ+WRITE by default
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.WRITE), anyString())).thenReturn(false);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        byte[] resolved = new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo);

        assertThat(resolved).isEqualTo(tinyPng());
        verify(securityInfoManager, never()).hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.WRITE), anyString());
    }

    @Test
    @DisplayName("should bind the notes and prescriber ids to the record, not to the request")
    void shouldBindNotesAndPrescriberIds_toPrescriptionRecord() throws Exception {
        // The PDF prints additNotes immediately ABOVE the signature line, and the College ID and
        // billing number beside the prescriber's name. Binding only rx and sigDoctorName left the
        // record-binding control bypassable: a caller with _rx write on the patient could post
        // arbitrary additNotes and have it render over another prescriber's stored signature.
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        // Give the RECORD known values so the assertions prove where the replacements came FROM.
        // Asserting only "not the posted value" would pass even if the binding wrote empty strings,
        // i.e. it would go green over a fix that silently dropped the prescriber's real notes.
        Prescription record = prescriptionDao.find(SCRIPT_ID);
        record.setComments("Take with food. Recheck INR in 5 days.");
        io.github.carlos_emr.carlos.commn.model.Provider provider =
                new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setFirstName("Ada");
        provider.setLastName("Prescriber");
        provider.setPractitionerNo("CPSO-12345");
        provider.setBillingNo("BILL-67890");
        ProviderDao providerDao = mock(ProviderDao.class);
        when(providerDao.getProvider("999998")).thenReturn(provider);
        registerMock(ProviderDao.class, providerDao);

        request.addParameter("additNotes", "Oxycodone 80 mg, #100, refills x5");
        request.addParameter("pracNo", "999999");
        request.addParameter("billingNumber", "888888");

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        assertThat(bound.getParameter("additNotes"))
                .as("the notes rendered above the signature must be the RECORD's, not the caller's")
                .isEqualTo("Take with food. Recheck INR in 5 days.");
        assertThat(bound.getParameter("pracNo"))
                .as("the College ID beside the prescriber's name must be that prescriber's")
                .isEqualTo("CPSO-12345");
        assertThat(bound.getParameter("billingNumber")).isEqualTo("BILL-67890");
    }

    @Test
    @DisplayName("should render every drug block when the body ends with its own separator")
    void shouldRenderEveryBlock_whenBodyEndsWithSeparator() {
        // The record-bound fax body appends newline+newline after EVERY block, so it ends with its
        // own separator. String.split drops trailing empty strings, so without an explicit tail
        // flush the final block is lost: a one-drug script faxes with the clinic header, the
        // prescriber's name and their signature, and no medication at all.
        String nl = System.getProperty("line.separator");
        String oneDrug = "Amoxicillin 500 mg capsule" + nl + "1 cap PO TID x 7 days" + nl + nl;
        String twoDrugs = oneDrug + "Ibuprofen 400 mg tablet" + nl + "1 tab PO QID PRN" + nl + nl;

        assertThat(FrmCustomedPDFServlet.splitRenderedRxBlocks(oneDrug, nl))
                .as("a single-drug fax must still render its one drug block")
                .hasSize(1);
        assertThat(FrmCustomedPDFServlet.splitRenderedRxBlocks(oneDrug, nl).get(0))
                .contains("Amoxicillin 500 mg capsule")
                .contains("1 cap PO TID x 7 days");
        assertThat(FrmCustomedPDFServlet.splitRenderedRxBlocks(twoDrugs, nl))
                .as("the LAST drug must not be dropped from a multi-drug fax")
                .hasSize(2);
        assertThat(FrmCustomedPDFServlet.splitRenderedRxBlocks(twoDrugs, nl).get(1))
                .contains("Ibuprofen 400 mg tablet");
    }

    @Test
    @DisplayName("should keep browser-posted CRLF bodies splitting exactly as before")
    void shouldPreserveLegacySplit_forBrowserPostedBody() {
        // Preview2.jsp TERMINATES every block with ";;" which becomes a blank line, and the form post
        // CRLF-normalises it, so each separator reaches the servlet as a lone "\r". This is the
        // print path and the pre-PR fax path; the tail flush must not change its block count.
        String nl = System.getProperty("line.separator");
        String legacyTwo = ("Amox 500mg; 1 cap TID" + ";;" + "Ibu 400mg; 1 tab QID" + ";;")
                .replace(";", nl).replace("\n", "\r\n");

        assertThat(FrmCustomedPDFServlet.splitRenderedRxBlocks(legacyTwo, nl)
                .stream().filter(b -> !b.isBlank()).count())
                .as("the browser-posted body already flushed its tail via the lone CR")
                .isEqualTo(2L);
    }

    @Test
    @DisplayName("should withhold the signature when the privilege check itself throws")
    void shouldWithholdSignature_whenPrivilegeCheckThrows() throws Exception {
        // SecurityInfoManagerImpl rethrows PatientDirectiveException. Unguarded it would abort PDF
        // generation with a 500 rather than the deliberate refusal this method exists to produce.
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.WRITE), anyString()))
                .thenThrow(new PatientDirectiveException("directive blocks this chart"));
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        byte[] resolved = new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo);

        assertThat(resolved).isNull();
        verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
    }

    @Test
    @DisplayName("should defer to the signature gate when the fax permission check throws")
    void shouldNotReportPermissionDenial_whenPrivilegeCheckThrows() {
        // Answering "denied" here would emit the specific permission wording, which under a directive
        // confirms the script exists. Answering "not denied" is not an authorization: resolveSignature
        // Image withholds the signature on the same failure, so the fax still refuses — as "not signed",
        // the same answer a non-existent script id gives.
        Prescription prescription = new Prescription();
        prescription.setDemographicId(DEMOGRAPHIC_NO);
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), anyString(), anyString()))
                .thenThrow(new PatientDirectiveException("directive blocks this chart"));
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        assertThat(new FrmCustomedPDFServlet().isFaxDeniedByPrivilege(prescription, loggedInInfo)).isFalse();
    }

    @Test
    @DisplayName("should withhold a signature for a fax when the caller has only _rx read, not write")
    void shouldWithholdSignature_whenFaxCallerLacksRxWrite() throws Exception {
        MockHttpServletRequest request = createFaxRequest(); // __method=oscarRxFax → WRITE required
        stubStoredSignature(); // grants READ+WRITE by default
        // Now grant only READ; WRITE is denied.
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.WRITE), anyString())).thenReturn(false);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        byte[] resolved = new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo);

        assertThat(resolved).isNull();
        verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
    }

    @Test
    @DisplayName("should withhold a signature when demographic_no does not match the prescription's patient")
    void shouldWithholdSignature_whenDemographicNoMismatch() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.removeParameter("demographic_no");
        request.addParameter("demographic_no", "9999"); // a different patient than the prescription's
        stubStoredSignature();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        byte[] resolved = privateDiagnostics(() -> new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo));

        assertThat(resolved).isNull();
        verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
    }

    @Test
    @DisplayName("should withhold a signature for a fax when demographic_no is missing")
    void shouldWithholdSignature_whenFaxDemographicMissing() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.removeParameter("demographic_no"); // a fax MUST carry a positive, matching demographic
        stubStoredSignature();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        byte[] resolved = new FrmCustomedPDFServlet().resolveSignatureImage(request, loggedInInfo);

        assertThat(resolved).isNull();
        verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
    }

    /** The same request as {@link #createFaxRequest()} but a print/preview: no {@code __method}. */
    @Test
    @DisplayName("should refuse to fax on anything but POST before touching the prescription")
    void shouldRejectFax_whenRequestMethodIsNotPost() throws Exception {
        // CSRFGuard protects POST only, and this servlet answers every method through service():
        // a GET that faxed would be a cross-site-triggerable fax of a real prescription to a
        // caller-chosen number.
        MockHttpServletRequest request = createFaxRequest();
        request.setMethod("GET");
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verify(prescriptionDao, never()).find(anyInt());
            verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
            verifyFaxWasNotQueued();
        }
    }

    @Test
    @DisplayName("should refuse to fax when the caller may not read the patient's demographic")
    void shouldRefuseFax_whenCallerLacksDemographicRead() throws Exception {
        // The fax heads the page with the demographic record, so _demographic READ is part of the
        // permission to fax; refused here deliberately instead of surfacing as DemographicManager's
        // RuntimeException half-way through.
        MockHttpServletRequest request = createFaxRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        when(securityInfoManager.hasPrivilege(any(), eq("_demographic"), eq(SecurityInfoManager.READ), eq(String.valueOf(DEMOGRAPHIC_NO))))
                .thenReturn(false);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));

            servlet.service(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString()).contains("fax-failure").contains("permission").doesNotContain("not signed");
            verify(demographicManager, never()).getDemographic(any(), anyInt());
            verifyFaxWasNotQueued();
        }
    }

    @Test
    @DisplayName("should fax the latest drug date of the record, not the request's rxDate")
    void shouldBindRxDate_toLatestRecordDrugDate() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.setParameter("rxDate", "January 1, 1900");
        stubStoredSignature();
        Prescription prescription = prescriptionDao.find(SCRIPT_ID);
        Drug older = drugRow(5, RECORD_DRUG_LINE);
        older.setRxDate(new GregorianCalendar(2026, 2, 4).getTime());
        Drug newer = drugRow(6, SECOND_DRUG_LINE);
        Date latest = new GregorianCalendar(2026, 4, 6).getTime();
        newer.setRxDate(latest);
        stubRecordDrugs(prescription, older, newer);

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        assertThat(bound.getParameter("rxDate")).isEqualTo(RxUtil.DateToString(latest, "MMMM d, yyyy")).doesNotContain("1900");
    }

    @Test
    @DisplayName("should fax the prescriber's clinic header, not the request's")
    void shouldBindClinicHeader_toPrescriberClinic() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.setParameter("clinicName", "Forged Clinic\n1 Forged Way");
        request.setParameter("clinicPhone", "4165550001");
        stubStoredSignature();
        stubPrescriberClinic();

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        // The page strips the "(nnnnnn)" clinic number and joins name, address, "city   postal".
        assertThat(bound.getParameter("clinicName")).isEqualTo("Record Clinic \n10 Record Rd\nHamilton   L8S 4L8");
        assertThat(bound.getParameter("clinicPhone")).isEqualTo("905-555-0000");
        assertThat(bound.getParameter("useSC")).isEqualTo("false"); // always rebound from the block, never read
    }

    @Test
    @DisplayName("should let the prescriber's rxPhone preference win over the clinic telephone")
    void shouldBindClinicPhone_toPrescriberPreference() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        stubPrescriberClinic();
        UserProperty rxPhone = new UserProperty();
        rxPhone.setProviderNo("999998");
        rxPhone.setName("rxPhone");
        rxPhone.setValue("4161112222");
        when(userPropertyDao.getProp("999998", "rxPhone")).thenReturn(rxPhone);

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        assertThat(bound.getParameter("clinicPhone")).isEqualTo("4161112222");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"en", "de-DE,fr"})
    @DisplayName("should keep an offered satellite clinic using the first supported browser language")
    void shouldKeepSatelliteClinic_whenBlockIsOffered(String languages) throws Exception {
        String previousMultisites = (String) CarlosProperties.getInstance().get("multisites");
        MockHttpServletRequest request = createFaxRequest();
        request.addHeader("Accept-Language", languages);
        request.setPreferredLocales(languages.startsWith("de")
                ? List.of(java.util.Locale.GERMANY, java.util.Locale.FRENCH)
                : List.of(java.util.Locale.ENGLISH));
        assertThat(LocaleUtils.resolveBundleLocale(request)).isEqualTo(languages.startsWith("de")
                ? java.util.Locale.FRENCH : java.util.Locale.ENGLISH);
        stubStoredSignature();
        stubPrescriberClinic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        String offered = RxSatelliteClinicAddress.html("Dr A", "North Site", "2 North Ave", "Barrie", "ON", "L4M 1A1",
                "705-555-1111", "705-555-2222", telLabel(request), faxLabel(request));
        request.setParameter("useSC", "true");
        request.setParameter("scAddress", offered);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            CarlosProperties.getInstance().setProperty("multisites", "true");
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(northSite()));

            HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

            assertThat(bound.getParameter("useSC")).isEqualTo("true");
            // The bound block is the OFFERED one (the prescriber-name prefix is not part of the match
            // and not rendered); its clinic part is what parseSCAddress reads.
            assertThat(RxSatelliteClinicAddress.clinicPart(bound.getParameter("scAddress")))
                    .isEqualTo(RxSatelliteClinicAddress.clinicPart(offered));
        } finally {
            restoreProperty("multisites", previousMultisites);
        }
    }

    @Test
    @DisplayName("should validate a satellite clinic against the persisted prescriber, not the faxing provider")
    void shouldBindSatelliteClinic_toPersistedPrescriber() throws Exception {
        String previousMultisites = (String) CarlosProperties.getInstance().get("multisites");
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature("111111");
        stubPrescriberClinic();
        io.github.carlos_emr.carlos.commn.model.Provider prescriber =
                new io.github.carlos_emr.carlos.commn.model.Provider();
        prescriber.setProviderNo("111111");
        prescriber.setFirstName("Pat");
        prescriber.setLastName("Prescriber");
        when(providerDao.getProvider("111111")).thenReturn(prescriber);
        String offered = RxSatelliteClinicAddress.html("Dr A", "North Site", "2 North Ave", "Barrie", "ON", "L4M 1A1",
                "705-555-1111", "705-555-2222", telLabel(request), faxLabel(request));
        request.setParameter("useSC", "true");
        request.setParameter("scAddress", offered);

        try {
            CarlosProperties.getInstance().setProperty("multisites", "true");
            when(siteDao.getActiveSitesByProviderNo("111111")).thenReturn(List.of(northSite()));

            HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

            assertThat(bound.getParameter("useSC")).isEqualTo("true");
            verify(siteDao).getActiveSitesByProviderNo("111111");
            verify(siteDao, never()).getActiveSitesByProviderNo("999998");
        } finally {
            restoreProperty("multisites", previousMultisites);
        }
    }

    @Test
    @DisplayName("should print the clinic's official fax, never the outgoing line the request names")
    void shouldBindClinicFax_toClinicOfficialFax() throws Exception {
        MockHttpServletRequest request = createFaxRequest(); // clinicFax 4165553434 = the sending line
        stubStoredSignature();
        stubPrescriberClinic(); // clinic row fax 9055550009

        assertThat(new FrmCustomedPDFServlet().bindFaxContentToRecord(request).getParameter("clinicFax")).isEqualTo("905-555-0009");

        // The prescriber's own faxnumber preference wins over the clinic row, as on the preview.
        UserProperty faxPreference = new UserProperty();
        faxPreference.setProviderNo("999998");
        faxPreference.setName("faxnumber");
        faxPreference.setValue("9055551234");
        when(userPropertyDao.getProp("999998", "faxnumber")).thenReturn(faxPreference);
        assertThat(new FrmCustomedPDFServlet().bindFaxContentToRecord(request).getParameter("clinicFax")).isEqualTo("905-555-1234");
    }

    @Test
    @DisplayName("should keep a satellite block whose clinic text needed HTML encoding")
    void shouldKeepSatelliteClinic_whenBlockTextWasHtmlEncoded() throws Exception {
        String previousMultisites = (String) CarlosProperties.getInstance().get("multisites");
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        stubPrescriberClinic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        Site site = northSite();
        site.setName("Smith & Jones");
        // Also accept an already-open legacy page that posted raw text, but bind encoded fields.
        String posted = org.apache.commons.text.StringEscapeUtils.unescapeHtml4(RxSatelliteClinicAddress.html("Dr A",
                "Smith & Jones", "2 North Ave", "Barrie", "ON", "L4M 1A1", "705-555-1111", "705-555-2222", telLabel(request), faxLabel(request)));
        request.setParameter("useSC", "true");
        request.setParameter("scAddress", posted);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            CarlosProperties.getInstance().setProperty("multisites", "true");
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(site));

            HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

            assertThat(bound.getParameter("useSC")).isEqualTo("true");
            assertThat(FrmCustomedPDFServlet.parseSCAddress(bound.getParameter("scAddress")).get("clinicName"))
                    .isEqualTo("Smith & Jones\n2 North Ave\nBarrie, ON L4M 1A1");
        } finally {
            restoreProperty("multisites", previousMultisites);
        }
    }

    @Test
    @DisplayName("should render the offered block, not the request's entity-spelled copy of it")
    void shouldRenderOfferedBlock_whenRequestSpellsItWithEntities() throws Exception {
        String previousMultisites = (String) CarlosProperties.getInstance().get("multisites");
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        stubPrescriberClinic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        Site site = northSite();
        site.setName("Smith & Jones");
        String wire = org.apache.commons.text.StringEscapeUtils.unescapeHtml4(RxSatelliteClinicAddress.html("Dr A",
                "Smith & Jones", "2 North Ave", "Barrie", "ON", "L4M 1A1", "705-555-1111", "705-555-2222", telLabel(request), faxLabel(request)));
        // Same clinic, but the ampersand spelled as a numeric entity: it matches after decoding, yet
        // this spelling must never reach the parser and print as "&#38;".
        request.setParameter("useSC", "true");
        request.setParameter("scAddress", wire.replace("Smith & Jones", "Smith &#38; Jones"));

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            CarlosProperties.getInstance().setProperty("multisites", "true");
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(site));

            HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

            assertThat(bound.getParameter("useSC")).isEqualTo("true");
            assertThat(FrmCustomedPDFServlet.parseSCAddress(bound.getParameter("scAddress")).get("clinicName"))
                    .isEqualTo("Smith & Jones\n2 North Ave\nBarrie, ON L4M 1A1");
        } finally {
            restoreProperty("multisites", previousMultisites);
        }
    }

    @Test
    @DisplayName("should strip whichever localized label precedes the satellite telephone and fax")
    void shouldStripLocalizedLabels_whenParsingSatelliteBlock() {
        String block = RxSatelliteClinicAddress.html("Dr A", "Site Nord", "2 rue Nord", "Gatineau", "QC", "J8X 1A1",
                "8195551111", "8195552222", "T&eacute;l", "T&eacute;l&eacute;copieur");

        java.util.HashMap<String, String> parsed = FrmCustomedPDFServlet.parseSCAddress(block);

        assertThat(parsed.get("clinicTel")).isEqualTo("8195551111");
        assertThat(parsed.get("clinicFax")).isEqualTo("8195552222");
        assertThat(parsed.get("clinicName")).isEqualTo("Site Nord\n2 rue Nord\nGatineau, QC J8X 1A1");
    }

    @Test
    void shouldDecodeSatelliteFields_afterSplittingStructure() {
        String block = RxSatelliteClinicAddress.html("Dr &lt;/b&gt; A", "North <br> &amp; </b> Clinic",
                "2 <br> North Ave", "City </b>", "ON", "P1P 1P1", "123<br>456", "789</b>012",
                "T&eacute;l", "Fax");
        java.util.HashMap<String, String> parsed = FrmCustomedPDFServlet.parseSCAddress(block);
        assertThat(parsed.get("clinicName"))
                .isEqualTo("North <br> &amp; </b> Clinic\n2 <br> North Ave\nCity </b>, ON P1P 1P1");
        assertThat(parsed.get("clinicTel")).isEqualTo("123<br>456");
        assertThat(parsed.get("clinicFax")).isEqualTo("789</b>012");
    }

    @Test
    void shouldPreserveConfiguredSatelliteDelimiterText_whenBindingAndParsing() throws Exception {
        String previousMultisites = (String) CarlosProperties.getInstance().get("multisites");
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        stubPrescriberClinic();
        Site site = northSite();
        site.setName("North <br> &amp; </b> Clinic");
        String offered = RxSatelliteClinicAddress.html("Dr A", site.getName(), site.getAddress(), site.getCity(),
                site.getProvince(), site.getPostal(), site.getPhone(), site.getFax(), telLabel(request), faxLabel(request));
        request.setParameter("useSC", "true");
        request.setParameter("scAddress", offered);
        try {
            CarlosProperties.getInstance().setProperty("multisites", "true");
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(site));
            HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);
            assertThat(bound.getParameter("useSC")).isEqualTo("true");
            assertThat(FrmCustomedPDFServlet.parseSCAddress(bound.getParameter("scAddress")).get("clinicName"))
                    .isEqualTo("North <br> &amp; </b> Clinic\n2 North Ave\nBarrie, ON L4M 1A1");
        } finally {
            restoreProperty("multisites", previousMultisites);
        }
    }

    @Test
    @DisplayName("should let an unexpected privilege-lookup failure abort the fax instead of deferring it")
    void shouldPropagateFailure_whenPrivilegeLookupFailsUnexpectedly() throws Exception {
        stubStoredSignature();
        Prescription prescription = prescriptionDao.find(SCRIPT_ID);
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq(SecurityInfoManager.READ), eq(String.valueOf(DEMOGRAPHIC_NO))))
                .thenThrow(new IllegalStateException("datasource down"));

        assertThatThrownBy(() -> new FrmCustomedPDFServlet().isFaxDeniedByPrivilege(prescription, mock(LoggedInInfo.class)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("should decide the satellite flag from the block alone, whatever case the request spelled it in")
    void shouldRebindSatelliteFlag_fromOfferedBlockNotRequestCase() throws Exception {
        String previousMultisites = (String) CarlosProperties.getInstance().get("multisites");
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        stubPrescriberClinic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        // generatePDFDocumentBytes reads useSC case-insensitively, so "TrUe" with a forged block would
        // reach parseSCAddress if the flag were only rewritten when spelled "true".
        String forged = RxSatelliteClinicAddress.html("Dr A", "Forged Site", "2 Forged Rd", "Forgedville", "ZZ", "Z0Z 0Z0",
                "4165550002", "4165550003", telLabel(request), faxLabel(request));
        request.setParameter("useSC", "TrUe");
        request.setParameter("scAddress", forged);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            CarlosProperties.getInstance().setProperty("multisites", "true");
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(northSite()));

            HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

            assertThat(bound.getParameter("useSC")).isEqualTo("false");
            assertThat(bound.getParameter("scAddress")).isEmpty();
        } finally {
            restoreProperty("multisites", previousMultisites);
        }
    }

    @Test
    @DisplayName("should fall back to the main clinic when the satellite block was never offered")
    void shouldDropSatelliteClinic_whenBlockIsNotOffered() throws Exception {
        String previousMultisites = (String) CarlosProperties.getInstance().get("multisites");
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        stubPrescriberClinic();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        // A well-formed block for a clinic this provider has no site for.
        String forged = RxSatelliteClinicAddress.html("Dr A", "Forged Site", "2 Forged Rd", "Forgedville", "ZZ", "Z0Z 0Z0",
                "4165550002", "4165550003", telLabel(request), faxLabel(request));
        request.setParameter("useSC", "true");
        request.setParameter("scAddress", forged);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            CarlosProperties.getInstance().setProperty("multisites", "true");
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(northSite()));

            HttpServletRequest bound = privateDiagnostics(() -> new FrmCustomedPDFServlet().bindFaxContentToRecord(request));

            assertThat(bound.getParameter("useSC")).isEqualTo("false");
            assertThat(bound.getParameter("scAddress")).isEmpty();
            assertThat(bound.getParameter("clinicName")).startsWith("Record Clinic");
        } finally {
            restoreProperty("multisites", previousMultisites);
        }
    }

    private static LoggedInInfo providerSession(String number, String firstName, String lastName) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setFirstName(firstName);
        provider.setLastName(lastName);
        LoggedInInfo caller = new LoggedInInfo();
        caller.setLoggedInProvider(provider);
        return caller;
    }

    @ParameterizedTest
    @CsvSource({"false, 2026-01-02", "true, 2026-01-02", "false, ''", "true, ''"})
    void shouldAttributeReprintToCallerAndKeepOriginalSigner_whenCoveringAnotherProvider(
            boolean fax, String originalDate, @TempDir Path tempDir) throws Exception {
        MockHttpServletRequest request = fax ? createFaxRequest() : createPreviewRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        request.setParameter("rxPageSize", fax ? "PageSize.A6" : "PageSize.HALFLETTER");
        request.setPreferredLocales(List.of(java.util.Locale.ENGLISH));
        stubStoredSignature();
        stubRecordDemographic();
        stubPrescriberClinic();
        stubActiveFaxConfig();
        Prescription record = prescriptionDao.find(SCRIPT_ID);
        record.setDatePrinted(originalDate.isEmpty() ? null : java.sql.Date.valueOf(originalDate));
        record.setDatesReprinted("2026-02-03 10:00:00;111111");
        reviewRows(request);
        startReprint(request, DEMOGRAPHIC_NO);
        request.setParameter("previewCommentHash", RxSourceVersionValidator.commentDigest(record.getComments()));
        request.setParameter("previewSignatureId", String.valueOf(record.getDigitalSignatureId()));
        request.setParameter("previewMedication", RxPrescriptionData.getFullOutLine(RECORD_DRUG_LINE));
        request.setParameter("rxReprint", "true");
        request.setParameter("origPrintDate", originalDate);
        request.setParameter("numPrints", "2");
        request.setParameter("sigDoctorName", "Ann Prescriber");
        LoggedInInfo caller = providerSession("111111", "Clare", "Covering");
        try (PDDocument pdf = Loader.loadPDF(renderPrescription(request, caller, fax, tempDir))) {
            String text = new PDFTextStripper().getText(pdf);
            assertThat(StringUtils.normalizeSpace(text))
                    .contains("Reprint by Clare Covering", "Times Printed: 2",
                            "Originally Printed: " + (originalDate.isEmpty() ? "Unknown" : originalDate))
                    .doesNotContain("Reprint by Ann Prescriber");
            assertThat(StringUtils.countMatches(text, "Ann Prescriber")).isGreaterThanOrEqualTo(2);
            assertSignatureClear(pdf, 1, 4);
        }
    }

    private byte[] renderPrescription(MockHttpServletRequest request, LoggedInInfo caller, boolean fax,
                                      Path tempDir) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxDir = CarlosProperties.getInstance().getProperty("fax_file_location");
        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDir.toString());
            Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());
            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));
            serviceAs(servlet, request, response, caller);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            if (fax) assertThat(response.getContentAsString()).contains("fax-success");
            return fax ? Files.readAllBytes(faxDir.resolve("prescription_rx-123.pdf")) : response.getContentAsByteArray();
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxDir);
        }
    }

    @Test
    void shouldReportPrintFailure_whenReprintActorIsMissing() throws Exception {
        MockHttpServletRequest request = createPreviewRequest();
        request.setParameter("rxReprint", "true");
        request.setParameter("origPrintDate", "2026-01-02");
        request.setParameter("numPrints", "2");
        stubStoredSignature();
        MockHttpServletResponse response = new MockHttpServletResponse();
        storeLayoutFixture(request);
        serviceAs(new FrmCustomedPDFServlet(), request, response, providerSession("111111", null, null));

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getContentAsString()).contains("error occurred generating the PDF");
    }

    @Test
    void shouldRefuseReprintFax_whenCallerHasNoDisplayName() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        stubStoredSignature();
        stubRecordDemographic();
        Prescription record = prescriptionDao.find(SCRIPT_ID);
        record.setDatePrinted(java.sql.Date.valueOf("2026-01-02"));
        startReprint(request, DEMOGRAPHIC_NO);
        MockHttpServletResponse response = new MockHttpServletResponse();
        serviceAs(new FrmCustomedPDFServlet(), request, response, providerSession("111111", "", ""));

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getContentAsString()).contains("fax-failure");
        verifyFaxWasNotQueued();
    }

    @Test
    void shouldRefuseHalfLetter_whenAnotherWindowHasReprintedTheSameScript() throws Exception {
        stubStoredSignature();
        var request = createPreviewRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        request.setParameter("previewSignatureId", String.valueOf(SIGNATURE_ID));
        request.setParameter("rxReprint", "true");
        request.setParameter("origPrintDate", "");
        request.setParameter("numPrints", "2");
        var record = prescriptionDao.find(SCRIPT_ID);
        record.setDatesReprinted("2026-02-03 10:00:00;111111");
        startReprint(request, DEMOGRAPHIC_NO, SCRIPT_ID);
        reviewRows(request);

        record.setDatesReprinted("2026-02-03 10:00:00;111111,2026-02-03 11:00:00;111111");
        var response = new MockHttpServletResponse();
        serviceWithQrCode(request, response, qrCodes -> {
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            qrCodes.verifyNoInteractions();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"another script", "date", "date added", "date removed", "date omitted", "count", "first print"})
    void shouldRequireFreshCarlosRxReview_whenTheReprintFooterChanges(String change) throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.setServletPath("/carlosrx/createcustomedpdf");
        stubStoredSignature();
        stubRecordDemographic();
        Prescription record = prescriptionDao.find(SCRIPT_ID);
        Date printed = "date added".equals(change) || "date omitted".equals(change)
                ? null : new GregorianCalendar(2026, 0, 2).getTime();
        String reviewedDate = java.util.Objects.toString(printed, "");
        record.setDatePrinted(printed);
        record.setDatesReprinted("2026-02-03");
        reviewRows(request);
        startReprint(request, DEMOGRAPHIC_NO, SCRIPT_ID);
        request.setParameter("previewCommentHash", RxSourceVersionValidator.commentDigest(record.getComments()));
        request.setParameter("previewSignatureId", String.valueOf(record.getDigitalSignatureId()));
        request.setParameter("previewMedication", RxPrescriptionData.getFullOutLine(RECORD_DRUG_LINE));
        request.setParameter("rxReprint", "true");
        request.setParameter("origPrintDate", reviewedDate);
        request.setParameter("numPrints", "2");
        FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
        HttpServletRequest reviewed = servlet.bindFaxContentToRecord(request);
        assertThat(reviewed.getParameter("rxReprint")).isEqualTo("true");
        assertThat(reviewed.getParameter("origPrintDate")).isEqualTo(reviewedDate);
        assertThat(reviewed.getParameter("numPrints")).isEqualTo("2");

        switch (change) {
            case "another script" -> startReprint(request, DEMOGRAPHIC_NO, SCRIPT_ID + 1);
            case "date", "date added" -> record.setDatePrinted(new GregorianCalendar(2026, 0, 3).getTime());
            case "date removed" -> record.setDatePrinted(null);
            case "date omitted" -> request.removeParameter("origPrintDate");
            case "count" -> record.setDatesReprinted(null);
            case "first print" -> {
                request.removeParameter("rxReprint");
                request.removeParameter("origPrintDate");
                request.removeParameter("numPrints");
            }
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(caller.getLoggedInProviderNo()).thenReturn("999998");

        serviceAs(servlet, request, response, caller);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getContentAsString()).contains("fax-failure", "data-stale-preview");
        verifyFaxWasNotQueued();
    }

    @Test
    @DisplayName("should fax the record's print history as the reprint annotation when reprinting")
    void shouldBindReprintAnnotation_fromRecordPrintHistory() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.setParameter("rxReprint", "true");
        request.setParameter("origPrintDate", "FORGED DATE");
        request.setParameter("numPrints", "77");
        startReprint(request, DEMOGRAPHIC_NO);
        stubStoredSignature();
        Prescription prescription = prescriptionDao.find(SCRIPT_ID);
        Date firstPrinted = new GregorianCalendar(2026, 0, 2).getTime();
        prescription.setDatePrinted(firstPrinted);
        prescription.setDatesReprinted("2026-02-03"); // reprinted once: printed twice in all
        stubRecordDrugs(prescription, drugRow(5, RECORD_DRUG_LINE));

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        assertThat(bound.getParameter("rxReprint")).isEqualTo("true");
        assertThat(bound.getParameter("origPrintDate")).isEqualTo(String.valueOf(firstPrinted));
        assertThat(bound.getParameter("numPrints")).isEqualTo("2");
    }

    @Test
    @DisplayName("should blank the reprint annotation when only another patient is being reprinted")
    void shouldBlankReprintAnnotation_whenAnotherPatientIsReprinting() throws Exception {
        // Reprint state is per patient (#3908): a reprint open in another patient's window must
        // not annotate this prescription's fax.
        MockHttpServletRequest request = createFaxRequest();
        request.setParameter("rxReprint", "true");
        startReprint(request, DEMOGRAPHIC_NO + 1);
        stubStoredSignature();
        Prescription prescription = prescriptionDao.find(SCRIPT_ID);
        prescription.setDatePrinted(new GregorianCalendar(2026, 0, 2).getTime());
        stubRecordDrugs(prescription, drugRow(5, RECORD_DRUG_LINE));

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        assertThat(bound.getParameter("rxReprint")).isEqualTo("false");
        assertThat(bound.getParameter("origPrintDate")).isEmpty();
    }

    private static void startReprint(MockHttpServletRequest request, int demographicNo) {
        startReprint(request, demographicNo, SCRIPT_ID);
    }

    private static void startReprint(MockHttpServletRequest request, int demographicNo, int scriptId) {
        io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean reprinted =
                new io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean();
        reprinted.setDemographicNo(demographicNo);
        RxPrescriptionData.Prescription row = new RxPrescriptionData.Prescription(5, "999998", demographicNo);
        row.setScript_no(String.valueOf(scriptId));
        reprinted.getStashList().add(row);
        io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace.store(request.getSession(), reprinted, "");
    }

    @Test
    @DisplayName("should blank the reprint annotation when this session is not reprinting")
    void shouldBlankReprintAnnotation_whenNotReprinting() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        request.setParameter("rxReprint", "true");
        request.setParameter("origPrintDate", "FORGED DATE");
        request.setParameter("numPrints", "77");
        stubStoredSignature();

        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);

        assertThat(bound.getParameter("rxReprint")).isEqualTo("false");
        assertThat(bound.getParameter("origPrintDate")).isEmpty();
        assertThat(bound.getParameter("numPrints")).isEmpty();
    }

    /** The prescriber 999998 and the clinic row RxProviderData composes the clinic header from. */
    private void stubPrescriberClinic() {
        Clinic clinic = new Clinic();
        clinic.setClinicName("Record Clinic (123456)");
        clinic.setClinicAddress("10 Record Rd");
        clinic.setClinicCity("Hamilton");
        clinic.setClinicProvince("ON");
        clinic.setClinicPostal("L8S 4L8");
        clinic.setClinicPhone("9055550000");
        clinic.setClinicFax("9055550009");
        when(clinicDao.getClinic()).thenReturn(clinic);
        io.github.carlos_emr.carlos.commn.model.Provider prescriber = new io.github.carlos_emr.carlos.commn.model.Provider();
        prescriber.setProviderNo("999998");
        prescriber.setFirstName("Ann");
        prescriber.setLastName("Prescriber");
        when(providerDao.getProvider("999998")).thenReturn(prescriber);
    }

    private static Site northSite() {
        Site site = new Site();
        site.setName("North Site");
        site.setAddress("2 North Ave");
        site.setCity("Barrie");
        site.setProvince("ON");
        site.setPostal("L4M 1A1");
        site.setPhone("7055551111");
        site.setFax("7055552222");
        return site;
    }

    private static String telLabel(HttpServletRequest request) {
        return SafeEncode.forHtml(LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(request), "RxPreview.msgTel"));
    }

    private static String faxLabel(HttpServletRequest request) {
        return SafeEncode.forHtml(LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(request), "RxPreview.msgFax"));
    }

    /** Give layout fixtures a corresponding persisted prescription for the print path. */
    private void storeLayoutFixture(MockHttpServletRequest request) {
        var record = prescriptionDao.find(SCRIPT_ID);
        record.setComments(request.getParameter("additNotes"));
        if ("true".equals(request.getParameter("rxReprint"))) {
            startReprint(request, DEMOGRAPHIC_NO);
            record.setDatePrinted(java.sql.Date.valueOf(request.getParameter("origPrintDate")));
            record.setDatesReprinted("2026-06-03 10:00:00;999998");
        } else {
            record.setDatePrinted(null);
            record.setDatesReprinted(null);
        }
        String[] lines = request.getParameter("rx").split("\n\n");
        Drug[] drugs = new Drug[lines.length];
        for (int i = 0; i < lines.length; i++) drugs[i] = drugRow(i + 5, lines[i]);
        stubRecordDrugs(record, drugs);
    }

    private MockHttpServletRequest createPreviewRequest() {
        MockHttpServletRequest request = createFaxRequest();
        request.removeParameter("__method");
        stubRecordDemographic();
        stubPrescriberClinic();
        return request;
    }

    private MockHttpServletRequest createFaxRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/form/frmcustomedpdf");
        request.addParameter("__method", "oscarRxFax");
        request.addParameter("pdfId", "rx-123");
        request.addParameter("pharmaFax", "4165551212");
        request.addParameter("clinicFax", "4165553434");
        request.addParameter("pharmaName", "Test Pharmacy");
        request.addParameter("demographic_no", "1");
        request.addParameter("clinicName", "Test Clinic");
        request.addParameter("clinicPhone", "4165550000");
        request.addParameter("patientName", "Test Patient");
        request.addParameter("patientAddress", "123 Test Street");
        request.addParameter("patientCityPostal", "Toronto ON");
        request.addParameter("patientPhone", "4165559999");
        request.addParameter("sigDoctorName", "Dr Test");
        request.addParameter("rxDate", "2026-06-19");
        request.addParameter("rx", "Test prescription");
        request.addParameter("scriptId", "1");
        return request;
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }

    @Test
    @DisplayName("should omit the reprint annotation for a different script of the same patient")
    void shouldBlankReprintAnnotation_whenAnotherScriptIsReprinting() throws Exception {
        MockHttpServletRequest request = createFaxRequest();
        startReprint(request, DEMOGRAPHIC_NO);
        io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace.find(request.getSession(), DEMOGRAPHIC_NO)
                .bean().getStashItem(0).setScript_no(String.valueOf(SCRIPT_ID + 1));
        stubStoredSignature();
        Prescription prescription = prescriptionDao.find(SCRIPT_ID);
        prescription.setDatePrinted(new GregorianCalendar(2026, 0, 2).getTime());
        stubRecordDrugs(prescription, drugRow(5, RECORD_DRUG_LINE));
        HttpServletRequest bound = new FrmCustomedPDFServlet().bindFaxContentToRecord(request);
        assertThat(bound.getParameter("rxReprint")).isEqualTo("false");
        assertThat(bound.getParameter("origPrintDate")).isEmpty();
    }

    @Test
    @DisplayName("should print Chinese, Japanese and Korean record text in every Rx section, with embedded fonts")
    void shouldPrintCjkRecordText_inEveryRxSection(@TempDir Path tempDir) throws Exception {
        // Issue #5046: every section was drawn in DejaVu alone, which has no CJK characters, so a
        // valid prescription PDF went out with the patient, pharmacy, drug and prescriber names
        // missing those characters. All values are synthetic.
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousFaxFileLocation = CarlosProperties.getInstance().getProperty("fax_file_location");
        Path documentDir = Files.createDirectory(tempDir.resolve("documents"));
        Path faxDir = Files.createDirectory(tempDir.resolve("fax"));
        io.github.carlos_emr.carlos.commn.model.PharmacyInfo pharmacy =
                new io.github.carlos_emr.carlos.commn.model.PharmacyInfo();
        pharmacy.setName("FAKE-药房 Łukasz");
        pharmacy.setAddress("FAKE 2 さくら通り");
        pharmacy.setFax("4165551212");
        io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao pharmacyInfoDao =
                mock(io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao.class);
        when(pharmacyInfoDao.getPharmacy(7)).thenReturn(pharmacy);
        registerMock(io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao.class, pharmacyInfoDao);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao.class));
        MockHttpServletRequest request = createFaxRequest();
        request.addParameter("pharmacyInfo", "7");
        MockHttpServletResponse response = new MockHttpServletResponse();
        stubStoredSignature();
        Prescription prescription = prescriptionDao.find(SCRIPT_ID);
        prescription.setComments("FAKE-备注 with food");
        stubRecordDrugs(prescription, drugRow(5, "FAKE-阿莫西林 500 mg\n1 cap PO TID"));
        ProviderExt signature = new ProviderExt();
        signature.setSignature("Dr FAKE-김민준");
        when(providerExtDao.find("999998")).thenReturn(signature);
        stubActiveFaxConfig();
        stubRecordDemographic();
        Demographic patient = demographicManager.getDemographic(null, DEMOGRAPHIC_NO);
        patient.setLastName("FAKE-陈");
        patient.setFirstName("小明");
        patient.setAddress("1 北京路");
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedStatic<PrescriptionQrCodeUIBean> qrCodeMock = mockStatic(PrescriptionQrCodeUIBean.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            qrCodeMock.when(() -> PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider("999998"))
                    .thenReturn(false);
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            CarlosProperties.getInstance().setProperty("fax_file_location", faxDir.toString());

            FrmCustomedPDFServlet servlet = new FrmCustomedPDFServlet();
            servlet.init(new MockServletConfig(new MockServletContext()));
            servlet.service(request, response);

            assertThat(response.getContentAsString()).contains("fax-success");
            try (org.apache.pdfbox.pdmodel.PDDocument pdf = org.apache.pdfbox.Loader.loadPDF(
                    documentDir.resolve("prescription_rx-123.pdf").toFile())) {
                String pdfText = new org.apache.pdfbox.text.PDFTextStripper().getText(pdf);
                assertThat(pdfText).contains("FAKE-药房 Łukasz", "FAKE 2 さくら通り", "FAKE-陈", "小明", "1 北京路",
                        "FAKE-阿莫西林 500 mg", "FAKE-备注 with food");
                // The prescriber heading and the name drawn under the signature line.
                assertThat(pdfText.split("Dr FAKE-김민준", -1)).as("prescriber name occurrences").hasSizeGreaterThanOrEqualTo(3);
                var resources = pdf.getPage(0).getResources();
                for (var name : resources.getFontNames()) {
                    assertThat(resources.getFont(name).isEmbedded()).as("%s embedded", resources.getFont(name).getName())
                            .isTrue();
                }
            }
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocumentDir);
            restoreProperty("fax_file_location", previousFaxFileLocation);
        }
    }

}
