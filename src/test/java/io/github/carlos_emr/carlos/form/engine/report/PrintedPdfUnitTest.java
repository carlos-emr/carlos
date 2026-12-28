/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.apache.pdfbox.util.Matrix;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The tests of reports ask this helper what is on the paper. It must not find what nobody can see. */
@Tag("unit")
@DisplayName("What can be read on a printed page")
class PrintedPdfUnitTest {
    private static void write(PDPageContentStream content, String text, float x, float y) throws IOException {
        content.beginText();
        content.setFont(new PDType1Font(FontName.HELVETICA), 10);
        content.newLineAtOffset(x, y);
        content.showText(text);
        content.endText();
    }

    @Test
    void shouldLeaveOutText_thatIsClippedOrOffThePaper() throws IOException {
        var pdf = new ByteArrayOutputStream();
        try (var document = new PDDocument()) {
            document.addPage(new PDPage());
            try (var content = new PDPageContentStream(document, document.getPage(0))) {
                write(content, "FAKE-before", 50, 700);
                write(content, "FAKE-outside", 50, -20);
                content.saveGraphicsState();
                // The place counts after the change of the coordinates: x 50 to 250, y 400 to 500.
                content.transform(Matrix.getTranslateInstance(50, 400));
                content.addRect(0, 0, 200, 100);
                content.clip();
                write(content, "FAKE-inside", 10, 50);
                write(content, "FAKE-above", 10, 110);
                write(content, "FAKE-half", 10, 97);
                write(content, "FAKE-below", 10, -3);
                content.moveTo(0, 0);
                content.lineTo(100, 0);
                content.lineTo(100, 100);
                content.closePath();
                content.clip();
                write(content, "FAKE-triangle", 20, 5);
                write(content, "FAKE-corner", 5, 80);
                content.restoreGraphicsState();
                write(content, "FAKE-after", 50, 300);
                content.addRect(0, 0, 10, 10);
                content.fill();
                write(content, "FAKE-end", 50, 200);
            }
            document.save(pdf);
        }
        assertThat(PrintedPdf.pages(pdf.toByteArray())).singleElement().asString().contains("FAKE-before", "FAKE-inside", "FAKE-triangle", "FAKE-after", "FAKE-end")
                .doesNotContain("outside", "above", "half", "below", "corner");
        assertThat(PrintedPdf.words(pdf.toByteArray())).extracting(PrintedPdf.Run::text).containsExactly("FAKE-before", "FAKE-inside", "FAKE-triangle", "FAKE-after", "FAKE-end");
        assertThat(PrintedPdf.runs(pdf.toByteArray())).hasSize(5);
    }
}
