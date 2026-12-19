/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.RoleProgramAccessDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntry2Action;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDefaultProgramDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.ProviderDefaultProgram;
import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.fax.core.FaxAccount;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.fax.util.PdfCoverPageCreator;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.AlphaHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.CDLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.DefaultGenericHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.ClinicLogoUtility;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.text.Image;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;

/**
 * Pure black-box characterization tests for Option B Batch 8b1 external contracts:
 * {@link ClinicLogoUtility#createLogoHeader()}, {@link PdfCoverPageCreator},
 * {@link AlphaHandler}, {@link CDLHandler}, and
 * {@link CaseManagementEntry2Action#determineNoteRole(CaseManagementNote, String, String)}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b1 logo, cover page, HL7 Alpha/CDL, and note role characterization")
class Batch8b1CharacterizationTest extends CarlosUnitTestBase {

    @Test
    void shouldReturnEmptySingleColumnTable_whenClinicLogoMissingBlankOrUnreadable(@TempDir Path tempDir)
            throws Exception {
        String prevLetterhead = CarlosProperties.getInstance().getProperty("clinicLetterheadLogo");
        String prevFaxConsult = CarlosProperties.getInstance().getProperty("faxLogoInConsultation");
        try {
            CarlosProperties.getInstance().remove("clinicLetterheadLogo");
            CarlosProperties.getInstance().remove("faxLogoInConsultation");
            PdfPTable missing = ClinicLogoUtility.createLogoHeader();
            assertThat(missing.getNumberOfColumns()).isEqualTo(1);
            assertThat(missing.size()).isZero();

            CarlosProperties.getInstance().setProperty("clinicLetterheadLogo", "   ");
            CarlosProperties.getInstance().setProperty("faxLogoInConsultation", "   ");
            PdfPTable blank = ClinicLogoUtility.createLogoHeader();
            assertThat(blank.getNumberOfColumns()).isEqualTo(1);
            assertThat(blank.size()).isZero();

            Path corrupt = tempDir.resolve("corrupt-logo.png");
            Files.writeString(corrupt, "not-a-valid-png", StandardCharsets.UTF_8);
            CarlosProperties.getInstance().setProperty("clinicLetterheadLogo", corrupt.toString());
            PdfPTable unreadable = ClinicLogoUtility.createLogoHeader();
            assertThat(unreadable.getNumberOfColumns()).isEqualTo(1);
            assertThat(unreadable.size()).isZero();
        } finally {
            restoreProperty("clinicLetterheadLogo", prevLetterhead);
            restoreProperty("faxLogoInConsultation", prevFaxConsult);
        }
    }

    @Test
    void shouldEmbedScaledLogoWithPinnedCellGeometry_whenClinicLogoIsValidPng(@TempDir Path tempDir)
            throws Exception {
        Path logoPng = writeSampleLogoPng(tempDir.resolve("fake-clinic-logo.png"));
        String prevLetterhead = CarlosProperties.getInstance().getProperty("clinicLetterheadLogo");
        String prevFaxConsult = CarlosProperties.getInstance().getProperty("faxLogoInConsultation");
        try {
            CarlosProperties.getInstance().setProperty("clinicLetterheadLogo", logoPng.toString());
            CarlosProperties.getInstance().remove("faxLogoInConsultation");

            PdfPTable table = ClinicLogoUtility.createLogoHeader();
            assertThat(table.getNumberOfColumns()).isEqualTo(1);
            assertThat(table.size()).isEqualTo(1);

            PdfPCell cell = table.getRow(0).getCells()[0];
            assertThat(cell).isNotNull();
            assertThat(cell.getPaddingLeft()).isEqualTo(-11f);
            assertThat(cell.getFixedHeight()).isEqualTo(70f);
            assertThat(cell.getBorder()).isEqualTo(PdfPCell.NO_BORDER);

            Image embedded = extractCellImage(cell);
            assertThat(embedded).isNotNull();
            assertThat(embedded.getScaledHeight()).isEqualTo(65f);
            assertThat(embedded.getBorder()).isEqualTo(Image.NO_BORDER);
        } finally {
            restoreProperty("clinicLetterheadLogo", prevLetterhead);
            restoreProperty("faxLogoInConsultation", prevFaxConsult);
        }
    }

    @Test
    void shouldGenerateValidCoverPagePdf_withAndWithoutFaxLogoConfigured(@TempDir Path tempDir) throws Exception {
        Path logoPng = writeSampleLogoPng(tempDir.resolve("fake-fax-logo.png"));
        FaxRecipient recipient = new FaxRecipient();
        recipient.setName("FAKE Recipient Clinic");
        recipient.setFax("416-555-0100");

        FaxAccount sender = new FaxAccount();
        sender.setName("FAKE Sender MOA");
        sender.setPhone("416-555-0101");
        sender.setFax("416-555-0102");
        sender.setSubText("FAKE Clinic Network");
        sender.setFaxNumberOwner("FAKE Clinic Owner");
        sender.setLetterheadName("Dr. FAKE Sender");
        sender.setAddress("100 FAKE Street, Toronto ON");

        String prevFlag = CarlosProperties.getInstance().getProperty("faxLogoInCoverPage");
        String prevLetterhead = CarlosProperties.getInstance().getProperty("clinicLetterheadLogo");
        String prevFaxConsult = CarlosProperties.getInstance().getProperty("faxLogoInConsultation");
        try {
            // 1. Without faxLogoInCoverPage
            CarlosProperties.getInstance().remove("faxLogoInCoverPage");
            byte[] withoutLogo = new PdfCoverPageCreator("FAKE cover memo without logo", 2, recipient, sender)
                    .createCoverPage();
            assertThat(withoutLogo).isNotNull().isNotEmpty();
            try (PDDocument pdf = Loader.loadPDF(withoutLogo)) {
                assertThat(pdf.getNumberOfPages()).isGreaterThanOrEqualTo(1);
                String text = new PDFTextStripper().getText(pdf);
                assertThat(text).contains("FAKE Recipient Clinic", "FAKE cover memo without logo");
            }

            // 2. With faxLogoInCoverPage enabled and valid PNG configured
            CarlosProperties.getInstance().setProperty("faxLogoInCoverPage", "true");
            CarlosProperties.getInstance().setProperty("clinicLetterheadLogo", logoPng.toString());
            byte[] withLogo = new PdfCoverPageCreator("FAKE cover memo with logo", 3, recipient, sender)
                    .createCoverPage();
            assertThat(withLogo).isNotNull().isNotEmpty();
            try (PDDocument pdf = Loader.loadPDF(withLogo)) {
                assertThat(pdf.getNumberOfPages()).isGreaterThanOrEqualTo(1);
                String text = new PDFTextStripper().getText(pdf);
                assertThat(text).contains("FAKE Recipient Clinic", "FAKE cover memo with logo");
                assertThat(hasEmbeddedImage(pdf.getPage(0).getResources())).isTrue();
            }
        } finally {
            restoreProperty("faxLogoInCoverPage", prevFlag);
            restoreProperty("clinicLetterheadLogo", prevLetterhead);
            restoreProperty("faxLogoInConsultation", prevFaxConsult);
        }
    }

    @Test
    void shouldParseHl7V23ResultsSetIdsAndEmbeddedDocument_inAlphaHandler() throws Exception {
        String hl7 = String.join("\r",
                "MSH|^~\\&|ALPHA|CARLOSTEST|HTTPCLIENT|carlos|20261015103000||ORU^R01|FAKEALPHA1|P|2.3|||ER|AL",
                "PID|1||FAKE-CLI-1||FAKE-DOE^FAKE-JANE||19850412|F|||||||||||1234567890",
                "OBR|1|PL1|ACC-ALPHA-1|CHEM^Chemistry^^CHEMISTRY||20261015090000|20261015093000||||||||||||||||||CHEM|F",
                "OBX|1|NM|GLU^Glucose^Glucose Fasting||5.4|mmol/L|^3.6-6.0|N|||F",
                "OBX|2|NM|HBA1C^Hemoglobin A1c^HbA1c||8.1|%|^4.0-6.0|H|||F",
                "OBX|3|ED|RPT^Report||^TEXT^PLAIN^A^FAKE alpha one\\.br\\FAKE alpha two||||||F",
                "NTE|1||FAKE alpha comment") + "\r";

        AlphaHandler handler = new AlphaHandler();
        assertThat(handler).isInstanceOf(DefaultGenericHandler.class);
        assertThat(handler).isInstanceOf(MessageHandler.class);

        handler.init(hl7);

        assertThat(handler.getMsgType()).isEqualTo("ALPHA");
        assertThat(handler.getOBRCount()).isEqualTo(1);
        assertThat(handler.getOBXCount(0)).isEqualTo(3);
        assertThat(handler.getObxSetId(0, 0)).isEqualTo("1");
        assertThat(handler.getObxSetId(0, 1)).isEqualTo("2");
        assertThat(handler.getOBXIdentifier(0, 0)).isEqualTo("GLU");
        assertThat(handler.getOBXName(0, 0)).isEqualTo("Glucose");
        assertThat(handler.getOBXResult(0, 0)).isEqualTo("5.4");
        assertThat(handler.getOBXUnits(0, 0)).isEqualTo("mmol/L");
        assertThat(handler.isOBXAbnormal(0, 0)).isFalse();
        assertThat(handler.isOBXAbnormal(0, 1)).isTrue();
        assertThat(handler.getAccessionNum()).isEqualTo("ACC-ALPHA-1");
        assertThat(handler.getPatientName()).isNotBlank();
        assertThat(handler.getHeaders()).contains("CHEMISTRY");
        assertThat(handler.isOBXEmbeddedDocument(0, 2)).isTrue();
        assertThat(handler.getOBXDocumentEncoding(0, 2)).isEqualTo("A");
        assertThat(handler.getOBXEmbeddedDocumentText(0, 2))
                .matches("FAKE alpha one<br ?/?>FAKE alpha two");
    }

    @Test
    void shouldParseHl7V23StatusesAbnormalFlagsAndEmbeddedDocument_inCdlHandler() throws Exception {
        String hl7 = String.join("\r",
                "MSH|^~\\&|CDL-SITE|CARLOSTEST|HTTPCLIENT|carlos|20261015103000||ORU^R01|FAKECDL1|P|2.3|||ER|AL",
                "PID|1||FAKE-CLI-2||FAKE-SMITH^FAKE-ALEX||19780620|M|||||555-0100|555-0199|||||9876543210",
                "PV1|1|O|||||DOC100^FAKE-ATTEND^DR||DOC200^FAKE-CONSULT^DR||||||||||ACC-CDL-1|||||||||||||||||||||||||20261015",
                "OBR|1|PL2|ACC-CDL-1|PANEL^Chemistry Panel||20261015090000|20261015093000",
                "OBX|1|NM|GLU^Glucose^Glucose Fasting|CHEM^PANEL|5.2|mmol/L|3.6-6.0|N|||F",
                "OBX|2|NM|K^Potassium^Serum K|CHEM^PANEL|6.1|mmol/L|3.5-5.0|H|||I",
                "OBX|3|ED|RPT^Report|REPORTS|^TEXT^PLAIN^A^FAKE cdl one\\.br\\FAKE cdl two||||||F",
                "NTE|1||FAKE cdl comment") + "\r";

        CDLHandler handler = new CDLHandler();
        assertThat(handler).isInstanceOf(DefaultGenericHandler.class);
        assertThat(handler).isInstanceOf(MessageHandler.class);

        handler.init(hl7);

        assertThat(handler.getMsgType()).isEqualTo("CDL");
        assertThat(handler.getOBRCount()).isEqualTo(1);
        assertThat(handler.getOBXCount(0)).isEqualTo(3);
        assertThat(handler.getOBRName(0)).isEqualTo("Chemistry Panel");
        assertThat(handler.getOBXResultStatus(0, 0)).isEqualTo("Final");
        assertThat(handler.getOBXResultStatus(0, 1)).isEqualTo("Pending");
        assertThat(handler.isOBXAbnormal(0, 0)).isFalse();
        assertThat(handler.isOBXAbnormal(0, 1)).isTrue();
        assertThat(handler.getOBXAbnormalFlag(0, 1)).isEqualTo("H");
        assertThat(handler.getOBXName(0, 0)).isEqualTo("Glucose");
        assertThat(handler.getOBXResult(0, 0)).isEqualTo("5.2");
        assertThat(handler.getOBXUnits(0, 0)).isEqualTo("mmol/L");
        assertThat(handler.getOBXReferenceRange(0, 0)).isEqualTo("3.6-6.0");
        assertThat(handler.getFirstName()).isEqualTo("FAKE-ALEX");
        assertThat(handler.getLastName()).isEqualTo("FAKE-SMITH");
        assertThat(handler.getPatientName()).isEqualTo("FAKE-ALEX FAKE-SMITH");
        assertThat(handler.getSex()).isEqualTo("M");
        assertThat(handler.getHealthNum()).isEqualTo("9876543210");
        assertThat(handler.getAccessionNum()).isEqualTo("ACC-CDL-1");
        assertThat(handler.isOBXEmbeddedDocument(0, 2)).isTrue();
        assertThat(handler.getOBXDocumentEncoding(0, 2)).isEqualTo("A");
        assertThat(handler.getOBXEmbeddedDocumentText(0, 2))
                .matches("FAKE cdl one<br ?/?>FAKE cdl two");
    }

    @Test
    void shouldResolveDefaultProgramAndRespectAdmissions_inDetermineNoteRole() {
        registerMock(CaseManagementNoteLinkDAO.class, mock(CaseManagementNoteLinkDAO.class));
        registerMock(ProgramAccessDAO.class, mock(ProgramAccessDAO.class));
        registerMock(RoleProgramAccessDAO.class, mock(RoleProgramAccessDAO.class));
        registerMock(SecroleDao.class, mock(SecroleDao.class));

        ProgramProviderDAO programProviderDao = createAndRegisterMock(ProgramProviderDAO.class);
        ProviderDefaultProgramDao defaultProgramDao = createAndRegisterMock(ProviderDefaultProgramDao.class);
        AdmissionDao admissionDao = createAndRegisterMock(AdmissionDao.class);

        Program program100 = new Program();
        program100.setId(100);
        Admission admission100 = new Admission();
        admission100.setProgramId(100);
        admission100.setProgram(program100);

        ProgramProvider providerIn100 = new ProgramProvider();
        providerIn100.setProviderNo("999998");
        providerIn100.setProgramId(100L);
        providerIn100.setProgram(program100);
        providerIn100.setRoleId(7L);

        when(admissionDao.getCurrentAdmissions(42)).thenReturn(List.of(admission100));
        when(programProviderDao.getProgramProvidersByProvider("999998")).thenReturn(List.of(providerIn100));
        when(programProviderDao.getProgramProviderByProviderProgramId("999998", 100L))
                .thenReturn(List.of(providerIn100));
        when(programProviderDao.getProgramProvider("999998", 100L)).thenReturn(providerIn100);

        String previousProgramsFlag = CarlosProperties.getInstance().getProperty("program");
        try {
            // 1. Programs disabled: sets reporter role "0" and returns false
            CarlosProperties.getInstance().setProperty("program", "false");
            CaseManagementNote disabledNote = new CaseManagementNote();
            disabledNote.setProviderNo("999998");
            assertThat(CaseManagementEntry2Action.determineNoteRole(disabledNote, "999998", "42")).isFalse();
            assertThat(disabledNote.getReporter_caisi_role()).isEqualTo("0");

            // 2. Programs enabled with accessible default program: assigns program_no and roleId
            CarlosProperties.getInstance().setProperty("program", "true");
            ProviderDefaultProgram matchingDefault = new ProviderDefaultProgram();
            matchingDefault.setProviderNo("999998");
            matchingDefault.setProgramId(100);
            when(defaultProgramDao.getProgramByProviderNo("999998")).thenReturn(List.of(matchingDefault));

            CaseManagementNote matchedNote = new CaseManagementNote();
            matchedNote.setProviderNo("999998");
            assertThat(CaseManagementEntry2Action.determineNoteRole(matchedNote, "999998", "42")).isTrue();
            assertThat(matchedNote.getProgram_no()).isEqualTo("100");
            assertThat(matchedNote.getReporter_caisi_role()).isEqualTo("7");

            // 3. Programs enabled with default program outside patient admissions: returns false without mutating program_no
            ProviderDefaultProgram inaccessibleDefault = new ProviderDefaultProgram();
            inaccessibleDefault.setProviderNo("999998");
            inaccessibleDefault.setProgramId(200);
            when(defaultProgramDao.getProgramByProviderNo("999998")).thenReturn(List.of(inaccessibleDefault));

            CaseManagementNote unmatchedNote = new CaseManagementNote();
            unmatchedNote.setProviderNo("999998");
            assertThat(CaseManagementEntry2Action.determineNoteRole(unmatchedNote, "999998", "42")).isFalse();
            assertThat(unmatchedNote.getProgram_no()).isNull();
        } finally {
            restoreProperty("program", previousProgramsFlag);
        }
    }

    private static Path writeSampleLogoPng(Path target) throws Exception {
        BufferedImage img = new BufferedImage(320, 160, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 320, 160);
        g.dispose();
        ImageIO.write(img, "png", target.toFile());
        return target;
    }

    private static Image extractCellImage(PdfPCell cell) {
        if (cell.getImage() != null) {
            return cell.getImage();
        }
        if (cell.getCompositeElements() != null) {
            for (Object element : cell.getCompositeElements()) {
                if (element instanceof Image image) {
                    return image;
                }
            }
        }
        return null;
    }

    private static boolean hasEmbeddedImage(PDResources resources) throws Exception {
        for (COSName name : resources.getXObjectNames()) {
            if (resources.getXObject(name) instanceof PDImageXObject) {
                return true;
            }
        }
        return false;
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }
}
