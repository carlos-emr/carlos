/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationLetterDto;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPDFCreator;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ImagePDFCreator;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.openpdf.text.DocumentException;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Pure black-box characterization tests for Track 1 Batch 5 (Consultation PDF, Image PDF,
 * Consultation Fax, and Consultation Print).
 *
 * <p>Verifies {@link ImagePDFCreator} and {@link ConsultationPDFCreator} via their public Tier B
 * APIs, and resolves the external consultation print and fax Struts routes solely via
 * {@link StrutsActionDispatchTestHarness} without referencing Tier C class identifiers.</p>
 *
 * @since 2026-12-18
 */
@Tag("unit")
class Batch5CharacterizationTest extends CarlosUnitTestBase {

    private static final String CONSULTATION_PRINT_ACTION = "encounter/oscarConsultationRequest/printPdf2";
    private static final String CONSULTATION_FAX_ACTION = "encounter/oscarConsultationRequest/ConsultationFormFax";

    private SecurityInfoManager securityInfoManager;

    @BeforeEach
    void setUpBatch5Mocks() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(FaxConfigDao.class);
        createAndRegisterMock(FaxManager.class);
        createAndRegisterMock(ClinicDAO.class);
        createAndRegisterMock(DocumentAttachmentManager.class);
        createAndRegisterMock(NioFileManager.class);
        createAndRegisterMock(ConsultationManager.class);
        createAndRegisterMock(AttachmentOwnershipService.class);
        createAndRegisterMock(ConsultationRequestDao.class);
    }

    @Test
    void shouldResolveStrutsRoutes_forConsultationPrintAndFax() throws Exception {
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass("struts-encounter.xml", CONSULTATION_PRINT_ACTION))
                .isPresent()
                .get()
                .asString()
                .isNotBlank();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass("struts-encounter.xml", CONSULTATION_FAX_ACTION))
                .isPresent()
                .get()
                .asString()
                .isNotBlank();
    }

    @Test
    void shouldRejectNullOrEmptyImagePath_withDocumentException() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThatThrownBy(() -> new ImagePDFCreator((String) null, "FAKE Empty", out).printPdf())
                .isInstanceOf(DocumentException.class);
        assertThatThrownBy(() -> new ImagePDFCreator("", "FAKE Empty", out).printPdf())
                .isInstanceOf(DocumentException.class);
    }

    @Test
    void shouldRejectPathOutsideDocumentDir_withDocumentException(@TempDir Path tempDir) throws Exception {
        Path docDir = tempDir.resolve("docs");
        Path outsideDir = tempDir.resolve("outside");
        docDir.toFile().mkdirs();
        outsideDir.toFile().mkdirs();
        Path outsidePng = outsideDir.resolve("outside.png");
        writeSamplePng(outsidePng);

        String previousDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImagePDFCreator creator = new ImagePDFCreator(outsidePng.toString(), "FAKE Outside", out);
            assertThatThrownBy(creator::printPdf).isInstanceOf(DocumentException.class);
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocDir);
        }
    }

    @Test
    void shouldGenerateSinglePagePdf_forPngInsideDocumentDir(@TempDir Path docDir) throws Exception {
        Path pngFile = docDir.resolve("sample.png");
        writeSamplePng(pngFile);

        String previousDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new ImagePDFCreator(pngFile.toString(), "FAKE Scan", out).printPdf();
            try (PdfReader reader = new PdfReader(out.toByteArray())) {
                assertThat(reader.getNumberOfPages()).isEqualTo(1);
            }
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocDir);
        }
    }

    @Test
    void shouldGenerateMultiPagePdf_forMultiPageTiffInsideDocumentDir(@TempDir Path docDir) throws Exception {
        Path tiffFile = docDir.resolve("multipage.tiff");
        writeTwoPageTiff(tiffFile);

        String previousDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new ImagePDFCreator(tiffFile.toString(), "FAKE TIFF Scan", out).printPdf();
            try (PdfReader reader = new PdfReader(out.toByteArray())) {
                assertThat(reader.getNumberOfPages()).isEqualTo(2);
                String page1 = new PdfTextExtractor(reader).getTextFromPage(1);
                String page2 = new PdfTextExtractor(reader).getTextFromPage(2);
                assertThat(page1).contains("FAKE TIFF Scan - page 1");
                assertThat(page2).contains("FAKE TIFF Scan - page 2");
            }
        } finally {
            restoreProperty("DOCUMENT_DIR", previousDocDir);
        }
    }

    @Test
    void shouldRenderConsultationLetterPdfWithCjkTextAndSignature_viaDtoConstructor() throws Exception {
        byte[] validSignaturePng = createPngBytes();
        ConsultationLetterDto letter = sampleLetterDto(
                true, validSignaturePng, false, null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConsultationPDFCreator creator = new ConsultationPDFCreator(letter, out);
        Set<ConsultationPDFCreator.Omission> omissions = creator.printLetter();

        assertThat(omissions).isEmpty();
        assertThat(creator.omissions()).isEmpty();
        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            String pageText = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(pageText).contains("FAKE Clinic");
            assertThat(pageText).contains("FAKE Specialist");
            assertThat(pageText).contains("FAKE Patient");
        }
    }

    @Test
    void shouldReportSignatureOmission_whenDtoRequestsSignatureWithoutBytes() throws Exception {
        ConsultationLetterDto letter = sampleLetterDto(true, null, false, null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConsultationPDFCreator creator = new ConsultationPDFCreator(letter, out);
        Set<ConsultationPDFCreator.Omission> omissions = creator.printLetter();

        assertThat(omissions).containsExactly(ConsultationPDFCreator.Omission.SIGNATURE);
        assertThat(creator.omissions()).containsExactly(ConsultationPDFCreator.Omission.SIGNATURE);
    }

    @Test
    void shouldReportLogoOmission_whenDtoSuppliesUnreadableLogoBytes() throws Exception {
        ConsultationLetterDto letter = sampleLetterDto(
                false, null, true, "not-an-image".getBytes(StandardCharsets.UTF_8));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConsultationPDFCreator creator = new ConsultationPDFCreator(letter, out);
        Set<ConsultationPDFCreator.Omission> omissions = creator.printLetter();

        assertThat(omissions).containsExactly(ConsultationPDFCreator.Omission.LOGO);
    }

    @Test
    void shouldEnforceReadPrivilegeAndPostOnlyGate_onMappedConsultationFaxAction() throws Exception {
        String resolved = StrutsActionDispatchTestHarness
                .resolveActionClass("struts-encounter.xml", CONSULTATION_FAX_ACTION)
                .orElseThrow();
        if (!resolved.contains(".")) {
            // Pattern 1 Spring bean name: external wiring validated above.
            return;
        }

        // 1. Missing _con read must throw SecurityException
        MockHttpServletRequest unauthReq = authenticatedRequest("POST", "/" + CONSULTATION_FAX_ACTION);
        MockHttpServletResponse unauthResp = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(false);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(unauthReq);
            struts.when(ServletActionContext::getResponse).thenReturn(unauthResp);
            Object action = instantiateResolvedAction(resolved);
            assertThatThrownBy(() -> invokeExecute(action)).isInstanceOf(SecurityException.class);
        }

        // 2. Non-POST with _con read + _fax read/write must return HTTP 405 + Allow: POST + NONE
        MockHttpServletRequest getReq = authenticatedRequest("GET", "/" + CONSULTATION_FAX_ACTION);
        MockHttpServletResponse getResp = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_fax"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_fax"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(true);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(getReq);
            struts.when(ServletActionContext::getResponse).thenReturn(getResp);
            Object action = instantiateResolvedAction(resolved);
            String result = invokeExecute(action);
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(getResp.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(getResp.getHeader("Allow")).isEqualTo("POST");
        }
    }

    @Test
    void shouldEnforceReadPrivilege_onMappedConsultationPrintAction() throws Exception {
        String resolved = StrutsActionDispatchTestHarness
                .resolveActionClass("struts-encounter.xml", CONSULTATION_PRINT_ACTION)
                .orElseThrow();
        if (!resolved.contains(".")) {
            return;
        }

        MockHttpServletRequest req = authenticatedRequest("GET", "/" + CONSULTATION_PRINT_ACTION);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(false);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);
            Object action = instantiateResolvedAction(resolved);
            assertThatThrownBy(() -> invokeExecute(action)).isInstanceOf(SecurityException.class);
        }
    }

    private Object instantiateResolvedAction(String className) throws Exception {
        Class<?> clazz = Class.forName(className);
        Constructor<?>[] constructors = clazz.getDeclaredConstructors();
        for (Constructor<?> ctor : constructors) {
            if (ctor.getParameterCount() == 0) {
                ctor.setAccessible(true);
                return ctor.newInstance();
            }
        }
        Constructor<?> ctor = constructors[0];
        ctor.setAccessible(true);
        Class<?>[] paramTypes = ctor.getParameterTypes();
        Object[] args = new Object[paramTypes.length];
        for (int i = 0; i < paramTypes.length; i++) {
            Object registered = mockedBeans.get(paramTypes[i]);
            args[i] = registered != null ? registered : mock(paramTypes[i]);
        }
        return ctor.newInstance(args);
    }

    private static String invokeExecute(Object action) throws Exception {
        Method execute = action.getClass().getMethod("execute");
        try {
            return (String) execute.invoke(action);
        } catch (java.lang.reflect.InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (e.getCause() instanceof Exception checked) {
                throw checked;
            }
            throw e;
        }
    }

    private static ConsultationLetterDto sampleLetterDto(
            boolean signatureRequested, byte[] signatureBytes, boolean logoRequested, byte[] logoBytes) {
        return new ConsultationLetterDto(
                Locale.ENGLISH,
                new ConsultationLetterDto.Letterhead(
                        "FAKE Clinic", "123 FAKE St", "555-0100", "555-0101",
                        "FAKE Clinic", "123 FAKE St", "Toronto", "ON", "M5V 0A1", "555-0100", "555-0101"),
                new ConsultationLetterDto.Request(
                        "0", "2026-12-18", "1", "Cardiology", "Please call clinic", false, false),
                new ConsultationLetterDto.Specialist(
                        "Dr. FAKE Specialist", "555-0199", "555-0198", "456 FAKE Ave"),
                new ConsultationLetterDto.Patient(
                        "FAKE Patient 患者測試", "789 FAKE Rd", "555-0111", "555-0112", "555-0113",
                        "fake@example.invalid", "1980-01-15", "F", "ON", "1234567890", "AB",
                        "2027-01-20", "3", "5", "PM", "CH-100"),
                new ConsultationLetterDto.Clinical(
                        "FAKE reason for referral", "FAKE clinical summary 臨床資料",
                        "FAKE concurrent problem", "FAKE medication list", "FAKE allergy",
                        "", ""),
                new ConsultationLetterDto.Footer(
                        true, "Dr. FAKE Referrer", "111222", true, "Dr. FAKE Family", "333444"),
                new ConsultationLetterDto.Images(
                        signatureRequested, signatureBytes, logoRequested, null, logoBytes));
    }

    private static void writeSamplePng(Path target) throws Exception {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 10, 10);
        g.dispose();
        ImageIO.write(img, "png", target.toFile());
    }

    private static byte[] createPngBytes() throws Exception {
        BufferedImage img = new BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, 20, 10);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    private static void writeTwoPageTiff(Path target) throws Exception {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("tiff");
        assertThat(writers.hasNext()).as("TwelveMonkeys TIFF ImageWriter must be present").isTrue();
        ImageWriter writer = writers.next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(target.toFile())) {
            writer.setOutput(ios);
            writer.prepareWriteSequence(null);
            for (int i = 0; i < 2; i++) {
                BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
                writer.writeToSequence(new IIOImage(img, null, null), null);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }

    private static MockHttpServletRequest authenticatedRequest(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        request.setSession(session);
        return request;
    }
}
