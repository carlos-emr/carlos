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
package io.github.carlos_emr.carlos.form.util;

import io.github.carlos_emr.carlos.form.model.BooleanValueForm;
import io.github.carlos_emr.carlos.form.model.FormBooleanValue;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("report")
class RourkeJasperChoicesIntegrationTest {
    private static final String FIRST = "p1_breastFeeding1w";
    private static final String SECOND = "p1_breastFeeding2w";
    private static final String THIRD = "p1_breastFeeding1m";
    private static final String OK = "Ok";
    private static final String CONCERN = "OkConcerns";

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldLeaveUnansweredBoxesBlankAndPreserveBothTypesOfMark(int year) throws Exception {
        var values = editorProperties(year);
        var original = new Properties();
        original.putAll(values);
        var selected = new Properties();
        selected.setProperty(SECOND + CONCERN, "checked='checked'");
        selected.setProperty(THIRD + OK, "checked='checked'");

        var blank = render(year, new Properties());
        var expected = render(year, selected);
        var actual = render(year, values);
        int y = year == 2017 ? 690 : 672;
        assertThat(pixels(actual, 72, y)).isEqualTo(pixels(blank, 72, y));
        for (int x : List.of(599, 1132)) {
            assertThat(pixels(actual, x, y)).isEqualTo(pixels(expected, x, y)).isNotEqualTo(pixels(blank, x, y));
        }
        assertThat(values).isEqualTo(original);
    }

    private static Properties editorProperties(int year) {
        BooleanValueForm editor = year == 2017 ? new FormRourke2017() : new FormRourke2020();
        editor.setBooleanValueMap(new HashMap<>());
        put(editor, FIRST + OK, false);
        put(editor, FIRST + CONCERN, null);
        put(editor, SECOND + OK, null);
        put(editor, SECOND + CONCERN, true);
        put(editor, THIRD + OK, true);
        put(editor, THIRD + CONCERN, false);
        var values = new Properties();
        editor.projectBooleanValues(values, new String[]{FIRST, SECOND, THIRD}, new String[]{OK, CONCERN});
        assertThat(values).containsEntry(FIRST + OK, "").containsEntry(FIRST + CONCERN, "")
                .containsEntry(SECOND + OK, "").containsEntry(THIRD + CONCERN, "");
        return values;
    }

    private static void put(BooleanValueForm editor, String field, Boolean value) {
        editor.getBooleanValueMap().put(field, new FormBooleanValue(editor.getFormTable(), 1, field, value));
    }

    private static int[] pixels(BufferedImage image, int x, int y) {
        return image.getRGB(x, y, 20, 24, null, 0, 20);
    }

    private static BufferedImage render(int year, Properties values) throws Exception {
        var data = new ByteArrayOutputStream();
        if (year == 2017) Rourke2017PdfReport.write(data, values, List.of(1));
        else Rourke2020PdfReport.write(data, values, List.of(1));
        try (var document = Loader.loadPDF(data.toByteArray())) {
            return new PDFRenderer(document).renderImageWithDPI(0, 72);
        }
    }
}
