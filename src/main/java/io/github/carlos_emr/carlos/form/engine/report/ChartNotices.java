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

import io.github.carlos_emr.carlos.form.engine.report.FootLines.Area;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Sentences about points that the charts of one sheet do not have. They stand only where nothing is printed: nobody can read a
 * chart whose axis has other words over its numbers. What finds no place goes to the added page, and a sign leads there.
 */
final class ChartNotices {
    private static final float SIZE = 7;
    /** In a box, which can be far from the chart and has to be seen. */
    private static final float STRONG = 8;
    static final float SMALLEST = 6;
    private static final float SHRINK = 0.25f;
    private static final float LEADING = 1.15f;
    /** How far above a chart a sentence can stand and still belong to it. */
    private static final float REACH = 28;
    /** Distance to what is printed above and below. */
    private static final float CLEAR = 1;
    /** Distance to what is printed on the same line, so that nobody reads both as one text. */
    private static final float ASIDE = 12;
    private static final float STEP = 0.5f;
    /** Distance of a sign, and of a sentence whose place no package has named, from the edge of the paper. */
    private static final float EDGE = 12;
    private static final float GRID = 3;
    private static final float UNLIMITED = 10_000;

    /** @param box whether the package has named this place, which is filled from above. The place above a chart is filled from below. */
    private record Room(Area area, float smallest, boolean box) { }

    /** @param points how far a point on an axis stands out of the chart */
    private record Chart(Area axes, float points, Room box) {
        boolean isOver(float left, float bottom, float right, float top) {
            return axes.left() - points < right && axes.right() + points > left && axes.bottom() - points < top && axes.top() + points > bottom;
        }
    }

    /**
     * @param chart the first one that lacks the points
     * @param titles of all of them
     */
    private record Sentence(Area chart, Set<String> titles) { }

    /** Text with its upper left corner. */
    record Placed(FittedText text, ReportFont font, float x, float y) { }

    private final ReportValues values;
    private final Continuation continuation;
    private final float width;
    private final float height;
    private final Predicate<Area> free;
    private final Predicate<Area> unused;
    private final Consumer<Placed> printer;
    private final Set<Chart> charts = new LinkedHashSet<>();
    private final Map<Chart, Map<String, Sentence>> said = new LinkedHashMap<>();

    /**
     * @param free whether nothing is printed on a part of the page
     * @param unused whether at most the art prints there
     * @param printer prints a text, whose place is not free from then on
     */
    ChartNotices(ReportValues values, Continuation continuation, float width, float height, Predicate<Area> free, Predicate<Area> unused, Consumer<Placed> printer) {
        this.values = values;
        this.continuation = continuation;
        this.width = width;
        this.height = height;
        this.free = free;
        this.unused = unused;
        this.printer = printer;
    }

    /**
     * @param axes place of the chart
     * @param points how far a point on an axis stands out of it
     * @param box place that the package names for the sentences, null without one
     * @param words what the chart has to say, often nothing
     */
    void add(Area axes, float points, Area box, float smallest, String title, List<String> words) {
        var chart = new Chart(axes, points, box == null ? null : new Room(box, smallest, true));
        charts.add(chart);
        words.forEach(text -> said.computeIfAbsent(chart, _ -> new LinkedHashMap<>()).computeIfAbsent(text, _ -> new Sentence(axes, new LinkedHashSet<>())).titles().add(title));
    }

    /** To be called when everything else is on the sheet, because only then it is known which places are free. */
    void print() {
        var rooms = new LinkedHashMap<Room, Map<String, Sentence>>();
        said.forEach((chart, sentences) -> {
            var there = rooms.computeIfAbsent(room(chart), _ -> new LinkedHashMap<>());
            sentences.forEach((words, sentence) -> there.computeIfAbsent(words, _ -> new Sentence(sentence.chart(), new LinkedHashSet<>())).titles().addAll(sentence.titles()));
        });
        rooms.forEach((room, sentences) -> sentences.forEach((words, sentence) -> print(room, words, sentence)));
    }

    /** Where one chart begins inside another, as weight does below length, the outer one speaks for both. */
    private Room room(Chart chart) {
        if (chart.box() != null) return chart.box();
        Area inner = chart.axes();
        Chart outer = chart;
        for (Chart other : charts) {
            Area area = other.axes();
            if (area.top() > outer.axes().top() && area.bottom() < inner.top() && area.left() <= inner.left() && area.right() > inner.left()) outer = other;
        }
        Area axes = outer.axes();
        if (outer.box() != null) return outer.box();
        // A chart can reach up to the edge of the paper. Nobody would see a sentence beyond it.
        return new Room(new Area(Math.max(axes.left(), EDGE), axes.top() + outer.points(), Math.min(axes.right(), width - EDGE), Math.min(axes.top() + REACH, height - EDGE)), SMALLEST, false);
    }

    private void print(Room room, String words, Sentence sentence) {
        ReportFont font = room.box() ? ReportFont.bold(STRONG) : ReportFont.plain(SIZE);
        Placed place = place(room, words, font);
        if (place == null) {
            String reference = continuation.keep(String.join(" / ", sentence.titles()), words);
            place = place(room, values.word("see", reference), font);
            if (place == null) place = place(room, values.word("seeShort", reference), font);
            if (place == null) place = nearest(sentence.chart(), values.word("seeShort", reference));
        }
        printer.accept(place);
    }

    /** The largest size at which the words have a free place in this room, or null. */
    private Placed place(Room room, String words, ReportFont wanted) {
        Area area = room.area();
        float high = area.top() - area.bottom();
        for (float size = wanted.size; size >= room.smallest(); size -= SHRINK) {
            ReportFont font = wanted.sized(size);
            FittedText text = FittedText.of(words, font, size, size * LEADING, area.right() - area.left(), high, true);
            if (!text.fits()) continue;
            for (float along = 0; along <= high - text.height(); along += STEP) {
                float y = room.box() ? area.top() - along : area.bottom() + text.height() + along;
                if (isFree(area.left(), y, text, around -> isBeside(around) && free.test(around))) return new Placed(text, font, area.left(), y);
            }
        }
        return null;
    }

    /**
     * Next to the upper left corner of the chart, or as near to it as anything is free. On a sheet without a free place the sign stands
     * over the art, and over the chart when that covers the sheet: better than a curve that seems to be complete.
     */
    private Placed nearest(Area chart, String sign) {
        ReportFont font = ReportFont.plain(SIZE);
        FittedText text = FittedText.of(sign, font, SIZE, SIZE, UNLIMITED, UNLIMITED, false);
        return Stream.<Predicate<Area>>of(area -> isBeside(area) && free.test(area), area -> isBeside(area) && unused.test(area), unused)
                .map(allowed -> nearest(chart, text, font, allowed)).filter(Objects::nonNull).findFirst().orElseGet(() -> new Placed(text, font, chart.left(), chart.top()));
    }

    private Placed nearest(Area chart, FittedText text, ReportFont font, Predicate<Area> allowed) {
        Placed found = null;
        double least = Double.MAX_VALUE;
        for (float y = height - EDGE; y - text.height() >= EDGE; y -= GRID) {
            for (float x = EDGE; x + text.width() <= width - EDGE; x += GRID) {
                double distance = Math.hypot(beyond(chart.left(), x, x + text.width()), beyond(chart.top(), y - text.height(), y));
                if (distance >= least || !isFree(x, y, text, allowed)) continue;
                least = distance;
                found = new Placed(text, font, x, y);
            }
        }
        return found;
    }

    private static float beyond(float point, float from, float to) {
        return Math.max(0, Math.max(from - point, point - to));
    }

    private static boolean isFree(float x, float y, FittedText text, Predicate<Area> allowed) {
        return allowed.test(new Area(x - ASIDE, y - text.height() - CLEAR, x + text.width() + ASIDE, y + CLEAR));
    }

    /** Whether a text with this space around it stands on none of the charts. */
    private boolean isBeside(Area around) {
        return charts.stream().noneMatch(chart -> chart.isOver(around.left() + ASIDE, around.bottom() + CLEAR, around.right() - ASIDE, around.top() - CLEAR));
    }
}
