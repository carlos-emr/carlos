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
package io.github.carlos_emr.carlos.report.service;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfString;
import org.springframework.core.io.FileSystemResourceLoader;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.ServletContextResourceLoader;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PatientEnvelopePdfService}: which patients get an envelope, what stands on it, and the encoding
 * of the printer-name preference (issue #3963).
 */
@DisplayName("PatientEnvelopePdfService")
@Tag("unit")
@Tag("report")
class PatientEnvelopePdfServiceUnitTest {

    private final DemographicManager patients = mock(DemographicManager.class);
    private final UserPropertyDAO preferences = mock(UserPropertyDAO.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final PatientEnvelopePdfService envelopes = new PatientEnvelopePdfService(patients, preferences,
            new ServletContextResourceLoader(new MockServletContext("src/main/webapp", new FileSystemResourceLoader())));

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

    @Test
    void shouldFindPatients_inTheOrderOfTheirNumbers() {
        Demographic ann = patient("FAKE-Ann", "FAKE-Smith");
        Demographic bob = patient("FAKE-Bob", "FAKE-Jones");
        ann.setDemographicNo(2);
        bob.setDemographicNo(1);
        when(patients.getDemographic(user, "2")).thenReturn(ann);
        when(patients.getDemographic(user, "1")).thenReturn(bob);

        assertThat(envelopes.find(user, List.of("2", "99", "1"))).containsExactly(ann, bob);
        verify(patients).getDemographic(user, "99");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "12;DROP", " 1", "1 ", "12345678901", "\u0661\u0662\u0663"})
    void shouldAskForNoPatient_whenTheTextIsNoNumber(String text) {
        assertThat(envelopes.find(user, List.of(text))).isEmpty();
        verify(patients, never()).getDemographic(any(LoggedInInfo.class), anyString());
    }

    @Test
    @DisplayName("should embed the encoded printer name in the PDF open action")
    void shouldUsePrinterPreference_whenConfigured() throws Exception {
        UserProperty printer = new UserProperty();
        printer.setValue("Envelope Printer");
        when(preferences.getProp("999998", UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE)).thenReturn(printer);
        UserProperty silent = new UserProperty();
        silent.setValue("YES");
        when(preferences.getProp("999998", UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE_SILENT_PRINT)).thenReturn(silent);

        byte[] pdf = envelopes.print("999998", List.of(patient("FAKE-Ann", "FAKE-Smith")));

        assertThat(openActionScript(pdf)).contains("params.printerName='Envelope\\x20Printe\\x72';")
                .contains("interactionLevel.silent");
    }

    @Test
    void shouldPrintWithoutAPrinter_whenNoneIsChosen() {
        byte[] pdf = envelopes.print("999998", List.of(patient("FAKE-Ann", "FAKE-Smith")));

        assertThat(new String(pdf, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }

    @Test
    @DisplayName("should escape quotes in the printer name so it cannot leave the JS string")
    void shouldEncodePrinterName_withQuoteBreakout() {
        assertThat(PatientEnvelopePdfService.printScript("x';app.alert(1);//", false))
                .doesNotContain("x';app.alert")
                .contains("params.printerName='x\\x27;app.alert(1);\\/\\/';")
                .endsWith("this.print(params);")
                .doesNotContain("interactionLevel.silent");
    }

    @Test
    void shouldReturnEmptyScript_whenPrinterBlank() {
        assertThat(PatientEnvelopePdfService.printScript("", true)).isEmpty();
        assertThat(PatientEnvelopePdfService.printScript(null, true)).isEmpty();
    }

    @Test
    @DisplayName("should render missing name and address parts as empty text")
    void shouldFormatLabel_withoutNullLiterals() {
        Demographic d = new Demographic();
        d.setFirstName("FAKE-Ann");

        assertThat(PatientEnvelopePdfService.address(d)).isEqualTo("FAKE-Ann \n\n, \n");
    }

    // The province lists store CA-BC and US-WA; older charts hold the bare symbol or typed text.
    @ParameterizedTest
    @CsvSource({"CA-BC,BC", "ON,ON", "US-WA,US-WA", "NOVA SCOTIA,NOVA SCOTIA", "CA-,CA-", "'',''"})
    void shouldPrintCanadianProvinceSymbol_forStoredProvince(String stored, String printed) {
        Demographic d = patient("FAKE-Ann", "FAKE-Smith");
        d.setProvince(stored);

        assertThat(PatientEnvelopePdfService.address(d))
                .isEqualTo("FAKE-Ann FAKE-Smith\n1 FAKE Street\nToronto, " + printed + "\nM1M 1M1");
    }

    @Test
    void shouldPreserveAccentedAndCyrillicNames_inEnvelopePdf() throws Exception {
        byte[] bytes = envelopes.draw(List.of(patient("Łukasz", "Жуков")), "");
        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(new PDFTextStripper().getText(pdf)).contains("Łukasz", "Жуков");
        }
    }

    @Test
    void shouldKeepLongAddressesOnOnePagePerPatient_withoutDroppingText() throws Exception {
        var first = patient("Aleksandra ".repeat(5), "Kowalska ".repeat(6));
        first.setAddress("Long street name ".repeat(4));
        first.setCity("Long city name ".repeat(4));
        byte[] bytes = envelopes.draw(List.of(first, patient("Bob", "Jones")), "");
        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
            assertThat(new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ")).contains(first.getFirstName().trim(),
                    first.getLastName().trim(), first.getAddress().trim(), first.getCity().trim(), "Bob Jones");
        }
    }

    @Test
    void shouldRefuseUnsupportedGlyphs_withoutReturningAnIncompletePdf() {
        List<Demographic> addressees = List.of(patient("FAKE-Ann", "FAKE-Smith"), patient("𠀀", "Test"));

        assertThatThrownBy(() -> envelopes.print("999998", addressees)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(patients);
    }
}
