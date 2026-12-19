/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfStamper;

import java.io.IOException;

/** Carry a full answer under its trusted label when a fixed report has no room for it. */
final class NativeReportContinuation {
    private final StringBuilder answers = new StringBuilder();

    void add(String label, String fullValue) {
        if (label == null || label.isBlank() || fullValue == null || fullValue.isBlank()) {
            throw new IllegalArgumentException("Missing continuation label or answer");
        }
        answers.append(label).append('\n').append(fullValue).append("\n\n");
    }

    boolean isEmpty() {
        return answers.isEmpty();
    }

    void append(PdfStamper stamper, int pages, String reportTitle, NativeRowSnapshot snapshot) throws IOException {
        if (answers.isEmpty()) return;
        if (pages < 1 || reportTitle == null || reportTitle.isBlank() || answers.length() > 1_048_576) {
            throw new IOException("Invalid form continuation");
        }
        var base = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        var heading = new Font(base, 10);
        String version = snapshot.source() > 0 ? "Source record " + snapshot.source() : "New record";
        String identity = "Chart " + snapshot.patient() + "  /  " + version;
        var content = new ColumnText(null);
        content.addText(PdfFonts.phrase(12, answers.toString(), new Font(base, 10)));
        int status;
        int page = pages;
        do {
            if (++page > pages + 128) throw new IOException("Form continuation exceeds page limit");
            stamper.insertPage(page, PageSize.LETTER);
            var canvas = stamper.getOverContent(page);
            PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT,
                    reportTitle + "  /  Continuation  /  Page " + page, heading, 30, 758, 0);
            PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT, identity, heading, 30, 741, 0);
            content.setCanvas(canvas);
            content.setSimpleColumn(30, 30, 582, 724, 13, PdfContentByte.ALIGN_LEFT);
            status = content.go();
            if (ColumnText.hasMoreText(status) && content.getLinesWritten() == 0) {
                throw new IOException("Form continuation cannot be placed");
            }
        } while (ColumnText.hasMoreText(status));
    }
}
