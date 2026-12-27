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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.openpdf.text.Element;

/**
 * Finds room for what stands at the foot of every page: the confidentiality statement of the site and the line with the number
 * of the page. Both stay in the margin below the form, smaller if they have to, and never over anything that is printed. What
 * the reader has to know of the whole paper, such as that its answers are not saved, stands in this line and in the upper margin.
 */
final class FootLines {
    private static final float LARGEST = 6.5f;
    private static final float SMALLEST = 4.5f;
    /** In the upper margin, where a person looks first. */
    static final float LARGEST_HEAD = 11;
    private static final float SMALLEST_HEAD = 6.5f;
    static final String SEPARATOR = " \u00b7 ";
    private static final float STEP = 0.5f;
    /** Set solid, so that a long statement also finds room under a form that leaves 6 mm. */
    private static final float LEADING = 1;
    /** Free paper at the left and right edge. */
    private static final float SIDE = 18;
    /** Many printers leave this much of an edge white, and others less. So the lines get smaller before they come nearer to it. */
    private static final float PRINTABLE = 12;
    private static final float LOWEST = 2;
    private static final List<Float> EDGES = List.of(PRINTABLE, 8f, 5f, LOWEST);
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

    /**
     * @param areas where the blocks stand
     * @param complete false when the page has no room for one of the two
     */
    record Result(List<Block> blocks, List<Area> areas, boolean complete) { }

    private final PageInk ink;
    private final List<Area> taken;
    private final float width;
    private final Point wanted;
    private final String strong;
    private final ReportFont bold = ReportFont.bold(LARGEST);
    private final ReportFont font = ReportFont.plain(LARGEST);
    private float lowest;

    /**
     * @param wanted place of the page line that the package names, null without one
     * @param strong words that are printed bold, empty without any
     */
    FootLines(PageInk ink, List<Area> taken, float width, Point wanted, String strong) {
        this.ink = ink;
        this.taken = new ArrayList<>(taken);
        this.width = width;
        this.wanted = wanted;
        this.strong = strong;
    }

    /**
     * Bold words in the upper margin, or null when it has no room for them.
     *
     * @param ink of the upper edge
     * @param taken areas of the page
     */
    static Block head(PageInk ink, List<Area> taken, float width, float height, String words) {
        // The upper margin is the lower one of a page that stands on its head.
        List<Area> turned = taken.stream().map(area -> new Area(area.left(), height - area.top(), area.right(), height - area.bottom())).toList();
        var lines = new FootLines(ink, turned, width, null, words);
        Block block = largest(lines, LARGEST_HEAD, SMALLEST_HEAD, size -> lines.block(List.of(words), size));
        return block == null ? null : lines.upright(block, height);
    }

    /** At the very edge of the paper, whatever is printed there. Only for words without which the paper would be taken for another one. */
    static Block edge(float width, float height, String words) {
        return new Block(List.of(words), SMALLEST_HEAD, new Point(width / 2, height - LOWEST - ReportFont.bold(SMALLEST_HEAD).capital(SMALLEST_HEAD), Element.ALIGN_CENTER));
    }

    private Block upright(Block block, float height) {
        float bottom = block.first().y() - font.descent(block.size());
        return new Block(block.lines(), block.size(), new Point(block.first().x(), height - bottom - font.capital(block.size()), block.first().align()));
    }

    /** The number is more important than the statement, which then stands on the pages that have room for it. */
    Result place(String statement, String page) {
        List<Block> found = statement.isEmpty() ? null : largest(this, LARGEST, SMALLEST, size -> both(statement, page, size));
        if (found != null) return result(found, true);
        Block number = largest(this, LARGEST, SMALLEST, size -> number(page, size));
        return result(number == null ? List.of() : List.of(number), number != null && statement.isEmpty());
    }

    private Result result(List<Block> blocks, boolean complete) {
        return new Result(blocks, blocks.stream().map(this::area).toList(), complete);
    }

    private static <T> T largest(FootLines page, float from, float to, Function<Float, T> lines) {
        for (float edge : EDGES) {
            page.lowest = edge;
            for (float size = from; size >= to; size -= STEP) {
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
        if (width(lines.getLast() + SEPARATOR + page) <= room) together.set(lines.size() - 1, lines.getLast() + SEPARATOR + page);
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

    private float width(String line) {
        return font.width(line) + (strong.isEmpty() || !line.contains(strong) ? 0 : bold.width(strong) - font.width(strong));
    }

    private float height(int lines, float size) {
        return font.capital(size) + font.descent(size) + (lines - 1) * size * LEADING;
    }

    private Area area(Block block) {
        float wide = (float) block.lines().stream().mapToDouble(this::width).max().orElse(0) * block.size();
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
