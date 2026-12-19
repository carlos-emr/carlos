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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.fax.util;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.fax.core.FaxAccount;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.utility.ClinicLogoUtility;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.openpdf.text.Image;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;

/**
 * Clean-room unit tests for Batch 8b1 {@link PdfCoverPageCreator} letterhead / section border
 * behavior and {@link ClinicLogoUtility} PDF image geometry and fail-open handling.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Isolated
@DisplayName("Batch 8b1 PdfCoverPageCreator and ClinicLogoUtility clean-room tests")
class PdfCoverPageAndLogoCleanRoomUnitTest {

    @Test
    @DisplayName("PdfCoverPageCreator embeds logo letterhead only when faxLogoInCoverPage is configured")
    void shouldEmbedLetterheadOnlyWhenConfigured(@TempDir Path tempDir) throws Exception {
        Path logoPng = writeLogo(tempDir.resolve("fake-letterhead.png"), 400, 200);
        FaxRecipient recipient = new FaxRecipient();
        recipient.setName("FAKE Clinic");
        recipient.setFax("416-555-0199");

        FaxAccount sender = new FaxAccount();
        sender.setName("FAKE Sender");
        sender.setPhone("416-555-0101");
        sender.setFax("416-555-0102");
        sender.setSubText("FAKE Subtext");
        sender.setFaxNumberOwner("FAKE Owner");
        sender.setLetterheadName("Dr. FAKE");
        sender.setAddress("123 FAKE Road");

        String prevFlag = CarlosProperties.getInstance().getProperty("faxLogoInCoverPage");
        String prevLogo = CarlosProperties.getInstance().getProperty("clinicLetterheadLogo");
        try {
            CarlosProperties.getInstance().setProperty("clinicLetterheadLogo", logoPng.toString());

            // Disabled: no logo XObject in generated cover page
            CarlosProperties.getInstance().remove("faxLogoInCoverPage");
            byte[] noLogoPdf = new PdfCoverPageCreator("FAKE memo", 1, recipient, sender).createCoverPage();
            try (PDDocument doc = Loader.loadPDF(noLogoPdf)) {
                assertThat(hasImageXObject(doc.getPage(0).getResources())).isFalse();
            }

            // Enabled: logo XObject embedded alongside clinic address
            CarlosProperties.getInstance().setProperty("faxLogoInCoverPage", "yes");
            byte[] withLogoPdf = new PdfCoverPageCreator("FAKE memo", 1, recipient, sender).createCoverPage();
            try (PDDocument doc = Loader.loadPDF(withLogoPdf)) {
                assertThat(hasImageXObject(doc.getPage(0).getResources())).isTrue();
            }
        } finally {
            restore("faxLogoInCoverPage", prevFlag);
            restore("clinicLetterheadLogo", prevLogo);
        }
    }

    @Test
    @DisplayName("PdfCoverPageCreator appendSection applies TOP|BOTTOM borders only when explicitly requested")
    void shouldApplySectionBordersOnlyWhenRequested() throws Exception {
        PdfCoverPageCreator creator = new PdfCoverPageCreator("FAKE");
        Method borderless = PdfCoverPageCreator.class.getDeclaredMethod("appendSection", PdfPTable.class, PdfPTable.class);
        borderless.setAccessible(true);
        Method bordered = PdfCoverPageCreator.class.getDeclaredMethod(
                "appendSection", PdfPTable.class, PdfPTable.class, int.class);
        bordered.setAccessible(true);

        PdfPTable parent = new PdfPTable(1);
        borderless.invoke(creator, parent, new PdfPTable(1));
        bordered.invoke(creator, parent, new PdfPTable(1), PdfPCell.TOP | PdfPCell.BOTTOM);

        assertThat(parent.size()).isEqualTo(2);
        assertThat(parent.getRow(0).getCells()[0].getBorder()).isEqualTo(PdfPCell.NO_BORDER);
        assertThat(parent.getRow(1).getCells()[0].getBorder()).isEqualTo(PdfPCell.TOP | PdfPCell.BOTTOM);
    }

    @Test
    @DisplayName("ClinicLogoUtility preserves aspect ratio at 65pt height and fails open on corrupt file")
    void shouldScaleLogoAndFailOpenOnCorruptFile(@TempDir Path tempDir) throws Exception {
        Path validLogo = writeLogo(tempDir.resolve("fake-valid.png"), 260, 130);
        Path corruptLogo = tempDir.resolve("fake-corrupt.png");
        Files.writeString(corruptLogo, "not-an-image", StandardCharsets.UTF_8);

        String prevLogo = CarlosProperties.getInstance().getProperty("clinicLetterheadLogo");
        String prevConsult = CarlosProperties.getInstance().getProperty("faxLogoInConsultation");
        try {
            CarlosProperties.getInstance().remove("faxLogoInConsultation");
            CarlosProperties.getInstance().setProperty("clinicLetterheadLogo", validLogo.toString());

            PdfPTable validTable = ClinicLogoUtility.createLogoHeader();
            assertThat(validTable.size()).isEqualTo(1);
            PdfPCell cell = validTable.getRow(0).getCells()[0];
            assertThat(cell.getPaddingLeft()).isEqualTo(-11f);
            assertThat(cell.getFixedHeight()).isEqualTo(70f);
            assertThat(cell.getBorder()).isEqualTo(PdfPCell.NO_BORDER);
            Image image = cell.getImage();
            if (image == null && cell.getCompositeElements() != null) {
                for (Object el : cell.getCompositeElements()) {
                    if (el instanceof Image img) {
                        image = img;
                        break;
                    }
                }
            }
            assertThat(image).isNotNull();
            assertThat(image.getScaledHeight()).isEqualTo(65f);
            assertThat(image.getScaledWidth()).isEqualTo(130f);
            assertThat(image.getBorder()).isEqualTo(Image.NO_BORDER);

            CarlosProperties.getInstance().setProperty("clinicLetterheadLogo", corruptLogo.toString());
            PdfPTable corruptTable = ClinicLogoUtility.createLogoHeader();
            assertThat(corruptTable.size()).isZero();
        } finally {
            restore("clinicLetterheadLogo", prevLogo);
            restore("faxLogoInConsultation", prevConsult);
        }
    }

    private static Path writeLogo(Path file, int width, int height) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.DARK_GRAY);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ImageIO.write(img, "png", file.toFile());
        return file;
    }

    private static boolean hasImageXObject(PDResources resources) throws Exception {
        for (COSName name : resources.getXObjectNames()) {
            if (resources.getXObject(name) instanceof PDImageXObject) {
                return true;
            }
        }
        return false;
    }

    private static void restore(String key, String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previous);
        }
    }
}
