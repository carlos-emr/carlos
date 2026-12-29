/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.report.pageUtil;

import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfString;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link GenerateEnvelopesController}: the empty-selection guard, the in-memory PDF
 * download contract, and encoding of the printer-name preference (issue #3963).
 */
@DisplayName("GenerateEnvelopesController")
@Tag("unit")
@Tag("report")
class GenerateEnvelopesControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    private SecurityInfoManager securityInfoManager;
    private DemographicManager demographicManager;
    private UserPropertyDAO userPropertyDao;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        demographicManager = mock(DemographicManager.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(DemographicManager.class, demographicManager);
        registerMock(UserPropertyDAO.class, userPropertyDao);
        // DemographicData resolves this at construction; the envelope path never uses it.
        registerMock(DemographicCustDao.class, mock(DemographicCustDao.class));

        request = new MockHttpServletRequest(new org.springframework.mock.web.MockServletContext("src/main/webapp", new org.springframework.core.io.FileSystemResourceLoader()), "GET", "/carlos/report/GenerateEnvelopes");
        request.getSession().setAttribute("user", "999998");
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_report"), eq("r"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    /** Reads the document-level open-action JavaScript back out of a generated PDF. */
    private static String openActionScript(byte[] pdf) throws Exception {
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary openAction = reader.getCatalog().getAsDict(PdfName.OPENACTION);
            PdfObject js = PdfReader.getPdfObject(openAction.get(PdfName.JS));
            if (js.isStream()) {
                return new String(PdfReader.getStreamBytes((PRStream) js), StandardCharsets.ISO_8859_1);
            }
            return ((PdfString) js).toUnicodeString();
        }
    }

    private static Demographic patient(String first, String last) {
        Demographic d = new Demographic();
        d.setFirstName(first);
        d.setLastName(last);
        d.setAddress("1 FAKE Street");
        d.setCity("Toronto");
        d.setProvince("ON");
        d.setPostal("M1M 1M1");
        return d;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldRenderFailureOnlyBeforeCommit_whenEnvelopeDownloadFails(boolean committed) {
        response = new MockHttpServletResponse() {
            @Override public jakarta.servlet.ServletOutputStream getOutputStream() {
                return new jakarta.servlet.ServletOutputStream() {
                    @Override public boolean isReady() { return true; }
                    @Override public void setWriteListener(jakarta.servlet.WriteListener listener) { }
                    @Override public void write(int value) throws java.io.IOException {
                        setCommitted(committed);
                        throw new java.io.IOException("injected download failure");
                    }
                };
            }
        };
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.addParameter("demos", "1");
        when(demographicManager.getDemographic(loggedInInfo, "1")).thenReturn(patient("FAKE-Ann", "FAKE-Smith"));

        assertThat(newController(GenerateEnvelopesController.class).execute()).isEqualTo(committed ? PageSupport.NONE : PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(committed ? 200 : 500);
        assertThat(request.getAttribute("envelopeGenerationFailed")).isEqualTo(committed ? null : Boolean.TRUE);
        if (!committed) {
            assertThat(response.getContentType()).isNull();
            assertThat(response.getHeader("Content-Disposition")).isNull();
        }
    }

    @Nested
    @DisplayName("empty or unusable selection")
    class EmptySelection {

        @Test
        @DisplayName("should redisplay the letters page when no demos parameter is sent")
        void shouldReturnInput_whenDemosParameterMissing() {
            String result = newController(GenerateEnvelopesController.class).execute();

            assertThat(result).isEqualTo(PageSupport.INPUT);
            assertThat(request.getAttribute(GenerateEnvelopesController.NO_PATIENTS_SELECTED_ATTRIBUTE))
                    .isEqualTo(Boolean.TRUE);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getContentType()).isNull();
            verifyNoInteractions(demographicManager, userPropertyDao);
        }

        @Test
        @DisplayName("should redisplay the letters page when every demos value is blank, non-numeric or unknown")
        void shouldReturnInput_whenNoDemographicResolves() {
            request.addParameter("demos", "", "abc", "12;DROP", "99");
            when(demographicManager.getDemographic(loggedInInfo, "99")).thenReturn(null);

            String result = newController(GenerateEnvelopesController.class).execute();

            assertThat(result).isEqualTo(PageSupport.INPUT);
            assertThat(request.getAttribute(GenerateEnvelopesController.NO_PATIENTS_SELECTED_ATTRIBUTE))
                    .isEqualTo(Boolean.TRUE);
            assertThat(response.getContentAsByteArray()).isEmpty();
            verify(demographicManager).getDemographic(loggedInInfo, "99");
            verify(demographicManager, never()).getDemographic(eq(loggedInInfo), eq("abc"));
            verifyNoInteractions(userPropertyDao);
        }

        @Test
        @DisplayName("should ignore non-ASCII digits in demos values")
        void shouldSkipDemo_forNonAsciiDigits() {
            request.addParameter("demos", "١٢٣");

            String result = newController(GenerateEnvelopesController.class).execute();

            assertThat(result).isEqualTo(PageSupport.INPUT);
            verifyNoInteractions(demographicManager);
        }
    }

    @Test
    void shouldRefusePartialEnvelope_whenAnySelectedPatientIsUnavailable() {
        request.addParameter("demos", "1", "abc", "9999999999");
        when(demographicManager.getDemographic(loggedInInfo, "1")).thenReturn(patient("FAKE-Ann", "FAKE-Smith"));
        assertThat(newController(GenerateEnvelopesController.class).execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("letterSelectionIncomplete")).isEqualTo(Boolean.TRUE);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(userPropertyDao);
    }

    @Nested
    @DisplayName("PDF download")
    class PdfDownload {

        @Test
        @DisplayName("should stream a PDF and return NONE when a patient is selected")
        void shouldStreamPdfAndReturnNone_whenPatientSelected() {
            request.addParameter("demos", "1", "2");
            when(demographicManager.getDemographic(loggedInInfo, "1")).thenReturn(patient("FAKE-Ann", "FAKE-Smith"));
            when(demographicManager.getDemographic(loggedInInfo, "2")).thenReturn(patient("FAKE-Bob", "FAKE-Jones"));

            String result = newController(GenerateEnvelopesController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            byte[] body = response.getContentAsByteArray();
            assertThat(new String(body, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
            assertThat(response.getContentLength()).isEqualTo(body.length);
            assertThat(response.getHeader("Content-Disposition")).startsWith("filename=\"envelopePDF-");
            assertThat(request.getAttribute(GenerateEnvelopesController.NO_PATIENTS_SELECTED_ATTRIBUTE)).isNull();
        }

        @Test
        @DisplayName("should embed the encoded printer name in the PDF open action")
        void shouldUsePrinterPreference_whenConfigured() throws Exception {
            request.addParameter("demos", "1");
            when(demographicManager.getDemographic(loggedInInfo, "1")).thenReturn(patient("FAKE-Ann", "FAKE-Smith"));
            UserProperty printer = new UserProperty();
            printer.setValue("Envelope Printer");
            when(userPropertyDao.getProp("999998", UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE)).thenReturn(printer);
            UserProperty silent = new UserProperty();
            silent.setValue("YES");
            when(userPropertyDao.getProp("999998", UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE_SILENT_PRINT))
                    .thenReturn(silent);

            String result = newController(GenerateEnvelopesController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            String script = openActionScript(response.getContentAsByteArray());
            assertThat(script).contains("params.printerName='Envelope\\x20Printe\\x72';")
                    .contains("interactionLevel.silent");
        }

        @Test
        @DisplayName("should throw SecurityException without _report read")
        void shouldThrowSecurityException_whenReportPrivilegeMissing() {
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_report"), eq("r"), isNull()))
                    .thenReturn(false);
            request.addParameter("demos", "1");

            var action = newController(GenerateEnvelopesController.class);
        assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_report)");
            verifyNoInteractions(demographicManager, userPropertyDao);
        }
    }

    @Nested
    @DisplayName("helpers")
    class Helpers {

        @Test
        @DisplayName("should escape quotes in the printer name so it cannot leave the JS string")
        void shouldEncodePrinterName_withQuoteBreakout() {
            String script = GenerateEnvelopesController.buildAutoPrintScript("x';app.alert(1);//", false);

            assertThat(script).doesNotContain("x';app.alert");
            assertThat(script).contains("params.printerName='x\\x27;app.alert(1);\\/\\/';");
            assertThat(script).endsWith("this.print(params);");
            assertThat(script).doesNotContain("interactionLevel.silent");
        }

        @Test
        @DisplayName("should return no script when no printer is configured")
        void shouldReturnEmptyScript_whenPrinterBlank() {
            assertThat(GenerateEnvelopesController.buildAutoPrintScript("", true)).isEmpty();
            assertThat(GenerateEnvelopesController.buildAutoPrintScript(null, true)).isEmpty();
        }

        @Test
        @DisplayName("should render missing name and address parts as empty text")
        void shouldFormatLabel_withoutNullLiterals() {
            Demographic d = new Demographic();
            d.setFirstName("FAKE-Ann");

            String label = GenerateEnvelopesController.formatEnvelopeLabel(d);

            assertThat(label).doesNotContain("null");
            assertThat(label).isEqualTo("FAKE-Ann \n\n, \n");
        }

        @Test
        @DisplayName("should format a full mailing block on four lines")
        void shouldFormatLabel_forCompleteAddress() {
            assertThat(GenerateEnvelopesController.formatEnvelopeLabel(patient("FAKE-Ann", "FAKE-Smith")))
                    .isEqualTo("FAKE-Ann FAKE-Smith\n1 FAKE Street\nToronto, ON\nM1M 1M1");
        }

        // The province lists store CA-BC and US-WA; older charts hold the bare symbol or typed text.
        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({"CA-BC,BC", "ON,ON", "US-WA,US-WA", "NOVA SCOTIA,NOVA SCOTIA",
                "CA-,CA-", "'',''"})
        void shouldPrintCanadianProvinceSymbol_forStoredProvince(String stored, String printed) {
            Demographic d = patient("FAKE-Ann", "FAKE-Smith");
            d.setProvince(stored);

            assertThat(GenerateEnvelopesController.formatEnvelopeLabel(d))
                    .isEqualTo("FAKE-Ann FAKE-Smith\n1 FAKE Street\nToronto, " + printed + "\nM1M 1M1");
        }
    }

    @Test
    void shouldPreserveAccentedAndCyrillicNames_inEnvelopePdf() throws Exception {
        var action = newController(GenerateEnvelopesController.class);
        var patient = patient("Łukasz", "Жуков");
        byte[] bytes = action.renderEnvelopes(java.util.List.of(patient), "");
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf)).contains("Łukasz", "Жуков");
        }
    }

    @Test
    void shouldKeepLongAddressesOnOnePagePerPatient_withoutDroppingText() throws Exception {
        var first = patient("Aleksandra ".repeat(5), "Kowalska ".repeat(6));
        first.setAddress("Long street name ".repeat(4));
        first.setCity("Long city name ".repeat(4));
        byte[] bytes = newController(GenerateEnvelopesController.class).renderEnvelopes(java.util.List.of(first, patient("Bob", "Jones")), "");
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
            String text = new org.apache.pdfbox.text.PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
            assertThat(text).contains(first.getFirstName().trim(), first.getLastName().trim(), first.getAddress().trim(), first.getCity().trim(), "Bob Jones");
        }
    }

    @Test
    void shouldRefuseUnsupportedGlyphs_withoutReturningAnIncompletePdf() {
        request.addParameter("demos", "1");
        when(demographicManager.getDemographic(loggedInInfo, "1")).thenReturn(patient("𠀀", "Test"));
        assertThat(newController(GenerateEnvelopesController.class).execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(request.getAttribute("envelopeGenerationFailed")).isEqualTo(Boolean.TRUE);
    }

    @Test
    @DisplayName("should not look up patients for a demos value with surrounding text")
    void shouldSkipDemo_forPartiallyNumericValue() {
        request.addParameter("demos", " 1", "1 ");

        newController(GenerateEnvelopesController.class).execute();

        verify(demographicManager, never()).getDemographic(any(LoggedInInfo.class), anyString());
    }
}
