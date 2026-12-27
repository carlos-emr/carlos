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

import java.awt.Font;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;

import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JRPrintFrame;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.fonts.FontFace;
import net.sf.jasperreports.engine.fonts.FontFamily;
import net.sf.jasperreports.engine.fonts.FontUtil;

/**
 * Checks text on fixed-layout clinical reports against the bundled font before any PDF bytes are sent.
 * Templates must retain the original text and truncation index when they are compiled.
 *
 * @since 2026-12-19
 */
public final class JasperTextGuard {
    private static final String FONT_NAME = "DejaVu Sans";

    private JasperTextGuard() { }

    /** The caller can describe the failure without exposing a patient name or other clinical text. */
    public enum Reason { FONT_UNAVAILABLE, UNSUPPORTED_CHARACTER, TEXT_OVERFLOW }

    /** A checked report cannot be delivered without losing text. */
    public static final class RenderingFailure extends IllegalStateException {
        private static final long serialVersionUID = 1L;
        private final Reason reason;

        private RenderingFailure(Reason reason) {
            super(reason.name());
            this.reason = reason;
        }

        /** @return a fixed failure category safe to present to a user */
        public Reason reason() { return reason; }
    }

    /**
     * Requires all four embedded DejaVu Sans faces. A host-installed substitute has different metrics.
     *
     * @param context JasperReports context used to render the selected templates
     * @return the embedded family
     * @throws RenderingFailure if the bundled font is unavailable
     */
    public static FontFamily fontFamily(JasperReportsContext context) {
        try {
            var info = FontUtil.getInstance(context).getFontInfo(FONT_NAME, Locale.ROOT);
            if (info == null) throw new RenderingFailure(Reason.FONT_UNAVAILABLE);
            FontFamily family = info.getFontFamily();
            if (!"Identity-H".equals(family.getPdfEncoding()) || !Boolean.TRUE.equals(family.isPdfEmbedded())) {
                throw new RenderingFailure(Reason.FONT_UNAVAILABLE);
            }
            requireFace(family.getNormalFace());
            requireFace(family.getBoldFace());
            requireFace(family.getItalicFace());
            requireFace(family.getBoldItalicFace());
            return family;
        } catch (RenderingFailure e) {
            throw e;
        } catch (RuntimeException _) {
            // Jasper may throw when the font extension or one of its resources is unavailable.
            throw new RenderingFailure(Reason.FONT_UNAVAILABLE);
        }
    }

    private static void requireFace(FontFace face) {
        if (face == null || face.getTtf() == null || !face.getTtf().startsWith("net/sf/jasperreports/fonts/dejavu/")
                || face.getFont() == null) {
            throw new RenderingFailure(Reason.FONT_UNAVAILABLE);
        }
    }

    /**
     * Verifies every rendered field, including nested frames and all continuation pages.
     *
     * @param print filled report whose text has not yet been exported
     * @param family embedded family returned by {@link #fontFamily(JasperReportsContext)}
     * @param minimumSize smallest legible size, in the units of the page of this template
     * @throws RenderingFailure if a glyph, font or required part of the text would be lost
     */
    public static void check(JasperPrint print, FontFamily family, float minimumSize) {
        check(print, family, _ -> minimumSize);
    }

    /** The same check for a form whose fields have limits of their own. */
    static void check(JasperPrint print, FontFamily family, ToDoubleFunction<JRPrintText> minimumSize) {
        check(print, family, minimumSize, _ -> { throw new RenderingFailure(Reason.TEXT_OVERFLOW); });
    }

    /**
     * The same check for a caller that prints a long text elsewhere in full ({@link JasperContinuedText}).
     *
     * @param minimumSize smallest legible size of a text, in the units of the page
     * @param tooLong receives every text that its box cuts or shrinks below the smallest size
     * @throws RenderingFailure if a glyph or a font is missing
     */
    static void check(JasperPrint print, FontFamily family, ToDoubleFunction<JRPrintText> minimumSize, Consumer<JRPrintText> tooLong) {
        for (var page : print.getPages()) checkElements(page.getElements(), family, minimumSize, tooLong);
    }

    private static void checkElements(List<JRPrintElement> elements, FontFamily family, ToDoubleFunction<JRPrintText> minimumSize, Consumer<JRPrintText> tooLong) {
        for (JRPrintElement element : elements) {
            if (element instanceof JRPrintFrame frame) checkElements(frame.getElements(), family, minimumSize, tooLong);
            if (element instanceof JRPrintText text) checkField(text, family, minimumSize, tooLong);
        }
    }

    private static void checkField(JRPrintText text, FontFamily family, ToDoubleFunction<JRPrintText> minimumSize, Consumer<JRPrintText> tooLong) {
        String original = text.getOriginalText();
        if (original == null || original.isBlank()) return;
        if (!FONT_NAME.equals(text.getFontName())) throw new RenderingFailure(Reason.FONT_UNAVAILABLE);
        Font font = face(family, text.isBold(), text.isItalic()).getFont();
        if (original.codePoints().anyMatch(cp -> cp != '\n' && cp != '\r' && cp != '\t' && !font.canDisplay(cp))) {
            throw new RenderingFailure(Reason.UNSUPPORTED_CHARACTER);
        }
        Integer cut = text.getTextTruncateIndex();
        if ((cut != null && !original.substring(cut).isBlank()) || text.getFontSize() < minimumSize.applyAsDouble(text)) tooLong.accept(text);
    }

    private static FontFace face(FontFamily family, boolean bold, boolean italic) {
        if (bold) return italic ? family.getBoldItalicFace() : family.getBoldFace();
        return italic ? family.getItalicFace() : family.getNormalFace();
    }
}
