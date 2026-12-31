/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.interceptor.TransactionAttribute;

/**
 * Follows the application from its entry points for as long as no transaction is open, and finds the calls of a method
 * that demands one with {@code Propagation.MANDATORY}. Spring refuses such a call with an exception.
 *
 * @since 2026-12-31
 */
final class TransactionDemands {

    private static final Propagation[] BEGINS = {Propagation.REQUIRED, Propagation.REQUIRES_NEW, Propagation.NESTED};
    private static final Propagation[] LEAVES = {Propagation.NOT_SUPPORTED, Propagation.NEVER};

    private final List<Step> starts = new ArrayList<>();

    /** A call with the one that led to it. An entry point is reached without a call. */
    private record Step(Step before, StoredWrites.Node from, StoredWrites.Call call, StoredWrites.Target target) {
    }

    /** @param entries the methods that something outside the application calls */
    TransactionDemands(StoredWrites calls, Collection<StoredWrites.Node> entries) {
        entries.forEach(entry -> starts.add(new Step(null, null, null, new StoredWrites.Target(entry, false, false, false, false))));
        // What leaves the transaction of its caller runs without one, whoever that is.
        for (StoredWrites.Node node : calls.all()) {
            for (StoredWrites.Call call : node.calls) {
                call.targets().stream().filter(target -> target.elsewhere() || asksFor(target.asked(), LEAVES))
                        .forEach(target -> starts.add(new Step(null, node, call, target)));
            }
        }
    }

    /**
     * The calls that Spring refuses, each with the shortest way to it.
     *
     * @param holding calls that are not followed, for example {@code tickler.pageUtil.AddTicklerController.save TicklerManager.addTickler}
     */
    Collection<String> unmet(Collection<String> holding) {
        Map<String, String> unmet = new LinkedHashMap<>();
        Set<StoredWrites.Node> seen = new HashSet<>();
        Deque<Step> open = new ArrayDeque<>(starts);
        while (!open.isEmpty()) {
            Step step = open.poll();
            StoredWrites.Node node = step.target().node();
            if (seen.contains(node) || step.target().wrapped() || asksFor(step.target().asked(), BEGINS) || holding.contains(line(step))) {
                continue;
            }
            if (asksFor(node.declared, Propagation.MANDATORY)) {
                unmet.putIfAbsent(line(step), way(step));
            } else {
                seen.add(node);
                node.calls.forEach(call -> call.targets().forEach(target -> open.add(new Step(step, node, call, target))));
            }
        }
        return unmet.values();
    }

    private static boolean asksFor(Optional<TransactionAttribute> asked, Propagation... wanted) {
        return asked.filter(one -> Arrays.stream(wanted).anyMatch(propagation -> propagation.value() == one.getPropagationBehavior())).isPresent();
    }

    /** One call per line, from the entry point to the method that demands the transaction. */
    private static String way(Step last) {
        StringBuilder way = new StringBuilder("\n" + place(last.target().node()) + " demands a transaction");
        for (Step step = last; step != null && step.call() != null; step = step.before()) {
            boolean missed = step.target().plain() && asksFor(step.target().node().declared, BEGINS);
            way.insert(0, "\n" + line(step) + ", line " + step.call().line() + (missed ? ", past the proxy that would begin one" : ""));
        }
        return way.toString();
    }

    private static String line(Step step) {
        return step.call() == null ? place(step.target().node()) : place(step.from()) + " " + step.call().called();
    }

    /** The method, for a lambda the one that it stands in. */
    private static String place(StoredWrites.Node node) {
        return WriteBoundaries.describe(node).replaceFirst("lambda\\$(.+)\\$\\d+$", "$1");
    }
}
