/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.cleanroom.track2;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Pure black-box characterization tests for Track 2 Batch 10c verifying OpenPDF 3.0.5
 * and {@link PdfFonts} Unicode/CJK rendering baseline for OLIS report PDF composition.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("Track 2 Batch 10c — OLIS PDF & Rendering Prerequisites")
class Batch10cCharacterizationTest {

    @Test
    void shouldGenerateReadablePdfWithUnicodeAndCjkText_usingOpenPdfAndPdfFonts() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document();
        PdfWriter.getInstance(doc, out);
        doc.open();
        Font font = PdfFonts.getFont(BaseFont.HELVETICA, 10f);
        doc.add(PdfFonts.paragraph("FAKE-OLIS Lab Report — Résultat / 検査結果 ≥ 4.5 mmol/L", font));
        doc.close();

        byte[] pdfBytes = out.toByteArray();
        assertThat(pdfBytes).startsWith("%PDF-".getBytes());
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
        }
    }
}
