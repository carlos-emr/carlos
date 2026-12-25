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
package io.github.carlos_emr.carlos.form.util;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JRStaticText;
import net.sf.jasperreports.engine.JRTextElement;
import net.sf.jasperreports.engine.JRTextField;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.design.JRDesignExpression;
import net.sf.jasperreports.engine.design.JRDesignParameter;
import net.sf.jasperreports.engine.design.JRDesignTextField;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.fonts.FontFamily;
import net.sf.jasperreports.engine.type.TextAdjustEnum;
import net.sf.jasperreports.engine.util.JRElementsVisitor;
import net.sf.jasperreports.engine.util.JRVisitorSupport;
import net.sf.jasperreports.engine.xml.JRXmlLoader;

/**
 * Fills the fixed pages of one printed record. A text that is too long for its box is not cut and does not refuse the
 * print: the box names a sign, and the complete text follows under that sign on a sheet behind the form.
 *
 * <p>One instance serves one print. It holds clinical text and must not be cached.
 *
 * @since 2026-12-22
 */
public final class JasperContinuedText {
    private static final String ADDED_TEXT = "/oscar/form/added-text.jrxml";
    /** Smallest size that a text shrinks to, in points on letter paper. A field that is written smaller on the form keeps its size. */
    private static final float SMALLEST = 6f;
    private static final float LETTER_WIDTH = 612f;
    private static JasperReport addedText;

    private final JasperReportsContext context;
    private final FontFamily family;
    private final List<Map<String, ?>> texts = new ArrayList<>();

    /** Reads the template of a page again, because a page with a moved text is compiled for this print alone. */
    @FunctionalInterface
    public interface Template {
        InputStream open() throws IOException;
    }

    /**
     * @param family embedded family returned by {@link JasperTextGuard#fontFamily(JasperReportsContext)}
     */
    public JasperContinuedText(JasperReportsContext context, FontFamily family) {
        this.context = context;
        this.family = family;
    }

    /**
     * Fills one page of the form.
     *
     * @param report the compiled template
     * @param template the source of the same template; its elements are found again by their UUID
     * @param page number that the added sheet names beside each text
     * @param names of the patient; every page keeps the beginning of a name that is too long, so that the pages of two patients can be told apart
     * @throws JasperTextGuard.RenderingFailure if a font or a character is missing
     */
    public JasperPrint fill(JasperReport report, Template template, Map<String, Object> parameters, int page, List<String> names) throws JRException {
        var print = JasperFillManager.getInstance(context).fill(report, parameters, new JREmptyDataSource());
        var moved = new HashMap<UUID, String>();
        Map<UUID, Float> smallest = smallest(report);
        JasperTextGuard.check(print, family, text -> smallest.get(text.getUUID()), text -> moved.put(text.getUUID(), move(text, smallest.get(text.getUUID()), page, names.contains(text.getOriginalText()))));
        if (moved.isEmpty()) return print;
        JasperDesign design;
        try (var input = template.open()) {
            design = JRXmlLoader.load(context, input);
        } catch (IOException e) {
            throw new JRException("Could not load report template", e);
        }
        // As parameters, because an expression is compiled as code and the words can have letters of the record in them.
        var words = new HashMap<>(parameters);
        var expressions = new HashMap<UUID, String>();
        for (var text : moved.entrySet()) {
            var parameter = new JRDesignParameter();
            parameter.setName("moved" + expressions.size());
            parameter.setValueClass(String.class);
            design.addParameter(parameter);
            words.put(parameter.getName(), text.getValue());
            expressions.put(text.getKey(), "$P{" + parameter.getName() + "}");
        }
        JRElementsVisitor.visitReport(design, new JRVisitorSupport() {
            @Override
            public void visitTextField(JRTextField text) {
                String expression = expressions.get(text.getUUID());
                if (expression == null || !(text instanceof JRDesignTextField field)) return;
                field.setExpression(new JRDesignExpression(expression));
                field.setTextAdjust(TextAdjustEnum.SCALE_FONT);
            }
        });
        print = JasperFillManager.getInstance(context).fill(compile(context, design), words, new JREmptyDataSource());
        JasperTextGuard.check(print, family, text -> smallest.get(text.getUUID()));
        return print;
    }

    /** Smallest size of each text of a form, in the units of its page: the pages of some forms are larger than the paper. */
    private static Map<UUID, Float> smallest(JasperReport report) {
        float limit = SMALLEST * report.getPageWidth() / LETTER_WIDTH;
        var sizes = new HashMap<UUID, Float>();
        JRElementsVisitor.visitReport(report, new JRVisitorSupport() {
            @Override
            public void visitTextField(JRTextField text) {
                sizes.put(text.getUUID(), Math.min(limit, text.getFontSize()));
            }

            @Override
            public void visitStaticText(JRStaticText text) {
                sizes.put(text.getUUID(), Math.min(limit, text.getFontSize()));
            }
        });
        return sizes;
    }

    /** Keeps the complete text and returns what the box prints instead. */
    private String move(JRPrintText text, float smallest, int page, boolean isName) {
        String sign = "(" + letters(texts.size()) + ")";
        texts.add(Map.of("heading", sign + " Page " + page, "answer", text.getOriginalText()));
        double room = (double) text.getWidth() - text.getLineBox().getLeftPadding() - text.getLineBox().getRightPadding();
        var font = family.getNormalFace().getFont();
        if (isName) {
            String name = text.getOriginalText();
            for (int end = name.length() - 1; end > 0; end--) {
                String beginning = name.substring(0, end).stripTrailing() + "\u2026 " + sign;
                if (!Character.isHighSurrogate(name.charAt(end - 1)) && width(beginning, font.deriveFont(smallest)) <= room) return beginning;
            }
        }
        String words = "See " + sign + " on the added page";
        return width(words, font.deriveFont(smallest * 1.25f)) <= room ? words : sign;
    }

    private static double width(String text, Font font) {
        return font.getStringBounds(text, new FontRenderContext(null, true, true)).getWidth();
    }

    /** a to z, then aa, ab and so on. Never a digit: beside a printed unit it would be read as a value. */
    private static String letters(int index) {
        String last = Character.toString('a' + index % 26);
        return index < 26 ? last : letters(index / 26 - 1) + last;
    }

    /** Adds the sheet with the moved texts behind the pages, when there is one. */
    public void addSheet(List<JasperPrint> pages, String form, String patientName, String birthDate) throws JRException {
        if (!texts.isEmpty()) pages.add(sheet(form + " — text that continues", "Text that continues", patientName, birthDate, texts));
    }

    /**
     * A sheet with headings and complete texts, over as many pages as they need.
     *
     * @param rows each with a {@code heading} and an {@code answer}
     */
    JasperPrint sheet(String title, String section, String patientName, String birthDate, List<Map<String, ?>> rows) throws JRException {
        var parameters = new HashMap<String, Object>();
        parameters.put("title", title);
        parameters.put("section", section);
        parameters.put("patientName", patientName);
        parameters.put("birthDate", birthDate);
        var print = JasperFillManager.getInstance(context).fill(addedText(context), parameters, new JRMapCollectionDataSource(rows));
        JasperTextGuard.check(print, family, SMALLEST);
        return print;
    }

    /** Compiles a template so that the guard sees the complete text of a field that was cut. */
    public static JasperReport compile(JasperReportsContext context, JasperDesign design) throws JRException {
        var report = JasperCompileManager.getInstance(context).compile(design);
        report.getPropertiesMap().setProperty(JRTextElement.PROPERTY_PRINT_KEEP_FULL_TEXT, "true");
        return report;
    }

    private static synchronized JasperReport addedText(JasperReportsContext context) throws JRException {
        if (addedText == null) {
            try (var input = JasperContinuedText.class.getResourceAsStream(ADDED_TEXT)) {
                if (input == null) throw new IOException("Missing template");
                addedText = compile(context, JRXmlLoader.load(context, input));
            } catch (IOException e) {
                throw new JRException("Could not load the template of the added sheet", e);
            }
        }
        return addedText;
    }
}
