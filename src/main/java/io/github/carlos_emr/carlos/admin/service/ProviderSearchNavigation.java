/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.admin.service;

import java.util.ArrayList;
import java.util.List;

/** Tracks the database offsets used to render the provider pages visited by this search. */
public record ProviderSearchNavigation(int previousOffset, String previousHistory, String nextHistory) {

    public static ProviderSearchNavigation at(int offset, int limit, String history) {
        List<Integer> previousStarts = readStarts(offset, history);
        if (previousStarts.isEmpty()) {
            return new ProviderSearchNavigation(offset - limit, "", Integer.toString(offset));
        }
        int previous = previousStarts.getLast();
        String previousHistory = joinOffsets(previousStarts.subList(0, previousStarts.size() - 1));
        previousStarts.add(offset);
        return new ProviderSearchNavigation(previous, previousHistory, joinOffsets(previousStarts));
    }

    private static List<Integer> readStarts(int offset, String history) {
        List<Integer> starts = new ArrayList<>();
        if (history == null || history.isBlank() || history.length() > 2048) {
            return starts;
        }
        int last = -1;
        try {
            for (String field : history.split(",", -1)) {
                int start = Integer.parseInt(field);
                if (start <= last || start >= offset) {
                    return List.of();
                }
                starts.add(start);
                last = start;
            }
        } catch (NumberFormatException _) {
            return List.of();
        }
        return starts;
    }

    private static String joinOffsets(List<Integer> offsets) {
        return String.join(",", offsets.stream().map(String::valueOf).toList());
    }
}
