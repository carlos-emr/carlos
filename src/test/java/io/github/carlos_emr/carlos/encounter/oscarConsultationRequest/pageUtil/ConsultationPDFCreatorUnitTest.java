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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationFaxRow;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.openpdf.text.DocumentException;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Unit tests for {@link ConsultationPDFCreator}, {@link ConsultationLetterDataAssembler},
 * and {@link ConsultationLetterPdfRenderer}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("ConsultationPDFCreator clean-room unit tests")
class ConsultationPDFCreatorUnitTest extends CarlosUnitTestBase {

    private ConsultationRequestDao consultationRequestDao;
    private ConsultationRequestExtDao consultationRequestExtDao;
    private ConsultationServiceDao consultationServiceDao;
    private DemographicManager demographicManager;
    private ContactDao contactDao;
    private FaxClientLogDao faxClientLogDao;
    private ClinicDAO clinicDao;
    private DigitalSignatureManager digitalSignatureManager;
    private ProviderDao providerDao;
    private ProfessionalSpecialistDao professionalSpecialistDao;

    @BeforeEach
    void setUpMocks() {
        consultationRequestDao = createAndRegisterMock(ConsultationRequestDao.class);
        consultationRequestExtDao = createAndRegisterMock(ConsultationRequestExtDao.class);
        consultationServiceDao = createAndRegisterMock(ConsultationServiceDao.class);
        demographicManager = createAndRegisterMock(DemographicManager.class);
        contactDao = createAndRegisterMock(ContactDao.class);
        faxClientLogDao = createAndRegisterMock(FaxClientLogDao.class);
        clinicDao = createAndRegisterMock(ClinicDAO.class);
        digitalSignatureManager = createAndRegisterMock(DigitalSignatureManager.class);
        providerDao = createAndRegisterMock(ProviderDao.class);
        professionalSpecialistDao = createAndRegisterMock(ProfessionalSpecialistDao.class);
    }

    private ConsultationLetterDataAssembler.Dependencies letterDependencies() {
        ConsultationRequestDetailsFactory detailsFactory = new ConsultationRequestDetailsFactory(
                consultationRequestDao,
                consultationRequestExtDao,
                consultationServiceDao,
                demographicManager,
                contactDao,
                faxClientLogDao,
                providerDao,
                mock(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class),
                mock(io.github.carlos_emr.carlos.managers.LookupListManager.class),
                mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class),
                professionalSpecialistDao,
                clinicDao,
                mock(io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao.class));
        return new ConsultationLetterDataAssembler.Dependencies(
                null, clinicDao, providerDao, demographicManager, digitalSignatureManager, null, detailsFactory);
    }

    @Test
    void shouldPreferReqIdAttributeOverParameter_whenLoadingConsultation() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute("reqId", "42");
        request.setParameter("reqId", "999");

        assertThat(ConsultationLetterDataAssembler.resolveRequestId(request)).isEqualTo("42");
    }

    @Test
    void shouldFormatTwelveHourTimeCleanly_forValidBlankAndOutOfRangeValues() {
        assertThat(ConsultationLetterPdfRenderer.formatTwelveHourTime("4", "5", "PM")).isEqualTo("4:05 PM");
        assertThat(ConsultationLetterPdfRenderer.formatTwelveHourTime("16", "5", "")).isEqualTo("4:05 PM");
        assertThat(ConsultationLetterPdfRenderer.formatTwelveHourTime("", "5", "PM")).isEmpty();
        assertThat(ConsultationLetterPdfRenderer.formatTwelveHourTime("99", "75", "PM")).isEqualTo("99:75 PM");
    }

    @Test
    void shouldSuppressSignatureUnconditionally_whenSuppressAttributeIsTrue() throws Exception {
        stubSimpleConsultation(101, 501, "77");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute("reqId", "101");
        request.setAttribute(ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE, Boolean.TRUE);
        request.setAttribute(ConsultationSignatureService.SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE, pngBytes());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ConsultationPDFCreator(request, out, letterDependencies()).printPdf(new LoggedInInfo());

        verify(digitalSignatureManager, never()).getDigitalSignatureMetadata(anyInt());
        verify(digitalSignatureManager, never()).getDigitalSignature(anyInt());
        try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
            assertThat(pdf.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            assertThat(new PDFTextStripper().getText(pdf)).doesNotContain("Signature:");
        }
    }

    @Test
    void shouldUseOverrideSignatureWithoutDaoLookup_whenOverrideBytesPresent() throws Exception {
        stubSimpleConsultation(102, 502, "88");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute("reqId", "102");
        request.setAttribute(ConsultationSignatureService.SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE, pngBytes());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ConsultationPDFCreator(request, out, letterDependencies()).printPdf(new LoggedInInfo());

        verify(digitalSignatureManager, never()).getDigitalSignatureMetadata(anyInt());
        try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
            assertThat(new PDFTextStripper().getText(pdf)).contains("Signature:");
        }
    }

    @Test
    void shouldFailClosedWithErrorMessage_whenStoredSignatureBelongsToDifferentPatient() {
        stubSimpleConsultation(103, 503, "99");
        DigitalSignature wrongPatientMeta = new DigitalSignature();
        wrongPatientMeta.setModuleType(ModuleType.CONSULTATION);
        wrongPatientMeta.setDemographicId(9999);
        when(digitalSignatureManager.getDigitalSignatureMetadata(99)).thenReturn(wrongPatientMeta);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute("reqId", "103");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThatThrownBy(() -> new ConsultationPDFCreator(request, out, letterDependencies()).printPdf(new LoggedInInfo()))
                .isInstanceOf(DocumentException.class);
        assertThat(request.getAttribute("errorMessage")).isNotNull();
        verify(digitalSignatureManager, never()).getDigitalSignature(99);
    }

    @Test
    void shouldIncludeFaxFooterOnlyOnFaxRequests_andOmitOnRegularPrint() throws Exception {
        stubSimpleConsultation(104, 504, null);

        MockHttpServletRequest printRequest = new MockHttpServletRequest();
        printRequest.setAttribute("reqId", "104");
        ByteArrayOutputStream printOut = new ByteArrayOutputStream();
        new ConsultationPDFCreator(printRequest, printOut, letterDependencies()).printPdf(new LoggedInInfo());
        try (PDDocument printPdf = Loader.loadPDF(printOut.toByteArray())) {
            assertThat(new PDFTextStripper().getText(printPdf)).doesNotContain("telecopy in error");
        }

        MockHttpServletRequest faxRequest = new MockHttpServletRequest();
        faxRequest.setAttribute("reqId", "104");
        faxRequest.setAttribute(ConsultationLetterDataAssembler.FAX_TRANSMISSION_ATTRIBUTE, Boolean.TRUE);
        ByteArrayOutputStream faxOut = new ByteArrayOutputStream();
        new ConsultationPDFCreator(faxRequest, faxOut, letterDependencies()).printPdf(new LoggedInInfo());
        try (PDDocument faxPdf = Loader.loadPDF(faxOut.toByteArray())) {
            assertThat(new PDFTextStripper().getText(faxPdf)).contains("telecopy in error");
        }
    }

    /** An earlier fax on record is not a copy of this letter, whether it was sent or failed. */
    @ParameterizedTest
    @EnumSource(value = FaxJob.STATUS.class, names = {"SENT", "ERROR", "CANCELLED"})
    void shouldPrintNoCopyLine_whenTheSenderChoseNoCopies(FaxJob.STATUS earlier) throws Exception {
        stubSimpleConsultation(105, 505, null);
        when(faxClientLogDao.findConsultationFaxRows(105)).thenReturn(List.of(
                new ConsultationFaxRow("4165550777", "FAKE Previous Consultant", earlier, new java.util.Date(500L))));

        MockHttpServletRequest submitted = new MockHttpServletRequest();
        submitted.setAttribute(ConsultationLetterDataAssembler.FAX_TRANSMISSION_ATTRIBUTE, Boolean.TRUE);
        submitted.setAttribute(ConsultationLetterDataAssembler.FAX_COPY_TO_ATTRIBUTE, List.of());
        assertThat(letterText(submitted, "105")).contains("telecopy in error").doesNotContain("CC:", "Previous Consultant");

        MockHttpServletRequest previewed = new MockHttpServletRequest();
        previewed.setParameter("fax", "true");
        assertThat(letterText(previewed, "105")).contains("telecopy in error").doesNotContain("CC:", "Previous Consultant");
    }

    @Test
    void shouldPrintOnlyTheChosenCopies_whenOlderFaxesAreOnRecord() throws Exception {
        stubSimpleConsultation(106, 506, null);
        when(faxClientLogDao.findConsultationFaxRows(106)).thenReturn(List.of(new ConsultationFaxRow(
                "4165550777", "FAKE Previous Consultant", FaxJob.STATUS.SENT, new java.util.Date(500L))));

        MockHttpServletRequest submitted = new MockHttpServletRequest();
        submitted.setAttribute(ConsultationLetterDataAssembler.FAX_TRANSMISSION_ATTRIBUTE, Boolean.TRUE);
        submitted.setAttribute(ConsultationLetterDataAssembler.FAX_COPY_TO_ATTRIBUTE,
                List.of(new FaxRecipient("FAKE Chosen", "416-555-0199")));
        assertThat(letterText(submitted, "106")).contains("CC:", "FAKE Chosen").doesNotContain("Previous Consultant");

        MockHttpServletRequest previewed = new MockHttpServletRequest();
        previewed.setParameter("fax", "true");
        previewed.setParameter("additionalRecipient_name", "FAKE Chosen");
        previewed.setParameter("additionalRecipient_fax", "416-555-0199");
        assertThat(letterText(previewed, "106")).contains("CC:", "FAKE Chosen").doesNotContain("Previous Consultant");
    }

    private String letterText(MockHttpServletRequest request, String requestId) throws Exception {
        request.setAttribute("reqId", requestId);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ConsultationPDFCreator(request, out, letterDependencies()).printPdf(new LoggedInInfo());
        try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
            return new PDFTextStripper().getText(pdf);
        }
    }

    @Test
    void shouldRecordLogoOmission_whenLogoFileIsOutsidePermittedDirectories(@TempDir Path outsideDir) throws Exception {
        Path externalLogo = outsideDir.resolve("external-logo.png");
        Files.write(externalLogo, pngBytes());

        ConsultationLetterDto dto = new ConsultationLetterDto(
                Locale.ENGLISH,
                new ConsultationLetterDto.Letterhead(
                        "FAKE Clinic", "1 FAKE St", "555-0100", "555-0101",
                        "FAKE Clinic", "1 FAKE St", "Toronto", "ON", "M5V 1A1", "555-0100", "555-0101"),
                new ConsultationLetterDto.Request("0", "2026-12-19", "1", "Cardiology", "", false, false),
                null,
                new ConsultationLetterDto.Patient(
                        "FAKE Patient", "2 FAKE St", "555-0102", "", "", "",
                        "1980-01-01", "M", "ON", "1234567890", "AB", "", "", "", "", "C1"),
                new ConsultationLetterDto.Clinical("FAKE reason", "", "", "", "", "", ""),
                new ConsultationLetterDto.Footer(false, "", "", false, "", ""),
                new ConsultationLetterDto.Images(false, null, true, new File(externalLogo.toString()), null));

        String previousDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", outsideDir.resolve("other").toString());
        try {
            Set<ConsultationPDFCreator.Omission> omissions =
                    new ConsultationPDFCreator(dto, new ByteArrayOutputStream()).printLetter();
            assertThat(omissions).containsExactly(ConsultationPDFCreator.Omission.LOGO);
        } finally {
            if (previousDocDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocDir);
            }
        }
    }

    @Test
    void shouldSplitMultiPageClinicalNarrativeAcrossPages_whenContentExceedsSinglePage() throws Exception {
        String longClinicalText = ("FAKE clinical note line detailing longitudinal care history.\n").repeat(90);
        ConsultationLetterDto dto = new ConsultationLetterDto(
                Locale.ENGLISH,
                new ConsultationLetterDto.Letterhead(
                        "FAKE Clinic", "1 FAKE St", "555-0100", "555-0101",
                        "FAKE Clinic", "1 FAKE St", "Toronto", "ON", "M5V 1A1", "555-0100", "555-0101"),
                new ConsultationLetterDto.Request("0", "2026-12-19", "2", "Internal Medicine", "", false, false),
                new ConsultationLetterDto.Specialist("Dr. FAKE Specialist", "555-0110", "555-0111", "3 FAKE Ave"),
                new ConsultationLetterDto.Patient(
                        "FAKE Patient", "2 FAKE St", "555-0102", "", "", "",
                        "1980-01-01", "F", "ON", "1234567890", "AB", "", "", "", "", "C1"),
                new ConsultationLetterDto.Clinical("FAKE reason", longClinicalText, "", "", "", "", ""),
                new ConsultationLetterDto.Footer(false, "", "", false, "", ""),
                new ConsultationLetterDto.Images(false, null, false, null, null));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ConsultationPDFCreator(dto, out).printLetter();

        try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
            assertThat(pdf.getNumberOfPages()).isGreaterThanOrEqualTo(2);
        }
    }

    @Test
    void shouldUseProviderDaoOhipNoAndFormattedTitleAndIgnoreMrpXml_whenAssemblingConsultationLetter()
            throws Exception {
        ConsultationRequest cr = mock(ConsultationRequest.class);
        when(cr.getId()).thenReturn(Integer.valueOf(205));
        when(cr.getDemographicId()).thenReturn(Integer.valueOf(605));
        when(cr.getSpecialistId()).thenReturn(Integer.valueOf(305));
        when(cr.getServiceId()).thenReturn(Integer.valueOf(1));
        when(cr.getProviderNo()).thenReturn("900101");
        when(cr.getUrgency()).thenReturn("1");
        when(cr.getReasonForReferral()).thenReturn("FAKE referral reason");
        when(cr.getLetterheadName()).thenReturn("FAKE Clinic");

        ProfessionalSpecialist specialist = mock(ProfessionalSpecialist.class);
        when(specialist.getFormattedTitle()).thenReturn("Dr. FAKE Title, MD");
        when(specialist.getFormattedName()).thenReturn("FAKE PlainName");
        when(specialist.getPhoneNumber()).thenReturn("555-0200");
        when(specialist.getFaxNumber()).thenReturn("555-0201");
        when(specialist.getStreetAddress()).thenReturn("200 FAKE Ave");
        when(professionalSpecialistDao.find(Integer.valueOf(305))).thenReturn(specialist);
        when(cr.getProfessionalSpecialist()).thenReturn(specialist);

        Demographic demo = new Demographic();
        demo.setDemographicNo(605);
        demo.setFirstName("FAKE");
        demo.setLastName("Patient");
        demo.setSex("M");
        demo.setYearOfBirth("1982");
        demo.setMonthOfBirth("04");
        demo.setDateOfBirth("10");
        // XML in familyDoctor (populated into form.mrp) MUST NEVER be passed to ProviderDao
        demo.setFamilyDoctor("<rdohip>11111</rdohip><rd>FAKE, XmlDoc</rd>");
        demo.setProviderNo("900202");

        Provider referring = new Provider();
        referring.setProviderNo("900101");
        referring.setFirstName("FAKE-RefFirst");
        referring.setLastName("FAKE-RefLast");
        referring.setOhipNo("OHIP-REF-111");
        referring.setPractitionerNo("CPSO-WRONG-999");

        Provider mrp = new Provider();
        mrp.setProviderNo("900202");
        mrp.setFirstName("FAKE-MrpFirst");
        mrp.setLastName("FAKE-MrpLast");
        mrp.setOhipNo("OHIP-MRP-222");
        mrp.setPractitionerNo("CPSO-WRONG-888");

        when(providerDao.getProvider("900101")).thenReturn(referring);
        when(providerDao.getProviderByPatientId(Integer.valueOf(605))).thenReturn(List.of(mrp));

        Clinic clinic = mock(Clinic.class);
        when(clinic.getClinicName()).thenReturn("FAKE Clinic");
        when(clinic.getClinicAddress()).thenReturn("100 FAKE St");
        when(clinic.getClinicCity()).thenReturn("Toronto");
        when(clinic.getClinicProvince()).thenReturn("ON");
        when(clinic.getClinicPostal()).thenReturn("M5V 1A1");
        when(clinic.getClinicPhone()).thenReturn("555-0100");
        when(clinic.getClinicFax()).thenReturn("555-0101");

        when(consultationRequestDao.getConsultation(205)).thenReturn(cr);
        when(consultationRequestDao.find(Integer.valueOf(205))).thenReturn(cr);
        when(consultationRequestExtDao.getConsultationRequestExts(205)).thenReturn(List.of());
        when(demographicManager.getDemographic(any(LoggedInInfo.class), eq(605))).thenReturn(demo);
        when(faxClientLogDao.findConsultationFaxRows(205)).thenReturn(List.of());
        when(clinicDao.getClinic()).thenReturn(clinic);

        CarlosProperties props = CarlosProperties.getInstance();
        String prevRef = props.getProperty("printPDF_referring_prac");
        String prevMrp = props.getProperty("mrp_model");
        props.setProperty("printPDF_referring_prac", "yes");
        props.setProperty("mrp_model", "yes");
        try {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setAttribute("reqId", "205");
            ConsultationLetterDataAssembler.AssembledLetter assembled =
                    ConsultationLetterDataAssembler.assembleFromRequest(request, new LoggedInInfo(), letterDependencies());
            ConsultationLetterDto dto = assembled.letter();

            assertThat(dto.specialist()).isNotNull();
            assertThat(dto.specialist().name()).isEqualTo("Dr. FAKE Title, MD");
            assertThat(dto.footer().referringPractitioner()).isEqualTo("FAKE-RefFirst FAKE-RefLast");
            assertThat(dto.footer().referringNumber()).isEqualTo("OHIP-REF-111");
            assertThat(dto.footer().familyDoctor()).isEqualTo("FAKE-MrpFirst FAKE-MrpLast");
            assertThat(dto.footer().familyDoctorNumber()).isEqualTo("OHIP-MRP-222");
            verify(providerDao, never()).getProvider("<rdohip>11111</rdohip><rd>FAKE, XmlDoc</rd>");
        } finally {
            if (prevRef == null) {
                props.remove("printPDF_referring_prac");
            } else {
                props.setProperty("printPDF_referring_prac", prevRef);
            }
            if (prevMrp == null) {
                props.remove("mrp_model");
            } else {
                props.setProperty("mrp_model", prevMrp);
            }
        }
    }

    private void stubSimpleConsultation(int requestId, int demographicId, String signatureImg) {
        ConsultationRequest cr = mock(ConsultationRequest.class);
        when(cr.getId()).thenReturn(Integer.valueOf(requestId));
        when(cr.getDemographicId()).thenReturn(Integer.valueOf(demographicId));
        when(cr.getSpecialistId()).thenReturn(null);
        when(cr.getServiceId()).thenReturn(Integer.valueOf(1));
        when(cr.getUrgency()).thenReturn("1");
        when(cr.getReasonForReferral()).thenReturn("FAKE reason");
        when(cr.getSignatureImg()).thenReturn(signatureImg);
        when(cr.getLetterheadName()).thenReturn("FAKE Clinic");

        Demographic demo = new Demographic();
        demo.setDemographicNo(demographicId);
        demo.setFirstName("FAKE");
        demo.setLastName("Patient");
        demo.setSex("F");
        demo.setYearOfBirth("1980");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("15");

        Clinic clinic = mock(Clinic.class);
        when(clinic.getClinicName()).thenReturn("FAKE Clinic");
        when(clinic.getClinicAddress()).thenReturn("100 FAKE St");
        when(clinic.getClinicCity()).thenReturn("Toronto");
        when(clinic.getClinicProvince()).thenReturn("ON");
        when(clinic.getClinicPostal()).thenReturn("M5V 1A1");
        when(clinic.getClinicPhone()).thenReturn("555-0100");
        when(clinic.getClinicFax()).thenReturn("555-0101");

        when(consultationRequestDao.getConsultation(requestId)).thenReturn(cr);
        when(consultationRequestDao.find(Integer.valueOf(requestId))).thenReturn(cr);
        when(consultationRequestExtDao.getConsultationRequestExts(requestId)).thenReturn(List.of());
        when(demographicManager.getDemographic(any(LoggedInInfo.class), eq(demographicId))).thenReturn(demo);
        when(faxClientLogDao.findConsultationFaxRows(requestId)).thenReturn(List.of());
        when(clinicDao.getClinic()).thenReturn(clinic);
    }

    private static byte[] pngBytes() throws Exception {
        BufferedImage img = new BufferedImage(30, 12, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, 30, 12);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }
}
