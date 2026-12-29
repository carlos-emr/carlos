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
package io.github.carlos_emr.carlos.form.pdfservlet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.openpdf.text.Element;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfContentByte;

/**
 * A printed form's value is set small enough to stay on its blank when its print-config line says {@code fit}.
 *
 * <p>Mental Health Act Form 14 printed the consenting physician's name from x=415 on the "examination by" line, at a
 * fixed 10pt: a name of more than about twenty characters ran past the blank and off the right edge of the paper,
 * so the signed consent showed a cut name. A config line ending {@code fit, <far edge>} now has the value set in the
 * largest size, down to {@link FrmPDFServlet#MIN_FIT_FONT_SIZE}, at which it ends before that edge.</p>
 *
 * @since 2026-10-22
 */
@Tag("unit")
@Tag("form")
@DisplayName("FrmPDFServlet fit fields")
class FrmPDFServletFitFieldUnitTest {

    /** Letter width, the page of every Mental Health Act form template. */
    private static final float PAGE_WIDTH = 612f;

    private static BaseFont helvetica;

    @BeforeAll
    static void loadFont() throws Exception {
        helvetica = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
    }

    @Test
    @DisplayName("should keep the configured size for a value that already fits")
    void shouldKeepConfiguredSize_whenValueFits() {
        assertThat(FrmPDFServlet.fittedFontSize(helvetica, "Dr. Lee", 10f, 179f)).isEqualTo(10f);
    }

    @Test
    @DisplayName("should shrink a long value until it is exactly as wide as its blank")
    void shouldShrinkToBlankWidth_whenValueIsTooLong() {
        String name = "FAKE-PW0123456789abcdef BP 120/80 & HR 72; pt's c/o SOB";

        float size = FrmPDFServlet.fittedFontSize(helvetica, name, 10f, 179f);

        assertThat(size).isLessThan(10f).isGreaterThanOrEqualTo(FrmPDFServlet.MIN_FIT_FONT_SIZE);
        assertThat(helvetica.getWidthPoint(name, size)).isCloseTo(179f, within(0.01f));
    }

    @Test
    @DisplayName("should never shrink below the minimum size")
    void shouldStopAtMinimumSize_whenValueCannotFit() {
        String wide = "W".repeat(60);

        assertThat(FrmPDFServlet.fittedFontSize(helvetica, wide, 10f, 179f)).isEqualTo(FrmPDFServlet.MIN_FIT_FONT_SIZE);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("should keep the configured size for a blank value")
    void shouldKeepConfiguredSize_whenValueIsBlank(String value) {
        assertThat(FrmPDFServlet.fittedFontSize(helvetica, value, 10f, 179f)).isEqualTo(10f);
    }

    @Test
    @DisplayName("should read a print-config line's alignment, centring anything but left and right")
    void shouldReadAlignment_fromFirstColumn() {
        assertThat(FrmPDFServlet.alignmentOf(" left ")).isEqualTo(PdfContentByte.ALIGN_LEFT);
        assertThat(FrmPDFServlet.alignmentOf("right")).isEqualTo(PdfContentByte.ALIGN_RIGHT);
        assertThat(FrmPDFServlet.alignmentOf("center")).isEqualTo(PdfContentByte.ALIGN_CENTER);
        assertThat(FrmPDFServlet.alignmentOf("anything")).isEqualTo(PdfContentByte.ALIGN_CENTER);
    }

    @Test
    @DisplayName("should give the column branch the alignment values ColumnText expects")
    void shouldMatchColumnTextAlignment_forEveryConfiguredValue() {
        // The rectangle (column) branch hands alignmentOf's result to ColumnText, which reads Element's constants.
        assertThat(FrmPDFServlet.alignmentOf("left")).isEqualTo(Element.ALIGN_LEFT);
        assertThat(FrmPDFServlet.alignmentOf("right")).isEqualTo(Element.ALIGN_RIGHT);
        assertThat(FrmPDFServlet.alignmentOf("center")).isEqualTo(Element.ALIGN_CENTER);
    }

    @ParameterizedTest
    @CsvSource({"30,220", "315,500", "425,610"})
    @DisplayName("should keep a long name within each configured blank on a Letter page")
    void shouldKeepFitFieldsOnPage_whenBlanksStartAtDifferentOffsets(float x, float edge) {
        String name = "Dr. FAKE-Long Family Name, Medical Centre";
        float available = edge - x;
        assertThat(helvetica.getWidthPoint(name, 10f)).isGreaterThan(available);

        float size = FrmPDFServlet.fittedFontSize(helvetica, name, 10f, available);

        assertThat(size).isBetween(FrmPDFServlet.MIN_FIT_FONT_SIZE, 10f);
        assertThat(x + helvetica.getWidthPoint(name, size)).isCloseTo(edge, within(0.01f)).isLessThanOrEqualTo(PAGE_WIDTH);
    }
}
