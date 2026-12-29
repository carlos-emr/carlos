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

import io.github.carlos_emr.carlos.form.engine.report.ReportFont.Break;
import java.util.List;

/** Text laid out for a box: the largest size between the wanted and the smallest one at which all of it fits. */
record FittedText(List<String> lines, float size, float leading, float width, float height, boolean fits) {
    private static final float STEP = 0.25f;
    private static final float ROUNDING = 0.01f;

    /**
     * Wrapped text gets smaller before a word is broken, because half of a value in a narrow column reads as another value. It breaks after a
     * hyphen before it breaks anywhere else. A word that is too long to be a value is broken at the full size.
     *
     * @param leading distance between lines at the wanted size; it shrinks with the text
     * @param width greatest width of a line
     * @param height greatest height of all lines, from the ascent of the first to the descent of the last
     */
    static FittedText of(String text, ReportFont font, float smallest, float leading, float width, float height, boolean wrap) {
        if (!wrap) return of((line, available) -> List.of(line), List.of(text), font, smallest, leading, width, height);
        FittedText fitted = null;
        for (Break at : Break.values()) {
            fitted = of((line, available) -> font.wrap(line, available, at), text.lines().toList(), font, smallest, leading, width, height);
            if (fitted.fits()) break;
        }
        return fitted;
    }

    private static FittedText of(Wrapping wrapping, List<String> text, ReportFont font, float smallest, float leading, float width, float height) {
        float minSize = Math.min(font.size, Float.isFinite(smallest) ? Math.max(STEP, smallest) : font.size);
        float safeLeading = leading > 0 && Float.isFinite(leading) ? leading : font.size * 1.2f;
        if (width <= 0 || height <= 0 || !Float.isFinite(width) || !Float.isFinite(height)) {
            float between = safeLeading * minSize / font.size;
            float widest = (float) text.stream().mapToDouble(font::width).max().orElse(0) * minSize;
            float total = font.ascent(minSize) + font.descent(minSize) + between * Math.max(0, text.size() - 1);
            return new FittedText(text, minSize, between, widest, total, false);
        }
        for (float size = font.size; ; size = Math.max(size - STEP, minSize)) {
            float available = width / size + ROUNDING / size;
            List<String> lines = text.stream().flatMap(line -> wrapping.lines(line, available).stream()).toList();
            float widest = (float) lines.stream().mapToDouble(font::width).max().orElse(0) * size;
            float between = safeLeading * size / font.size;
            float total = font.ascent(size) + font.descent(size) + between * Math.max(0, lines.size() - 1);
            boolean fits = widest <= width + ROUNDING && total <= height + ROUNDING;
            if (fits || size <= minSize) return new FittedText(lines, size, between, widest, total, fits);
        }
    }

    private interface Wrapping {
        List<String> lines(String line, float available);
    }
}
