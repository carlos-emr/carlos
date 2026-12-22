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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.openpdf.text.Element;

/**
 * Finds room for what stands at the foot of every page: the confidentiality statement of the site and the line with the number
 * of the page. Both stay in the margin below the form, smaller if they have to, and never over anything that is printed.
 */
final class FootLines {
    private static final float LARGEST = 6.5f;
    private static final float SMALLEST = 4.5f;
    static final String SEPARATOR = " \u00b7 ";
    private static final float STEP = 0.5f;
    /** Set solid, so that a long statement also finds room under a form that leaves 6 mm. */
    private static final float LEADING = 1;
    /** Free paper at the left and right edge. */
    private static final float SIDE = 18;
    /** Many printers leave this much of the lower edge white, so the lines get smaller before they stand below it. */
    private static final float PRINTABLE = 12;
    private static final float LOWEST = 2;
    private static final float CLEAR = 1;
    /** Distance to what stands on the same line, so that nobody reads both as one text. */
    private static final float ASIDE = 12;

    /** A point of alignment on a baseline. */
    record Point(float x, float y, int align) { }

    /** Lines under each other. @param first place of the first line */
    record Block(List<String> lines, float size, Point first) {
        float y(int line) {
            return first.y() - line * size * LEADING;
        }
    }

    /** Part of the page that is taken, in points from the lower left corner. */
    record Area(float left, float bottom, float right, float top) { }

    /** @param complete false when the page has no room for one of the two */
    record Result(List<Block> blocks, boolean complete) { }

    private final PageInk ink;
    private final List<Area> taken;
    private final float width;
    private final Point wanted;
    private final ReportFont font = ReportFont.plain(LARGEST);
    private float lowest;

    /** @param wanted place of the page line that the package names, null without one */
    FootLines(PageInk ink, List<Area> taken, float width, Point wanted) {
        this.ink = ink;
        this.taken = new ArrayList<>(taken);
        this.width = width;
        this.wanted = wanted;
    }

    /** The number is more important than the statement, which then stands on the pages that have room for it. */
    Result place(String statement, String page) {
        List<Block> found = statement.isEmpty() ? null : largest(size -> both(statement, page, size));
        if (found != null) return new Result(found, true);
        Block number = largest(size -> number(page, size));
        return new Result(number == null ? List.of() : List.of(number), number != null && statement.isEmpty());
    }

    private <T> T largest(Function<Float, T> lines) {
        for (float edge : new float[] {PRINTABLE, LOWEST}) {
            lowest = edge;
            for (float size = LARGEST; size >= SMALLEST; size -= STEP) {
                T found = lines.apply(size);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Together, or each where it finds room. */
    private List<Block> both(String statement, String page, float size) {
        float room = (width - 2 * SIDE) / size;
        List<String> lines = font.wrap(statement, room);
        var together = new ArrayList<>(lines);
        if (font.width(lines.getLast() + SEPARATOR + page) <= room) together.set(lines.size() - 1, lines.getLast() + SEPARATOR + page);
        else together.add(page);
        Block one = together.size() == 1 ? number(together.getFirst(), size) : block(together, size);
        if (one != null) return List.of(one);
        Block number = number(page, size);
        if (number == null) return null;
        Area area = area(number);
        taken.add(area);
        Block words = block(lines, size);
        taken.remove(area);
        return words == null ? null : List.of(words, number);
    }

    /** The place that the package names may be a gap of the form. */
    private Block number(String line, float size) {
        if (wanted != null) {
            var block = new Block(List.of(line), size, wanted);
            if (isFree(area(block), false)) return block;
        }
        return block(List.of(line), size);
    }

    private Block block(List<String> lines, float size) {
        float highest = PageInk.STRIP - height(lines.size(), size);
        for (int align : new int[] {Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_RIGHT}) {
            float x = align == Element.ALIGN_CENTER ? width / 2 : align == Element.ALIGN_LEFT ? SIDE : width - SIDE;
            for (float bottom = PRINTABLE; bottom <= highest; bottom += STEP) {
                Block block = at(lines, size, x, bottom, align);
                if (isFree(area(block), true)) return block;
            }
            for (float bottom = Math.min(PRINTABLE - STEP, highest); bottom >= lowest; bottom -= STEP) {
                Block block = at(lines, size, x, bottom, align);
                if (isFree(area(block), true)) return block;
            }
        }
        return null;
    }

    private Block at(List<String> lines, float size, float x, float bottom, int align) {
        return new Block(lines, size, new Point(x, bottom + font.descent(size) + (lines.size() - 1) * size * LEADING, align));
    }

    private float height(int lines, float size) {
        return font.capital(size) + font.descent(size) + (lines - 1) * size * LEADING;
    }

    private Area area(Block block) {
        float wide = (float) block.lines().stream().mapToDouble(font::width).max().orElse(0) * block.size();
        float x = block.first().x();
        float left = switch (block.first().align()) {
            case Element.ALIGN_LEFT -> x;
            case Element.ALIGN_RIGHT -> x - wide;
            default -> x - wide / 2;
        };
        float top = block.first().y() + font.capital(block.size());
        return new Area(left, top - height(block.lines().size(), block.size()), left + wide, top);
    }

    /** @param margin whether the paper below the text has to be free as well: a gap between two lines of the form is not its margin */
    private boolean isFree(Area area, boolean margin) {
        float aside = margin ? ASIDE : 2 * CLEAR;
        float left = area.left() - aside;
        float right = area.right() + aside;
        float bottom = margin ? 0 : area.bottom() - CLEAR;
        float top = area.top() + CLEAR;
        return area.left() >= 0 && area.right() <= width && ink.isFree(left, bottom, right, top)
                && taken.stream().noneMatch(other -> other.left() < right && other.right() > left && other.bottom() < top && other.top() > bottom);
    }
}
