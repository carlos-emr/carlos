/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.interceptor.TransactionAttribute;

/**
 * Follows the page controllers to every write that they cause and says which of them no service covers with a
 * transaction. Only a Spring bean that is neither a controller nor a DAO can cover a write; what a helper made with
 * {@code new} or a static method stores counts for whoever calls it.
 *
 * @since 2026-12-31
 */
final class WriteBoundaries {

    private static final Pattern DAO = Pattern.compile(".*/dao/.*|.*(Dao|DAO|Repository)(Impl)?");

    private final StoredWrites writes;
    private final Predicate<String> isBean;
    private final Set<String> controllers;
    private final List<StoredWrites.Node> starts;
    /** What stores something that no service has covered with a transaction by then. */
    private final Set<StoredWrites.Node> uncovered = new HashSet<>();
    /** What controllers reach before a transaction has begun. */
    private final Set<StoredWrites.Node> outside = new HashSet<>();

    WriteBoundaries(CompiledClasses classes, Predicate<String> isBean, Collection<String> controllers) {
        this.isBean = isBean;
        this.controllers = Set.copyOf(controllers);
        writes = new StoredWrites(classes, isBean);
        starts = controllers.stream().flatMap(controller -> writes.methodsOf(controller).stream()).toList();
        writes.measure();
        findUncovered();
        findOutside();
    }

    /**
     * The writes that no service covers, each at the controller or the bean where the transaction is missing and with the call
     * that leads to it: {@code tickler.pageUtil.AddTicklerController.save TicklerDao.persist}.
     */
    Set<String> withoutTransaction() {
        Set<String> found = new TreeSet<>();
        eachUncovered((node, method) -> node.calls.stream().filter(call -> call.stores() || call.targets().stream()
                        .anyMatch(target -> isUncovered(target) && !target.lambda() && !isAnswerable(target.node())))
                .forEach(call -> found.add(describe(method) + " " + call.called())));
        return found;
    }

    /** The methods of services that store more than once on one way through their code, and not in one transaction. */
    Set<String> inSeveralTransactions() {
        Set<String> found = new TreeSet<>();
        for (StoredWrites.Node node : outside) {
            for (StoredWrites.Call call : node.calls) {
                call.targets().stream().filter(target -> !target.inTransaction() && !target.plain() && isService(target.node().self))
                        .filter(target -> steps(target.node(), new HashSet<>()) >= StoredWrites.MANY)
                        .forEach(target -> found.add(describe(target.node())));
            }
        }
        return found;
    }

    /**
     * The calls of a method that writes and declares a transaction which does not begin, since the object is {@code this}
     * or made with {@code new} and so not the one that Spring has put its proxy around.
     */
    Set<String> pastTheProxy() {
        Set<String> found = new TreeSet<>();
        for (StoredWrites.Node node : writes.all()) {
            boolean begun = !outside.contains(node);
            for (StoredWrites.Call call : node.calls) {
                for (StoredWrites.Target target : call.targets()) {
                    if (target.plain() && !target.lambda() && target.node().writes && isAnswerable(target.node()) && isMissed(node, target.node(), begun)) {
                        found.add(describe(node) + " " + call.called());
                    }
                }
            }
        }
        return found;
    }

    /** A second transaction inside the first one is only missed if it was meant to be separate. */
    private boolean isMissed(StoredWrites.Node caller, StoredWrites.Node called, boolean begun) {
        int wanted = writes.transaction(called).map(TransactionAttribute::getPropagationBehavior).orElse(Propagation.NEVER.value());
        if (begun) {
            return wanted == Propagation.REQUIRES_NEW.value()
                    && writes.transaction(caller).filter(own -> own.getPropagationBehavior() == wanted).isEmpty();
        }
        return wanted != Propagation.NEVER.value();
    }

    StoredWrites writes() {
        return writes;
    }

    /** Whether a call leads to a write that is not covered. */
    boolean isUncovered(StoredWrites.Target target) {
        return !isCovered(target) && uncovered.contains(target.node());
    }

    /** Whether a missing transaction is the matter of this class. If not, it is the matter of the one that calls it. */
    boolean isAnswerable(StoredWrites.Node node) {
        return around(node.self).anyMatch(controllers::contains) || isService(node.self);
    }

    /** Calls back for everything answerable that controllers reach and that does not cover its writes, with the method that it stands in. */
    private void eachUncovered(BiConsumer<StoredWrites.Node, StoredWrites.Node> found) {
        record Step(StoredWrites.Node node, StoredWrites.Node method) {
        }
        Deque<Step> open = new ArrayDeque<>();
        starts.stream().filter(uncovered::contains).forEach(start -> open.add(new Step(start, start)));
        Set<Step> seen = new HashSet<>();
        while (!open.isEmpty()) {
            Step step = open.poll();
            if (seen.add(step)) {
                if (isAnswerable(step.node())) {
                    found.accept(step.node(), step.method());
                }
                targets(step.node()).filter(target -> isUncovered(target) && !isDao(target.node().self))
                        .forEach(target -> open.add(new Step(target.node(), target.lambda() ? step.method() : target.node())));
            }
        }
    }

    /** Like {@link StoredWrites.Node#commits}, but what another service does is one step: it has a line of its own. */
    private int steps(StoredWrites.Node node, Set<StoredWrites.Node> open) {
        if (node.commits < StoredWrites.MANY || !open.add(node)) {
            return node.commits;
        }
        int steps = StoredWrites.longest(node, call -> {
            int most = call.stores() ? 1 : 0;
            for (StoredWrites.Target target : call.targets()) {
                boolean one = target.inTransaction() || !target.plain() && isService(target.node().self);
                most = Math.max(most, one ? target.node().writes ? 1 : 0 : steps(target.node(), open));
            }
            return call.repeated() && most > 0 ? StoredWrites.MANY : most;
        });
        open.remove(node);
        return steps;
    }

    private void findUncovered() {
        Deque<StoredWrites.Node> open = new ArrayDeque<>(writes.all().stream().filter(node -> node.calls.stream().anyMatch(StoredWrites.Call::stores)).toList());
        while (!open.isEmpty()) {
            StoredWrites.Node node = open.poll();
            if (uncovered.add(node)) {
                node.callers.stream().filter(caller -> targets(caller).anyMatch(target -> target.node() == node && !isCovered(target))).forEach(open::add);
            }
        }
    }

    private void findOutside() {
        Deque<StoredWrites.Node> open = new ArrayDeque<>(starts);
        while (!open.isEmpty()) {
            StoredWrites.Node node = open.poll();
            if (outside.add(node)) {
                targets(node).filter(target -> !target.inTransaction() && target.node().writes).forEach(target -> open.add(target.node()));
            }
        }
    }

    private static Stream<StoredWrites.Target> targets(StoredWrites.Node node) {
        return node.calls.stream().flatMap(call -> call.targets().stream());
    }

    private boolean isCovered(StoredWrites.Target target) {
        return target.inTransaction() && isService(target.node().self);
    }

    private boolean isService(String type) {
        return around(type).anyMatch(isBean) && around(type).noneMatch(controllers::contains) && !isDao(type);
    }

    private static boolean isDao(String type) {
        return around(type).anyMatch(one -> DAO.matcher(one).matches());
    }

    /** A class with those that it stands in: a {@code TransactionCallback} without a name belongs to the service around it. */
    private static Stream<String> around(String type) {
        return Stream.iterate(type, one -> one != null, one -> one.contains("$") ? one.substring(0, one.lastIndexOf('$')) : null);
    }

    private static String describe(StoredWrites.Node node) {
        return node.code.owner().name.replaceFirst("^io/github/carlos_emr/carlos/", "").replace('/', '.') + "." + node.name();
    }
}
