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
package io.github.carlos_emr.carlos.form.engine.report;

import java.util.List;

/** Text laid out for a box: the largest size between the wanted and the smallest one at which all of it fits. */
record FittedText(List<String> lines, float size, float leading, float width, float height, boolean fits) {
    private static final float STEP = 0.25f;
    private static final float ROUNDING = 0.01f;

    /**
     * @param leading distance between lines at the wanted size; it shrinks with the text
     * @param width greatest width of a line
     * @param height greatest height of all lines, from the ascent of the first to the descent of the last
     */
    static FittedText of(String text, ReportFont font, float smallest, float leading, float width, float height, boolean wrap) {
        for (float size = font.size; ; size = Math.max(size - STEP, smallest)) {
            float available = width / size + ROUNDING / size;
            List<String> lines = wrap ? text.lines().flatMap(line -> font.wrap(line, available).stream()).toList() : List.of(text);
            float widest = (float) lines.stream().mapToDouble(font::width).max().orElse(0) * size;
            float between = leading * size / font.size;
            float total = font.ascent(size) + font.descent(size) + between * (lines.size() - 1);
            boolean fits = widest <= width + ROUNDING && total <= height + ROUNDING;
            if (fits || size <= smallest) return new FittedText(lines, size, between, widest, total, fits);
        }
    }
}
