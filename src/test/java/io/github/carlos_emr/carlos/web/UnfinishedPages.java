/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.stream.Stream;

/**
 * The files that do not keep to the rules of the pages yet, with a count for each kind of exception. The list falls
 * file by file until it is empty.
 *
 * @param counts the counts of each file, in the order of {@link #COLUMNS}
 */
record UnfinishedPages(SortedMap<String, int[]> counts) {

    static final List<String> COLUMNS =
            List.of("java", "access", "inline", "handlers", "addresses", "eval", "unpinned", "policy");
    static final String HEADER = String.join("\t", COLUMNS) + "\tfile";

    static UnfinishedPages of(List<String> lines) {
        SortedMap<String, int[]> counts = new TreeMap<>();
        for (String line : lines) {
            if (!line.equals(HEADER)) {
                String[] cells = line.split("\t");
                counts.put(cells[COLUMNS.size()], Stream.of(cells).limit(COLUMNS.size()).mapToInt(Integer::parseInt).toArray());
            }
        }
        return new UnfinishedPages(counts);
    }

    /** Nothing at all, not even the heading, when every page is finished. */
    List<String> lines() {
        List<String> lines = new ArrayList<>();
        counts.forEach((file, numbers) ->
                lines.add(String.join("\t", Arrays.stream(numbers).mapToObj(String::valueOf).toList()) + "\t" + file));
        if (!lines.isEmpty()) {
            lines.addFirst(HEADER);
        }
        return lines;
    }

    /**
     * Each count that is higher than on this list. A file that is not listed has no count to begin with. But when a
     * script block has become a file, or a file has another name, the exceptions in it are no new ones: a new file takes
     * over what another one has lost in the same change.
     *
     * @param now      the counts of today
     * @param gaveAway whether the first file, which is listed, can have given something to the second one, which is new:
     *                 it does not exist any more, or it names the new file
     */
    List<String> risen(UnfinishedPages now, BiPredicate<String, String> gaveAway) {
        Map<String, int[]> lost = new TreeMap<>();
        counts.forEach((file, before) -> {
            int[] after = now.counts.getOrDefault(file, new int[COLUMNS.size()]);
            int[] difference = new int[COLUMNS.size()];
            Arrays.setAll(difference, column -> Math.max(0, before[column] - after[column]));
            lost.put(file, difference);
        });
        List<String> risen = new ArrayList<>();
        now.counts.forEach((file, after) -> {
            int[] allowed = counts.getOrDefault(file, new int[COLUMNS.size()]).clone();
            if (!counts.containsKey(file)) {
                lost.forEach((other, numbers) -> {
                    if (gaveAway.test(other, file)) {
                        for (int column = 0; column < allowed.length; column++) {
                            int taken = Math.min(numbers[column], after[column] - allowed[column]);
                            allowed[column] += taken;
                            numbers[column] -= taken;
                        }
                    }
                });
            }
            for (int column = 0; column < allowed.length; column++) {
                if (after[column] > allowed[column]) {
                    risen.add(file + ": " + COLUMNS.get(column) + " " + allowed[column] + " -> " + after[column]);
                }
            }
        });
        return risen;
    }
}
