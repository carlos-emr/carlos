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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JRPrintFrame;
import net.sf.jasperreports.engine.JRPrintPage;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JRTextField;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.fonts.FontFace;
import net.sf.jasperreports.engine.fonts.FontFamily;
import net.sf.jasperreports.engine.fonts.FontInfo;
import net.sf.jasperreports.engine.fonts.FontUtil;
import net.sf.jasperreports.engine.util.JRElementsVisitor;
import net.sf.jasperreports.engine.util.JRVisitorSupport;
import net.sf.jasperreports.engine.xml.JRXmlLoader;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("form")
@Tag("unit")
class JasperTextGuardUnitTest {
    @Test void onlyAcceptsEmbeddedUnicodeFontsFromBundledExtension() {
        var context = mock(JasperReportsContext.class);
        var util = mock(FontUtil.class);
        var info = mock(FontInfo.class);
        var family = mock(FontFamily.class);
        var face = mock(FontFace.class);
        try (var fonts = mockStatic(FontUtil.class)) {
            fonts.when(() -> FontUtil.getInstance(context)).thenReturn(util);
            refused(context);
            when(util.getFontInfo("DejaVu Sans", Locale.ROOT)).thenReturn(info);
            when(info.getFontFamily()).thenReturn(family);
            refused(context);
            when(family.getPdfEncoding()).thenReturn("Identity-H");
            refused(context);
            when(family.isPdfEmbedded()).thenReturn(true);
            refused(context);
            when(family.getNormalFace()).thenReturn(face);
            refused(context);
            when(face.getTtf()).thenReturn("/host/font.ttf");
            refused(context);
            when(face.getTtf()).thenReturn("net/sf/jasperreports/fonts/dejavu/DejaVuSans.ttf");
            refused(context);
            when(face.getFont()).thenThrow(new IllegalStateException("Internal font details"));
            refused(context);
        }
    }

    private static void refused(JasperReportsContext context) {
        assertThatThrownBy(() -> JasperTextGuard.fontFamily(context))
                .isInstanceOfSatisfying(JasperTextGuard.RenderingFailure.class, failure ->
                        assertThat(failure.reason())
                                .isEqualTo(JasperTextGuard.Reason.FONT_UNAVAILABLE))
                .hasMessage("FONT_UNAVAILABLE");
    }

    @Test void checksNestedTextInAllStylesAndIgnoresOnlyTruncatedWhitespace() {
        var family = JasperTextGuard.fontFamily(DefaultJasperReportsContext.getInstance());
        var print = mock(JasperPrint.class);
        var page = mock(JRPrintPage.class);
        var frame = mock(JRPrintFrame.class);
        var text = mock(JRPrintText.class);
        when(print.getPages()).thenReturn(List.of(page));
        when(page.getElements()).thenReturn(List.of(frame));
        when(frame.getElements()).thenReturn(List.of(text));
        JasperTextGuard.check(print, family, 8);
        when(text.getOriginalText()).thenReturn("   ");
        JasperTextGuard.check(print, family, 8);
        when(text.getOriginalText()).thenReturn("mg\r\n\tÉ   ");
        assertThatThrownBy(() -> JasperTextGuard.check(print, family, 8)).hasMessage("FONT_UNAVAILABLE");
        when(text.getFontName()).thenReturn("DejaVu Sans");
        when(text.getTextTruncateIndex()).thenReturn(6);
        when(text.getFontSize()).thenReturn(8f);
        for (boolean bold : List.of(true, false)) {
            when(text.isBold()).thenReturn(bold);
            for (boolean italic : List.of(true, false)) {
                when(text.isItalic()).thenReturn(italic);
                JasperTextGuard.check(print, family, 8);
            }
        }
        assertThatThrownBy(() -> JasperTextGuard.check(print, family, 9)).hasMessage("TEXT_OVERFLOW");
        when(text.getTextTruncateIndex()).thenReturn(5);
        assertThatThrownBy(() -> JasperTextGuard.check(print, family, 8)).hasMessage("TEXT_OVERFLOW");
        when(text.getTextTruncateIndex()).thenReturn(null);
        when(text.getOriginalText()).thenReturn("Subject 月");
        assertThatThrownBy(() -> JasperTextGuard.check(print, family, 8)).hasMessage("UNSUPPORTED_CHARACTER");
    }

    /** A long text is replaced by its sign through the identifier of the box. A box that shares it would lose its own answer. */
    @ParameterizedTest
    @CsvSource({"bcar2020/BCAR2020_pg, 6", "rourke2017/page, 4", "rourke2020/page, 4"})
    void shouldGiveEveryTextBox_anIdentifierOfItsOwn(String form, int pages) throws Exception {
        for (int page = 1; page <= pages; page++) {
            var boxes = new ArrayList<UUID>();
            try (var template = JasperTextGuard.class.getResourceAsStream("/oscar/form/" + form + page + ".jrxml")) {
                JRElementsVisitor.visitReport(JRXmlLoader.load(DefaultJasperReportsContext.getInstance(), template), new JRVisitorSupport() {
                    @Override
                    public void visitTextField(JRTextField text) {
                        boxes.add(text.getUUID());
                    }
                });
            }
            assertThat(boxes).as("%s%d", form, page).hasSizeGreaterThan(10).doesNotHaveDuplicates();
        }
    }
}
