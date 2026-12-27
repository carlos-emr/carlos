/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.parser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Puts the test requests of a report, and the results of a request, in the order the laboratory
 * wants them read ({@code ZBR-11} and {@code ZBX-2}, or the FHIR sort key extension).
 */
public final class OlisLaboratoryOrder {

    private OlisLaboratoryOrder() {
        // Utility class
    }

    /**
     * Sorts items by their sort keys, compared as strings as the OLIS specification asks. Items with
     * equal keys stay in message order, and an item without a key keeps its place in the message.
     * Keys can only be compared among the requests of one order, or among the results of one request.
     *
     * @param <T>      type of the items
     * @param items    List items in message order
     * @param sortKeys List sort key of each item, blank when the laboratory gave none
     * @return List the items in the laboratory's order
     */
    public static <T> List<T> arrange(List<T> items, List<String> sortKeys) {
        List<Integer> places = IntStream.range(0, items.size())
                .filter(i -> !sortKeys.get(i).isBlank()).boxed().toList();
        List<Integer> sorted = places.stream()
                .sorted(Comparator.comparing((Integer i) -> sortKeys.get(i).trim())).toList();
        List<T> arranged = new ArrayList<>(items);
        for (int n = 0; n < places.size(); n++) {
            arranged.set(places.get(n), items.get(sorted.get(n)));
        }
        return arranged;
    }
}
