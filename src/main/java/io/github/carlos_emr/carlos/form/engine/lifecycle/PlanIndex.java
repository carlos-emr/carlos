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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.form.engine.report.ReportRenderer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * What a plan refers to, found once for each plan.
 *
 * @param facts every chart fact that the package mentions or that its reports always print
 * @param browserFacts those that the browser needs
 * @param results names of operations whose output an expression reads, or whose rows a save compares with the answers of a command
 * @param drawn those that a plot shows, also through derived values
 * @param commandTargets questions that a command of the package can change
 * @param sources for each calculated question, everything that can give it another value: the answers, groups and
 *        operation results behind it, through derived values, copies and the calculations that follow by themselves
 * @param loaded operations that are loaded with the record, in the order of the package, each with the operations whose results its
 *        condition and its input read
 * @param deciding those of them behind the condition or the contents of an entry in the chart
 * @param givenByTheForm questions that can have a recorded answer although nobody has seen their page: values of the chart that
 *        every save writes, prefilled answers of a new record, results and copies
 */
record PlanIndex(Set<String> facts, Set<String> browserFacts, Set<String> results, Set<String> drawn, Set<String> commandTargets, Map<String, Set<Reference>> sources,
                 Map<String, Set<String>> loaded, Set<String> deciding, Set<String> givenByTheForm) {
    // Compares plans by identity: the hash of a plan would read the whole package.
    private static final Cache<FormPlan, PlanIndex> KNOWN = Caffeine.newBuilder().weakKeys().build();
    private static final Set<String> CHANGING_STEPS = Set.of("assign", "clear", "calculate", "rows");

    static PlanIndex of(FormPlan plan) {
        return KNOWN.get(plan, PlanIndex::build);
    }

    private static PlanIndex build(FormPlan plan) {
        var browserFacts = new HashSet<String>();
        var targets = new HashSet<String>();
        var scan = (Consumer<JsonNode>) node -> {
            if (node.size() == 1 && node.path("fact").isTextual()) browserFacts.add(node.path("fact").asText());
            if (CHANGING_STEPS.contains(node.path("do").asText())) collectTargets(node, targets);
            // A command with an item argument changes the question that each use names.
            if (node.has("name") && node.path("with").isObject()) node.path("with").forEach(value -> addText(value, targets));
        };
        visit(plan.behaviour().browser(), scan);
        visit(plan.layout(), scan);
        if (plan.reports() != null) {
            visit(plan.reports().plots(), scan);
            plan.reports().reports().values().forEach(report -> visit(report.source(), scan));
        }
        targets.retainAll(plan.questions().keySet());

        var facts = new HashSet<>(browserFacts);
        if (plan.reports() != null) facts.addAll(ReportRenderer.IDENTITY);
        var results = new HashSet<String>();
        for (Expression expression : expressions(plan)) {
            for (Reference reference : expression.references()) {
                if (reference.kind() == Kind.FACT) facts.add(reference.name());
                if (reference.kind() == Kind.RESULT) results.add(reference.name());
            }
        }
        plan.behaviour().lookups().forEach(lookup -> results.add(lookup.operation()));
        var sources = new HashMap<String, Set<Reference>>();
        plan.behaviour().calculations().keySet().forEach(item -> sources(plan, "item:" + item, sources));
        var byItem = new HashMap<String, Set<Reference>>();
        plan.behaviour().calculations().keySet().forEach(item -> byItem.put(item, sources.get("item:" + item)));
        Behaviour behaviour = plan.behaviour();
        var given = new HashSet<>(behaviour.live().keySet());
        given.addAll(behaviour.calculations().keySet());
        behaviour.copies().forEach(copy -> given.add(copy.to()));
        behaviour.prefill().stream().filter(prefill -> "always".equals(prefill.record())).forEach(prefill -> given.add(prefill.item()));
        var loaded = new LinkedHashMap<String, Set<String>>();
        behaviour.operations().values().stream().filter(Behaviour.OperationUse::onOpen).forEach(use -> loaded.put(use.name(), results(behaviour, use.when(), use.input())));
        var plotted = new LinkedHashMap<String, Object>();
        if (plan.reports() != null) plan.reports().expressions().forEach((pointer, expression) -> { if (pointer.startsWith(Reports.PLOTS)) plotted.put(pointer, expression); });
        var deciding = new HashSet<String>();
        behaviour.effects().forEach(effect -> results(behaviour, effect.when(), effect.input()).forEach(name -> addWithSources(name, loaded, deciding)));
        return new PlanIndex(Set.copyOf(facts), Set.copyOf(browserFacts), Set.copyOf(results), results(behaviour, null, plotted), Set.copyOf(targets), Collections.unmodifiableMap(byItem),
                Collections.unmodifiableMap(loaded), Set.copyOf(deciding), Set.copyOf(given));
    }

    private static void addWithSources(String name, Map<String, Set<String>> loaded, Set<String> found) {
        if (loaded.containsKey(name) && found.add(name)) loaded.get(name).forEach(behind -> addWithSources(behind, loaded, found));
    }

    /** Operations whose results a condition and an input read, also through derived values. */
    private static Set<String> results(Behaviour behaviour, Expression when, Map<String, Object> input) {
        var expressions = new ArrayList<Expression>();
        if (when != null) expressions.add(when);
        nested(input, expressions);
        var found = new LinkedHashSet<String>();
        // The compiler has refused cycles, so this ends.
        for (int i = 0; i < expressions.size(); i++) {
            for (Reference reference : expressions.get(i).references()) {
                if (reference.kind() == Kind.RESULT) found.add(reference.name());
                if (reference.kind() == Kind.DERIVED) expressions.add(behaviour.derived().get(reference.name()));
            }
        }
        return found;
    }

    /**
     * What has to be read again before the next save when other results of these operations have to be expected.
     *
     * @param operations operations of the catalogue
     * @return those that an entry in the chart depends on, and everything loaded that depends on them
     */
    Set<String> decidingWith(FormPlan plan, Set<String> operations) {
        var found = new LinkedHashSet<String>();
        deciding.stream().filter(name -> operations.contains(plan.behaviour().operations().get(name).operation())).forEach(found::add);
        for (int before = -1; before < found.size(); ) {
            before = found.size();
            loaded.forEach((name, behind) -> {
                if (!Collections.disjoint(behind, found)) found.add(name);
            });
        }
        return found;
    }

    /** The compiler has refused cycles. The entry is made first all the same, so that a fault cannot end in an endless recursion. */
    private static Set<Reference> sources(FormPlan plan, String node, Map<String, Set<Reference>> known) {
        Set<Reference> found = known.get(node);
        if (found != null) return found;
        var sources = new LinkedHashSet<Reference>();
        known.put(node, sources);
        var direct = new ArrayList<Expression>();
        Behaviour behaviour = plan.behaviour();
        if (node.startsWith("derived:")) {
            direct.add(behaviour.derived().get(node.substring("derived:".length())));
        } else {
            String item = node.substring("item:".length());
            if (behaviour.calculations().containsKey(item)) direct.add(behaviour.calculations().get(item).value());
            for (Behaviour.Copy copy : behaviour.copies()) {
                if (!copy.to().equals(item)) continue;
                direct.add(copy.when());
                sources.add(new Reference(Kind.ITEM, copy.from(), null));
                sources.addAll(behind(plan, copy.from(), known));
            }
        }
        for (Expression expression : direct) {
            if (expression == null) continue;
            for (Reference reference : expression.references()) {
                switch (reference.kind()) {
                    case ITEM, WRITTEN -> {
                        sources.add(reference);
                        sources.addAll(behind(plan, reference.name(), known));
                    }
                    case COLUMN -> {
                        sources.add(reference);
                        behind(plan, reference.name(), known).forEach(behind -> sources.add(ofEveryRow(plan, behind)));
                    }
                    case GROUP, RESULT -> sources.add(reference);
                    case DERIVED -> sources.addAll(sources(plan, "derived:" + reference.name(), known));
                    // Facts, parameters and the opened record stay the same while an editor is open.
                    default -> { }
                }
            }
        }
        return sources;
    }

    /** What can change an answer that a result reads. */
    private static Set<Reference> behind(FormPlan plan, String item, Map<String, Set<Reference>> known) {
        return isFollowing(plan, item) ? sources(plan, "item:" + item, known) : Set.of();
    }

    /**
     * Whether an answer changes by itself with those that it is made of. One that only a command calculates stays as it is.
     * What reads it, such as who has saved a page, does not follow the answers behind it either.
     */
    static boolean isFollowing(FormPlan plan, String item) {
        var calculation = plan.behaviour().calculations().get(item);
        return calculation == null || calculation.automatic();
    }

    /** What is behind a result in each row counts in every row too. Read as an answer of one row it would have no place. */
    private static Reference ofEveryRow(FormPlan plan, Reference behind) {
        var question = behind.kind() == Kind.ITEM ? plan.questions().get(behind.name()) : null;
        return question == null || question.group() == null ? behind : new Reference(Kind.COLUMN, behind.name(), null);
    }

    private static List<Expression> expressions(FormPlan plan) {
        Behaviour behaviour = plan.behaviour();
        var all = new ArrayList<Expression>(plan.layoutExpressions().values());
        var messages = new ArrayList<Message>();
        behaviour.prefill().forEach(prefill -> {
            all.add(prefill.value());
            all.add(prefill.when());
            messages.add(prefill.missing());
        });
        all.addAll(behaviour.live().values());
        if (behaviour.chartRefresh() != null) {
            messages.add(behaviour.chartRefresh().message());
            behaviour.chartRefresh().items().forEach(item -> {
                all.add(item.value());
                messages.add(item.label());
            });
        }
        all.addAll(behaviour.derived().values());
        behaviour.calculations().values().forEach(calculation -> all.add(calculation.value()));
        behaviour.choices().forEach(choice -> messages.add(choice.label()));
        behaviour.dependencies().forEach(dependency -> {
            all.add(dependency.when());
            messages.add(dependency.message());
        });
        behaviour.copies().forEach(copy -> all.add(copy.when()));
        behaviour.checks().forEach(check -> {
            all.add(check.valid());
            messages.add(check.message());
        });
        behaviour.operations().values().forEach(use -> {
            all.add(use.when());
            nested(use.input(), all);
            messages.add(use.unavailable());
        });
        behaviour.effects().forEach(effect -> {
            all.add(effect.when());
            nested(effect.input(), all);
            all.addAll(effect.assign().values());
        });
        if (behaviour.lifecycle() != null) messages.add(behaviour.lifecycle().encounterText());
        behaviour.links().values().forEach(link -> all.addAll(link.with().values()));
        plan.pages().forEach(page -> {
            all.add(page.when());
            messages.add(page.label());
        });
        if (plan.storage() != null) plan.storage().columns().values().forEach(column -> all.add(column.value()));
        plan.registration().presentations().forEach(presentation -> all.add(presentation.when()));
        if (plan.reports() != null) all.addAll(plan.reports().expressions().values());
        messages.stream().filter(Objects::nonNull).forEach(message -> {
            all.add(message.value());
            all.addAll(message.with().values());
        });
        all.removeIf(Objects::isNull);
        return all;
    }

    private static void nested(Object value, Collection<Expression> found) {
        if (value instanceof Expression expression) found.add(expression);
        if (value instanceof Map<?, ?> map) map.values().forEach(each -> nested(each, found));
    }

    private static void collectTargets(JsonNode step, Set<String> targets) {
        JsonNode assign = step.path("assign");
        if (assign.isArray()) assign.forEach(each -> addText(each.path("item"), targets));
        else if (assign.isObject()) assign.fieldNames().forEachRemaining(targets::add);
        step.path("items").forEach(item -> addText(item, targets));
    }

    private static void addText(JsonNode node, Set<String> found) {
        if (node.isTextual()) found.add(node.asText());
    }

    private static void visit(JsonNode node, Consumer<JsonNode> each) {
        if (node == null) return;
        if (node.isObject()) each.accept(node);
        node.forEach(child -> visit(child, each));
    }
}
