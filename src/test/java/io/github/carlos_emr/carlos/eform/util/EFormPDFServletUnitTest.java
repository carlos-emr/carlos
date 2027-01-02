/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.eform.EFormNotice;
import io.github.carlos_emr.carlos.form.pdfservlet.FrmPDFPostValueProcessor;
import io.github.carlos_emr.carlos.form.pdfservlet.PostProcessorRegistry;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@DisplayName("EFormPDFServlet unit tests")
@Tag("unit")
@Tag("fast")
class EFormPDFServletUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private String previousEformImagesDir;

    @TempDir
    Path root;

    @BeforeEach
    void registerSecurity() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        previousEformImagesDir = CarlosProperties.getInstance().getProperty("EFORM_IMAGES_DIR");
    }

    @AfterEach
    void restoreEformImagesDir() {
        if (previousEformImagesDir == null) {
            CarlosProperties.getInstance().remove("EFORM_IMAGES_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("EFORM_IMAGES_DIR", previousEformImagesDir);
        }
    }

    /** Points the eForm image directory at a fresh folder and puts one PDF template in it. */
    private Path imageDirectoryWithTemplate(String templateName) throws IOException {
        Path images = Files.createDirectories(root.resolve("eform-images"));
        writePdf(images.resolve(templateName + ".pdf"), 1);
        CarlosProperties.getInstance().setProperty("EFORM_IMAGES_DIR", images.toString());
        return images;
    }

    private static void writePdf(Path target, int pages) throws IOException {
        try (PDDocument document = new PDDocument()) {
            for (int i = 0; i < pages; i++) {
                document.addPage(new PDPage());
            }
            document.save(target.toFile());
        }
    }

    /**
     * Runs the real servlet as a logged-in provider, so a request that reaches PDF generation
     * renders a PDF (the page footer needs the provider's name). Without this a traversal request
     * would fail on the missing session rather than on the template check.
     */
    private static void postAsProvider(MockHttpServletRequest request, MockHttpServletResponse response)
            throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        Provider provider = new Provider();
        provider.setLastName("FAKE");
        provider.setFirstName("Printer");
        when(loggedInInfo.getLoggedInProvider()).thenReturn(provider);
        try (MockedStatic<LoggedInInfo> session = mockStatic(LoggedInInfo.class)) {
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            new ContextEFormPDFServlet().doPost(request, response);
        }
    }

    private static MockHttpServletRequest templateRequest(String template) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/createpdf");
        request.setParameter("demographic_no", "123");
        request.setParameter("__title", "FAKE-Template");
        request.setParameter("__template", template);
        return request;
    }

    @Test
    void shouldRefuseExcessivePages_whenMultipleDocumentsExceedTotalLimit() throws Exception {
        allowRead("123");
        var request = templateRequest("consult");
        request.setParameter("multiple", "2");
        request.setParameter("__numPages", "100");
        request.setParameter("__numPages1", "1");
        var response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).isEqualTo("Invalid PDF page count");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldStopRendering_whenClientDisconnectsDuringPageCountRefusal() throws Exception {
        allowRead("123");
        var request = templateRequest("consult");
        request.setParameter("multiple", "21");
        var response = new MockHttpServletResponse() {
            @Override
            public void sendError(int status, String errorMessage) throws IOException {
                super.sendError(status, errorMessage);
                throw new IOException("FAKE client disconnect");
            }
        };

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldPreserveCommittedResponse_whenPageCountIsInvalid() throws Exception {
        allowRead("123");
        var request = templateRequest("consult");
        request.setParameter("__numPages", "invalid");
        var response = new MockHttpServletResponse();
        response.setCommitted(true);

        postAsProvider(request, response);

        assertThat(response.getErrorMessage()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should render the named template from the eForm image directory")
    void shouldRenderTemplate_whenNameIsSingleComponent() throws Exception {
        imageDirectoryWithTemplate("consult");
        allowRead("123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(templateRequest("consult"), response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        try (PDDocument pdf = Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
        }
    }

    @ParameterizedTest(name = "template \"{0}\"")
    @ValueSource(strings = {"../other-patient/scan", "../../other-patient/scan", "sub/../../other-patient/scan",
            "..\\other-patient\\scan", ".hidden"})
    @DisplayName("should refuse a template outside the eForm image directory without reading it")
    void shouldRefuseTemplate_whenNameLeavesImageDirectory(String template) throws Exception {
        // Issue #5316: __template went straight into new PdfReader(imageDir + "/" + template), so an
        // eForm reader could overlay any PDF the server can read, such as another patient's scan.
        imageDirectoryWithTemplate("consult");
        Path otherPatient = Files.createDirectories(root.resolve("other-patient"));
        writePdf(otherPatient.resolve("scan.pdf"), 3);
        allowRead("123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(templateRequest(template), response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).isEqualTo("Invalid PDF template.").doesNotContain(template);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should refuse an absolute template path")
    void shouldRefuseTemplate_whenNameIsAbsolutePath() throws Exception {
        imageDirectoryWithTemplate("consult");
        Path otherPatient = Files.createDirectories(root.resolve("other-patient"));
        writePdf(otherPatient.resolve("scan.pdf"), 3);
        allowRead("123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(templateRequest(otherPatient.resolve("scan").toString()), response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should refuse a template name that is a symbolic link out of the image directory")
    void shouldRefuseTemplate_whenNameIsSymlinkOutOfImageDirectory() throws Exception {
        // A single, valid-looking component can still escape through a link planted in the
        // directory; containment is checked on the resolved file, and the answer is a 400.
        Path images = imageDirectoryWithTemplate("consult");
        Path otherPatient = Files.createDirectories(root.resolve("other-patient"));
        writePdf(otherPatient.resolve("scan.pdf"), 3);
        Files.createSymbolicLink(images.resolve("linked.pdf"), otherPatient.resolve("scan.pdf"));
        allowRead("123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(templateRequest("linked"), response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest(name = "template \"{0}\"")
    @ValueSource(strings = {"", "  "})
    @DisplayName("should refuse a request that names no template as a bad request")
    void shouldRefuseRequest_whenTemplateIsBlank(String template) throws Exception {
        // Without a template the servlet cannot render; this used to surface as a 500 after the
        // PDF writer failed on an empty document.
        imageDirectoryWithTemplate("consult");
        allowRead("123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(templateRequest(template), response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should refuse a request with no template parameter as a bad request")
    void shouldRefuseRequest_whenTemplateParameterIsMissing() throws Exception {
        imageDirectoryWithTemplate("consult");
        allowRead("123");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/createpdf");
        request.setParameter("demographic_no", "123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should load a print layout file from the eForm image directory")
    void shouldLoadPrintLayout_whenFileIsInImageDirectory() throws Exception {
        Path images = imageDirectoryWithTemplate("consult");
        Files.writeString(images.resolve("consultPrintCfg.txt"), "patientName=left, 50, 100, 0, BaseFont.HELVETICA, 12\n");

        Properties layout = new EFormPDFServlet().getCfgProp("consultPrintCfg.txt");

        assertThat(layout.getProperty("patientName")).isEqualTo("left, 50, 100, 0, BaseFont.HELVETICA, 12");
        assertThat(new EFormPDFServlet().getCfgProp(".consultPrintCfg.txt")).isEmpty();
        assertThat(new EFormPDFServlet().getCfgProp("../consultPrintCfg.txt")).isEmpty();
    }

    /**
     * A graph request as PrintPDF2Action forwards it: one graph layout file from the image
     * directory, the plot attributes EFormPrintPDFUtil.getFrmRourkeGraph supplies, and one
     * measurement to plot. Values are synthetic.
     */
    private MockHttpServletRequest graphRequest(String graphicClassName) throws IOException {
        Path images = imageDirectoryWithTemplate("FakeGrowthChart");
        Files.writeString(images.resolve("FakeGrowthChartGraphic.txt"), String.join("\n",
                "__origX : 125", "__origY : 720", "__nMaxPixX : 392", "__nMaxPixY : 453",
                "__fStartX : 0", "__fEndX : 24", "__fStartY : 0.4", "__fEndY : 18",
                "__finalEDB : birthday", "__xDateScale : __xDateScale_1", "__dateFormat : dd/MM/yyyy",
                "__className : " + graphicClassName, ""));
        allowRead("123");
        MockHttpServletRequest request = templateRequest("FakeGrowthChart");
        request.setParameter("__cfgGraphicFile", "FakeGrowthChartGraphic");
        request.setAttribute("birthday", "01/01/2026");
        request.setAttribute("__xDateScale_1", "2");
        request.setAttribute("xVal_0_0_0", "01/03/2026");
        request.setAttribute("yVal_0_0_0", "5.2");
        return request;
    }

    /** How many curve segments the first page draws; see {@link #curveSegments(byte[], int)}. */
    private static long curveSegments(byte[] pdfBytes) throws IOException {
        return curveSegments(pdfBytes, 0);
    }

    /**
     * How many curve segments a page draws itself. The template is imported as one form object, so
     * its own artwork is not counted: only the plotted points, each a circle of four segments.
     */
    private static long curveSegments(byte[] pdfBytes, int page) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(pdfBytes)) {
            return new PDFStreamParser(pdf.getPage(page)).parse().stream()
                    .filter(token -> token instanceof Operator operator && operator.getName().equals("c"))
                    .count();
        }
    }

    /** A two-page growth chart of a clinic, as an OSCAR 19 eForm asks for it. All numbers are synthetic. */
    private static void writeTwoPageLayouts(Path images, String chart) throws IOException {
        writePdf(images.resolve(chart + "s0_24m.pdf"), 2);
        Files.writeString(images.resolve(chart + "s.txt"), "baby_name : left, 400, 60, 0, BaseFont.HELVETICA, 8\n");
        Files.writeString(images.resolve(chart + "s3.txt"), "baby_name : left, 400, 60, 0, BaseFont.HELVETICA, 8\n");
        for (String[] layout : new String[][] {
                {"Graphic", "visit_date_2m : weight_2m", "0", "24", "1", "18", "birthday", "__xDateScale_1"},
                {"Graphic2", "visit_date_2m : height_2m", "0", "24", "40", "95", "birthday", "__xDateScale_1"},
                {"Graphic5", "date_1 : weight_1", "2", "19", "2", "90", "__startDate", "__xDateScale_2"},
                {"Graphic6", "date_1 : length_1", "2", "19", "70", "200", "__startDate", "__xDateScale_2"}}) {
            Files.writeString(images.resolve(chart + layout[0] + ".txt"), String.join("\n", layout[1],
                    "__origX : 110", "__origY : 700", "__nMaxPixX : 400", "__nMaxPixY : 450",
                    "__fStartX : " + layout[2], "__fEndX : " + layout[3], "__fStartY : " + layout[4], "__fEndY : " + layout[5],
                    "__finalEDB : " + layout[6], "__xDateScale : " + layout[7], "__dateFormat : yyyy-MM-dd",
                    "__className : oscar.form.graphic.FrmPdfGraphicRourke", ""));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GrowthChartRourke2009Boy", "GrowthChartRourke2009Girl"})
    @DisplayName("The one-page Rourke 2–19 PDF plots stored height and weight at age three")
    void shouldRenderOlderMeasurements_whenPrintingOnePageChart(String chart) throws Exception {
        allowRead("123");
        createAndRegisterMock(FormGrowth0To36Dao.class);
        LoggedInInfo actor = new LoggedInInfo();
        Demographic patient = new Demographic();
        patient.setBirthDay(new GregorianCalendar(2024, Calendar.JANUARY, 15));
        when(createAndRegisterMock(DemographicManager.class).getDemographic(actor, Integer.valueOf(123)))
                .thenReturn(patient);
        MeasurementDao measurements = createAndRegisterMock(MeasurementDao.class);
        Measurement height = new Measurement();
        height.setDateObserved(new GregorianCalendar(2027, Calendar.JANUARY, 15).getTime());
        height.setDataField("96");
        Measurement weight = new Measurement();
        weight.setDateObserved(height.getDateObserved());
        weight.setDataField("14");
        when(measurements.findByType(123, "Ht")).thenReturn(List.of(height));
        when(measurements.findByType(123, "Wt")).thenReturn(List.of(weight));

        Path images = imageDirectoryWithTemplate("consult");
        writeTwoPageLayouts(images, chart);
        Files.copy(images.resolve(chart + "Graphic5.txt"), images.resolve(chart + "Graphic7.txt"));
        Files.copy(images.resolve(chart + "Graphic6.txt"), images.resolve(chart + "Graphic8.txt"));
        Files.copy(images.resolve(chart + "s.txt"), images.resolve(chart + "s2x.txt"));
        writePdf(images.resolve(chart + "s2_19.pdf"), 1);
        MockHttpServletRequest request = templateRequest(chart + "s2_19");
        request.setParameter("__numPages", "1");
        request.setParameter("__graphType", "LENGTH");
        request.setParameter("__cfgfile", chart + "s2x", chart + "s3", "", "");
        request.setParameter("__cfgGraphicFile", chart + "Graphic7", chart + "Graphic8");
        Properties fields = new Properties();
        request.getParameterMap().forEach((name, values) -> fields.setProperty(name, values[0]));
        Properties graph = EFormPrintPDFUtil.getFrmRourkeGraph(actor, fields);
        graph.forEach((key, value) -> request.setAttribute((String) key, value));
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        byte[] pdf = response.getContentAsByteArray();
        try (PDDocument rendered = Loader.loadPDF(pdf)) {
            assertThat(rendered.getNumberOfPages()).isOne();
        }
        assertThat(curveSegments(pdf)).as("stored height and weight at age three").isEqualTo(2 * 4);
    }

    @Test
    @DisplayName("should plot a two-page growth graph on both pages of the clinic's own chart")
    void shouldPlotBothPages_withTheClinicsOwnTwoPageChart() throws Exception {
        // The request a growth form's script posts and PrintPDF2Action forwards.
        String chart = "FakeGrowthChart";
        writeTwoPageLayouts(imageDirectoryWithTemplate("consult"), chart);
        allowRead("123");
        MockHttpServletRequest request = templateRequest(chart + "s0_24m");
        request.setParameter("__numPages", "2");
        request.setParameter("__graphType", "LENGTH");
        request.setParameter("__cfgfile", chart + "s", chart + "s3", "", "");
        request.setParameter("__cfgGraphicFile", chart + "Graphic", chart + "Graphic2");
        request.setParameter("__cfgGraphicFile1", chart + "Graphic5", chart + "Graphic6");
        request.setParameter("baby_name", "FAKE-Baby, Test");
        request.setParameter("birthday", "2024-01-15");
        request.setParameter("visit_date_2m", "2024-03-15");
        request.setParameter("weight_2m", "5.6");
        request.setParameter("height_2m", "58");
        // What EFormPrintPDFUtil.getFrmRourkeGraph adds: the axis scales, where page 2 starts, and
        // the stored measurements by page (0: under two years, 1: two to nineteen) and section
        // (0: weight, 1: height).
        request.setAttribute("__xDateScale_1", String.valueOf(java.util.Calendar.MONTH));
        request.setAttribute("__xDateScale_2", String.valueOf(java.util.Calendar.YEAR));
        request.setAttribute("__startDate", "2026-01-15");
        request.setAttribute("xVal_0_1_0", "2025-01-15");
        request.setAttribute("yVal_0_1_0", "76");
        request.setAttribute("xVal_1_0_0", "2025-01-15");
        request.setAttribute("yVal_1_0_0", "9.6");
        request.setAttribute("xVal_2_1_1", "2034-01-15");
        request.setAttribute("yVal_2_1_1", "138");
        request.setAttribute("xVal_3_0_1", "2034-01-15");
        request.setAttribute("yVal_3_0_1", "32");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        byte[] pdf = response.getContentAsByteArray();
        try (PDDocument rendered = Loader.loadPDF(pdf)) {
            assertThat(rendered.getNumberOfPages()).isEqualTo(2);
        }
        // Page 1: the form's 2-month visit and one stored measurement, weight and length each.
        assertThat(curveSegments(pdf, 0)).as("plotted points under two years").isEqualTo(4 * 4);
        // Page 2: one stored measurement, weight and height.
        assertThat(curveSegments(pdf, 1)).as("plotted points from two to nineteen years").isEqualTo(2 * 4);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "io.github.carlos_emr.carlos.form.graphic.FrmPdfGraphicRourke",
            "oscar.form.graphic.FrmPdfGraphicRourke"})
    @DisplayName("should plot a growth graph whose layout names the graphic class by its current or OSCAR package")
    void shouldPlotGraph_whenLayoutNamesGraphicClass(String graphicClassName) throws Exception {
        // The growth-chart layouts of the OSCAR 19 Rourke Baby Record eForm are the clinic's own
        // files and still name oscar.form.graphic.FrmPdfGraphicRourke. Rejecting that name ended
        // every graph request in a 500 with nothing plotted.
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(graphRequest(graphicClassName), response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(curveSegments(response.getContentAsByteArray()))
                .as("curve segments of the plotted point")
                .isPositive();
    }

    @Test
    @DisplayName("should answer a graph whose layout names any other class with an error, not a PDF")
    void shouldRefuseGraph_whenLayoutNamesUnknownClass() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(graphRequest("oscar.form.graphic.FrmGraphicFactory"), response);

        assertThat(response.getStatus()).isGreaterThanOrEqualTo(400);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    private void allowRead(String demographicNo) {
        when(securityInfoManager.hasPrivilege(
                nullable(LoggedInInfo.class), eq("_eform"), eq("r"), eq(demographicNo))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(
                nullable(LoggedInInfo.class), eq(Integer.valueOf(demographicNo)))).thenReturn(true);
    }

    @Test
    @DisplayName("should set inline PDF content disposition with the static filename")
    void shouldSetInlineContentDisposition_whenStreamingPdf() throws Exception {
        EFormPDFServlet servlet = new HeaderOnlyEFormPDFServlet();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/EFormPDFServlet");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        request.setParameter("demographic_no", "123");
        allowRead("123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.doPost(request, response);

        assertThat(response.getHeader("Content-disposition")).isEqualTo("inline; filename=\"filename_.pdf\"");
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getContentAsByteArray()).containsExactly(1, 2, 3, 4);
    }

    @Test
    @DisplayName("should forbid the browser and any cache to store the patient's PDF")
    void shouldForbidStoringPdf_whenStreamingPdf() throws Exception {
        // max-age=0, which the servlet used to send in place of the response filter's default,
        // lets a browser keep the PDF in its disk cache after the provider has signed out.
        EFormPDFServlet servlet = new HeaderOnlyEFormPDFServlet();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/createpdf");
        // PatientRecordAccess refuses a request with no signed-in provider, so the PDF is only
        // reached, and its headers only set, from a session like the other streaming tests use.
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        request.setParameter("demographic_no", "123");
        allowRead("123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.doPost(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeaders("Cache-Control")).containsExactly("no-store, no-cache, must-revalidate");
        assertThat(response.getContentAsByteArray()).containsExactly(1, 2, 3, 4);
    }

    @Test
    @DisplayName("should refuse to generate a PDF for a demographic the caller may not read")
    void shouldRefuseGeneration_whenDemographicNotReadable() {
        // This servlet is mapped at /eform/createpdf independently of any action, so it is directly
        // reachable. It previously performed no authorization at all: authentication alone let any
        // user generate a PDF for any patient.
        EFormPDFServlet servlet = new HeaderOnlyEFormPDFServlet();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/createpdf");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        request.setParameter("demographic_no", "999");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> servlet.doPost(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eform");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should reject non-canonical demographic_no aliases and patient-record lockouts")
    void shouldRejectNonCanonicalAliasOrLockedPatient_whenGeneratingEFormPdf() {
        EFormPDFServlet servlet = new HeaderOnlyEFormPDFServlet();
        // Every downstream check allows, so an alias can only be refused by canonicalization itself.
        when(securityInfoManager.hasPrivilege(
                nullable(LoggedInInfo.class), eq("_eform"), eq("r"), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(
                nullable(LoggedInInfo.class), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);

        for (String alias : java.util.List.of("00123", "+123", " 123", "123,_eform")) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/eform/createpdf");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), new LoggedInInfo());
            req.setParameter("demographic_no", alias);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            assertThatThrownBy(() -> servlet.doPost(req, resp))
                    .isInstanceOf(SecurityException.class);
            assertThat(resp.getContentAsByteArray()).isEmpty();
        }
        org.mockito.Mockito.verify(securityInfoManager, org.mockito.Mockito.never())
                .isAllowedAccessToPatientRecord(nullable(LoggedInInfo.class), org.mockito.ArgumentMatchers.anyInt());

        // The canonical identifier is served while the patient is accessible.
        MockHttpServletRequest canonicalReq = new MockHttpServletRequest("POST", "/eform/createpdf");
        LoggedInInfo.setLoggedInInfoIntoSession(canonicalReq.getSession(), new LoggedInInfo());
        canonicalReq.setParameter("demographic_no", "123");
        MockHttpServletResponse canonicalResp = new MockHttpServletResponse();
        try {
            servlet.doPost(canonicalReq, canonicalResp);
        } catch (Exception e) {
            throw new AssertionError("canonical demographic_no must be served", e);
        }
        assertThat(canonicalResp.getContentAsByteArray()).isNotEmpty();

        when(securityInfoManager.isAllowedAccessToPatientRecord(
                nullable(LoggedInInfo.class), eq(123))).thenReturn(false);

        MockHttpServletRequest lockedReq = new MockHttpServletRequest("POST", "/eform/createpdf");
        LoggedInInfo.setLoggedInInfoIntoSession(lockedReq.getSession(), new LoggedInInfo());
        lockedReq.setParameter("demographic_no", "123");
        MockHttpServletResponse lockedResp = new MockHttpServletResponse();
        assertThatThrownBy(() -> servlet.doPost(lockedReq, lockedResp))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");
        assertThat(lockedResp.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should enforce general _eform privilege when demographic_no is omitted or empty")
    void shouldEnforceGeneralEFormPrivilege_whenDemographicNoOmittedOrEmpty() throws Exception {
        EFormPDFServlet servlet = new HeaderOnlyEFormPDFServlet();
        MockHttpServletRequest omittedDenied = new MockHttpServletRequest("POST", "/eform/createpdf");
        LoggedInInfo.setLoggedInInfoIntoSession(omittedDenied.getSession(), new LoggedInInfo());
        assertThatThrownBy(() -> servlet.doPost(omittedDenied, new MockHttpServletResponse()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eform");

        when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), eq("_eform"), eq("r"), org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(true);
        MockHttpServletRequest emptyAllowed = new MockHttpServletRequest("POST", "/eform/createpdf");
        LoggedInInfo.setLoggedInInfoIntoSession(emptyAllowed.getSession(), new LoggedInInfo());
        emptyAllowed.setParameter("demographic_no", "");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        servlet.doPost(emptyAllowed, resp);
        assertThat(resp.getContentAsByteArray()).containsExactly(1, 2, 3, 4);
    }

    @Test
    @DisplayName("should name the missing file when a valid template name is not in the image directory")
    void shouldNameMissingTemplate_whenTemplateFileIsNotInImageDirectory() throws Exception {
        // This used to be a bare 500: nothing told the clinic that one file of the form's package
        // had never been uploaded, or which one.
        imageDirectoryWithTemplate("consult");
        allowRead("123");
        MockHttpServletRequest request = templateRequest("missing_template");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getForwardedUrl()).isEqualTo(EFormNotice.VIEW);
        assertThat(request.getAttribute(EFormNotice.TITLE_KEY)).isEqualTo("eform.pdf.title");
        assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY)).isEqualTo("eform.pdf.templateMissing");
        assertThat(request.getAttribute(EFormNotice.DETAIL)).isEqualTo("missing_template.pdf");
        assertThat(request.getAttribute(EFormNotice.ADVICE_KEY)).isEqualTo("eform.pdf.uploadAdvice");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should end the request with 404 when the missing file notice cannot be shown")
    void shouldAnswerNotFound_whenMissingFileNoticeCannotBeShown() throws Exception {
        imageDirectoryWithTemplate("consult");
        allowRead("123");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/createpdf") {
            @Override
            public RequestDispatcher getRequestDispatcher(String path) {
                return new RequestDispatcher() {
                    @Override
                    public void forward(ServletRequest req, ServletResponse res) throws IOException {
                        throw new IOException("FAKE: the notice page could not be written");
                    }

                    @Override
                    public void include(ServletRequest req, ServletResponse res) {
                        throw new UnsupportedOperationException();
                    }
                };
            }
        };
        request.setParameter("demographic_no", "123");
        request.setParameter("__title", "FAKE-Template");
        request.setParameter("__template", "missing_template");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(request.getAttribute(EFormNotice.DETAIL)).isEqualTo("missing_template.pdf");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    /** CARLOS holds no growth chart of its own (#7631). A clinic uploads the chart with the form that draws on it. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GrowthChartRourke2009Boys0_24m", "GrowthChartRourke2009Girls0_24m"})
    @DisplayName("should name the growth chart that the image directory does not hold")
    void shouldNameTheMissingChart_whenTheLibraryLacksIt(String template) throws Exception {
        imageDirectoryWithTemplate("consult");
        allowRead("123");
        MockHttpServletRequest request = templateRequest(template);
        request.setParameter("__numPages", "2");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(request.getAttribute(EFormNotice.DETAIL)).isEqualTo(template + ".pdf");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should name the missing file when a graph's layout is not in the image directory")
    void shouldNameMissingLayout_whenGraphLayoutIsNotInImageDirectory() throws Exception {
        // An unreadable layout used to load as an empty one, which named no graphic class: a
        // NullPointerException and a 500.
        MockHttpServletRequest request = graphRequest("oscar.form.graphic.FrmPdfGraphicRourke");
        request.setParameter("__cfgGraphicFile", "FakeGrowthChartGraphic", "NeverUploadedGraphic");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getForwardedUrl()).isEqualTo(EFormNotice.VIEW);
        assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY)).isEqualTo("eform.pdf.layoutMissing");
        assertThat(request.getAttribute(EFormNotice.DETAIL)).isEqualTo("NeverUploadedGraphic.txt");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should name the missing file when the layout of a page's fields is not in the image directory")
    void shouldNameMissingLayout_whenFieldLayoutIsNotInImageDirectory() throws Exception {
        // Without it the PDF is the bare form with none of the patient's values, and looks finished.
        Path images = imageDirectoryWithTemplate("consult");
        Files.writeString(images.resolve("consultPrintCfg.txt"), "patientName=left, 50, 100, 0, BaseFont.HELVETICA, 12\n");
        allowRead("123");
        MockHttpServletRequest request = templateRequest("consult");
        request.setParameter("__cfgfile", "consultPrintCfg", "neverUploadedPrintCfg");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getForwardedUrl()).isEqualTo(EFormNotice.VIEW);
        assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY)).isEqualTo("eform.pdf.layoutMissing");
        assertThat(request.getAttribute(EFormNotice.DETAIL)).isEqualTo("neverUploadedPrintCfg.txt");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should not print without a field layout whose name leaves no file name once cleaned")
    void shouldRefuseToPrint_whenFieldLayoutNameHasNoUsableFileName() throws Exception {
        imageDirectoryWithTemplate("consult");
        allowRead("123");
        MockHttpServletRequest request = templateRequest("consult");
        request.setParameter("__cfgfile", "../");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY)).isEqualTo("eform.pdf.layoutMissing");
        assertThat(request.getAttribute(EFormNotice.DETAIL)).as("a path is not repeated").isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should print a page without fields when the layout the clinic uploaded for it is empty")
    void shouldPrintTemplate_whenStoredFieldLayoutHasNoEntries() throws Exception {
        Path images = imageDirectoryWithTemplate("consult");
        Files.writeString(images.resolve("pageWithoutFields.txt"), "# this page has no fields\n");
        allowRead("123");
        MockHttpServletRequest request = templateRequest("consult");
        request.setParameter("__cfgfile", "pageWithoutFields");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).startsWith("%PDF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("should print the template when every field layout slot is blank")
    void shouldPrintTemplate_whenFieldLayoutSlotsAreBlank() throws Exception {
        imageDirectoryWithTemplate("consult");
        allowRead("123");
        MockHttpServletRequest request = templateRequest("consult");
        request.setParameter("__cfgfile", "", " ", null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).startsWith("%PDF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    @ParameterizedTest(name = "layout \"{0}\"")
    @ValueSource(strings = {"../", "***", "..\\.."})
    @DisplayName("should refuse a graph layout name that leaves no file name once cleaned")
    void shouldRefuseRequest_whenLayoutNameHasNoUsableFileName(String layout) throws Exception {
        // Not a blank slot: drawing it as one would return a chart with that graph silently missing.
        MockHttpServletRequest request = graphRequest("oscar.form.graphic.FrmPdfGraphicRourke");
        request.setParameter("__cfgGraphicFile", "FakeGrowthChartGraphic", layout);
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        // Named as the layout it is: "Invalid PDF template." sent support to the wrong file.
        assertThat(response.getErrorMessage()).isEqualTo("Invalid growth graph layout.");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should end the request quietly when the refusal of an unusable layout name cannot be sent")
    void shouldEndRequestQuietly_whenInvalidLayoutRefusalCannotBeSent() throws Exception {
        MockHttpServletRequest request = graphRequest("oscar.form.graphic.FrmPdfGraphicRourke");
        request.setParameter("__cfgGraphicFile", "FakeGrowthChartGraphic", "../");
        MockHttpServletResponse response = new MockHttpServletResponse() {
            @Override
            public void sendError(int status, String errorMessage) throws IOException {
                throw new IOException("FAKE: the client has gone");
            }
        };

        // The failed sendError is logged, never thrown out of doPost().
        postAsProvider(request, response);

        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getForwardedUrl()).isNull();
    }

    @Test
    @DisplayName("should not try to send a refusal for an unusable layout name once the response is committed")
    void shouldLeaveCommittedResponse_whenLayoutNameHasNoUsableFileName() throws Exception {
        MockHttpServletRequest request = graphRequest("oscar.form.graphic.FrmPdfGraphicRourke");
        request.setParameter("__cfgGraphicFile", "FakeGrowthChartGraphic", "../");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setCommitted(true);

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getErrorMessage()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should plot the named layouts and skip the slots a form posts empty")
    void shouldSkipBlankLayoutSlot_whenFormPostsUnusedSlotsEmpty() throws Exception {
        // The Rourke form always posts every layout slot and blanks the ones a graph does not use.
        MockHttpServletRequest request = graphRequest("oscar.form.graphic.FrmPdfGraphicRourke");
        request.setParameter("__cfgGraphicFile", "FakeGrowthChartGraphic", "");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(curveSegments(response.getContentAsByteArray())).isPositive();
    }

    @Test
    @DisplayName("should treat a null layout slot as blank rather than refuse it")
    void shouldSkipNullLayoutSlot_whenRequestHoldsNullValue() throws Exception {
        // Tomcat never puts null in getParameterValues, but a request wrapper may: the refusal of
        // an unusable layout name must not be reached for a slot that names nothing at all.
        MockHttpServletRequest request = graphRequest("oscar.form.graphic.FrmPdfGraphicRourke");
        request.setParameter("__cfgGraphicFile", "FakeGrowthChartGraphic", null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(curveSegments(response.getContentAsByteArray())).isPositive();
    }

    @Test
    @DisplayName("should answer with a server error and no PDF when the template is not a readable PDF")
    void shouldAnswerServerError_whenTemplateFileIsNotReadablePdf() throws Exception {
        Path images = imageDirectoryWithTemplate("consult");
        Files.writeString(images.resolve("damaged.pdf"), "FAKE: not a PDF");
        allowRead("123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        postAsProvider(templateRequest("damaged"), response);

        // The file is there, so this is not the "upload the file" notice: the reader's complaint
        // goes to the log, and the response carries neither it nor any part of a PDF.
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(response.getErrorMessage()).doesNotContain("damaged").doesNotContain("PDF header");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should load nothing for a layout name with characters outside the file-name set")
    void shouldLoadNoLayout_whenNameHasCharactersOutsideFileNameSet() throws Exception {
        Path images = imageDirectoryWithTemplate("consult");
        Files.writeString(images.resolve("consult PrintCfg.txt"), "patientName=left, 50, 100, 0, BaseFont.HELVETICA, 12\n");

        assertThat(new EFormPDFServlet().getCfgProp("consult PrintCfg.txt")).isEmpty();
        assertThat(new EFormPDFServlet().getCfgProp("consult;PrintCfg.txt")).isEmpty();
    }

    @Test
    @DisplayName("should end the request quietly when the refusal of an invalid template cannot be sent")
    void shouldEndRequestQuietly_whenInvalidTemplateRefusalCannotBeSent() throws Exception {
        imageDirectoryWithTemplate("consult");
        allowRead("123");
        MockHttpServletResponse response = new MockHttpServletResponse() {
            @Override
            public void sendError(int status, String errorMessage) throws IOException {
                throw new IOException("FAKE: the client has gone");
            }
        };

        postAsProvider(templateRequest("../other-patient/scan"), response);

        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getForwardedUrl()).isNull();
    }

    @Test
    @DisplayName("should render the form without post-processing when its post-processor fails")
    void shouldRenderWithoutPostProcessing_whenPostProcessorFails() throws Exception {
        imageDirectoryWithTemplate("consult");
        allowRead("123");
        MockHttpServletRequest request = templateRequest("consult");
        request.setParameter("postProcessor", "FakeFailingProcessor");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FrmPDFPostValueProcessor failing = values -> {
            throw new IllegalStateException("FAKE post-processor failure");
        };

        try (MockedStatic<PostProcessorRegistry> registry = mockStatic(PostProcessorRegistry.class)) {
            registry.when(() -> PostProcessorRegistry.resolve("FakeFailingProcessor"))
                    .thenReturn(Optional.of(failing));
            postAsProvider(request, response);
        }

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        try (PDDocument pdf = Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
        }
    }

    /** The real servlet, with a servlet context so it can run outside a container. */
    private static final class ContextEFormPDFServlet extends EFormPDFServlet {
        @Override
        public ServletContext getServletContext() {
            return mock(ServletContext.class);
        }
    }

    private static final class HeaderOnlyEFormPDFServlet extends EFormPDFServlet {
        @Override
        protected ByteArrayOutputStream generatePDFDocumentBytes(HttpServletRequest req, ServletContext ctx, int multiple) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            output.writeBytes(new byte[] {1, 2, 3, 4});
            return output;
        }

        @Override
        public ServletContext getServletContext() {
            return mock(ServletContext.class);
        }
    }
}
