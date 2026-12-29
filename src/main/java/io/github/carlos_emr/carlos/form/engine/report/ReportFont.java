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

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.openpdf.text.Chunk;
import org.openpdf.text.Font;
import org.openpdf.text.pdf.BaseFont;

/** One face, size and colour of a report. Always a bundled face; a character it lacks is measured in the fallback that draws it. */
final class ReportFont {
    private final String face;
    private final Font unit;
    private final Map<Integer, Float> widths = new HashMap<>();
    final float size;
    final Color colour;

    private static final float MIN_FONT_SIZE = 0.1f;

    private ReportFont(String face, float size, Color colour) {
        this.face = face;
        this.size = size > 0 && Float.isFinite(size) ? Math.max(size, MIN_FONT_SIZE) : 1f;
        this.colour = colour;
        unit = at(1000);
    }

    /** The font of a mark: what it does not set comes from the report, then 10 point sans in black. */
    static ReportFont of(JsonNode report, JsonNode mark, float scale) {
        String family = setting(report, mark, "family").asText("sans");
        boolean bold = setting(report, mark, "bold").asBoolean();
        boolean italic = setting(report, mark, "italic").asBoolean();
        String face = switch (family) {
            case "serif" -> bold ? italic ? BaseFont.TIMES_BOLDITALIC : BaseFont.TIMES_BOLD : italic ? BaseFont.TIMES_ITALIC : BaseFont.TIMES_ROMAN;
            case "mono" -> bold ? italic ? BaseFont.COURIER_BOLDOBLIQUE : BaseFont.COURIER_BOLD : italic ? BaseFont.COURIER_OBLIQUE : BaseFont.COURIER;
            default -> bold ? italic ? BaseFont.HELVETICA_BOLDOBLIQUE : BaseFont.HELVETICA_BOLD : italic ? BaseFont.HELVETICA_OBLIQUE : BaseFont.HELVETICA;
        };
        return new ReportFont(face, (float) setting(report, mark, "size").asDouble(10) * scale, colour(setting(report, mark, "colour").asText("#000000")));
    }

    /** For what the engine itself adds to a page. */
    static ReportFont plain(float size, Color colour) {
        return new ReportFont(BaseFont.HELVETICA, size, colour);
    }

    static ReportFont plain(float size) {
        return plain(size, Color.BLACK);
    }

    static ReportFont bold(float size) {
        return new ReportFont(BaseFont.HELVETICA_BOLD, size, Color.BLACK);
    }

    ReportFont sized(float points) {
        return new ReportFont(face, points, colour);
    }

    private static JsonNode setting(JsonNode report, JsonNode mark, String name) {
        return mark.has(name) ? mark.get(name) : report.path(name);
    }

    static Color colour(String hex) {
        return new Color(Integer.parseInt(hex.substring(1), 16));
    }

    Font at(float points) {
        float safe = points > 0 && Float.isFinite(points) ? Math.max(points, MIN_FONT_SIZE) : 1f;
        return PdfFonts.getFont(face, safe, Font.NORMAL, colour);
    }

    float ascent(float points) {
        return unit.getBaseFont().getFontDescriptor(BaseFont.ASCENT, points);
    }

    /** Height of a capital letter, which is what most lines reach. */
    float capital(float points) {
        return unit.getBaseFont().getFontDescriptor(BaseFont.CAPHEIGHT, points);
    }

    float descent(float points) {
        return -unit.getBaseFont().getFontDescriptor(BaseFont.DESCENT, points);
    }

    /** Width at size 1. */
    float width(String text) {
        float width = 0;
        for (int i = 0, point; i < text.length(); i += Character.charCount(point)) width += width(point = text.codePointAt(i));
        return width;
    }

    private float width(int point) {
        return widths.computeIfAbsent(point, key -> (float) PdfFonts.phrase(Character.toString(key), unit).getChunks().stream()
                .map(Chunk.class::cast).mapToDouble(chunk -> chunk.getFont().getBaseFont().getWidthPoint(chunk.getContent(), 1)).sum());
    }

    /** Longer than any word or value: a line of dashes or a web address. It must not make the text around it small. */
    private static final int LONGEST_WORD = 30;

    /** Where a line may end. */
    enum Break { SPACE, HYPHEN, ANYWHERE }

    /** Breaks at spaces and after hyphens and, where a word is wider than the line, inside the word. */
    List<String> wrap(String paragraph, float available) {
        return wrap(paragraph, available, Break.ANYWHERE);
    }

    /** @return lines, of which one is wider than wanted when it has no place where it may end */
    List<String> wrap(String paragraph, float available, Break at) {
        if (available <= 0 || !Float.isFinite(available)) return List.of(paragraph.stripTrailing());
        var lines = new ArrayList<String>();
        int start = 0;
        int next = 0;
        float width = 0;
        for (int i = 0, point; i < paragraph.length(); i += Character.charCount(point)) {
            point = paragraph.codePointAt(i);
            width += width(point);
            while (width > available && i > start && point != ' ' && (next > start || at == Break.ANYWHERE || word(paragraph, i) > LONGEST_WORD)) {
                int end = next > start ? next : i;
                lines.add(paragraph.substring(start, end).stripTrailing());
                start = end;
                width = width(paragraph.substring(start, i)) + width(point);
            }
            if (point == ' ' || at != Break.SPACE && isHyphen(paragraph, i)) next = i + Character.charCount(point);
        }
        lines.add(paragraph.substring(start).stripTrailing());
        return lines;
    }

    /** Length of the word around a place. */
    private static int word(String text, int at) {
        int end = text.indexOf(' ', at);
        return (end < 0 ? text.length() : end) - text.lastIndexOf(' ', at) - 1;
    }

    /** Between two letters or digits, so that a sign before a number stays with it. */
    private static boolean isHyphen(String text, int at) {
        return (text.charAt(at) == '-' || text.charAt(at) == '\u2010') && at > 0 && at + 1 < text.length()
                && Character.isLetterOrDigit(text.codePointBefore(at)) && Character.isLetterOrDigit(text.codePointAt(at + 1));
    }
}
