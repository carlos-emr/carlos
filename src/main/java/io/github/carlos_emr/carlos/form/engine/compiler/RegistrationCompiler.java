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
package io.github.carlos_emr.carlos.form.engine.compiler;

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.plan.Registration.Access;
import io.github.carlos_emr.carlos.form.engine.plan.Registration.Entry;
import io.github.carlos_emr.carlos.form.engine.plan.Registration.Menu;
import io.github.carlos_emr.carlos.form.engine.plan.Registration.Parameter;
import io.github.carlos_emr.carlos.form.engine.plan.Registration.PathAlias;
import io.github.carlos_emr.carlos.form.engine.plan.Registration.Presentation;
import io.github.carlos_emr.carlos.form.engine.plan.Registration.Privilege;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Checks the registration file: chart entries, original addresses, launch parameters and presentations. */
final class RegistrationCompiler {
    private static final int PARAMETER_LENGTH = 255;
    private static final String LINKED_ONLY = "linkedOnly";

    private final Checker check;
    private final Cursor registration;
    private final Set<String> pages;
    private final Set<String> alternates;
    private final Cursor reports;

    /** @param alternates names of the other presentations in the manifest */
    RegistrationCompiler(Checker check, Cursor registration, Set<String> pages, Set<String> alternates, Cursor reports) {
        this.check = check;
        this.registration = registration;
        this.pages = pages;
        this.alternates = alternates;
        this.reports = reports;
    }

    /**
     * What chooses the presentation of a record must stay the same as long as the record exists, because an edit must not put
     * other words over the answers that were given to the old ones.
     *
     * @param compiled of {@link #compile()}
     * @param plans    questions and calculations of every presentation
     */
    void requireSettled(Registration compiled, Map<String, Question> questions, Behaviour behaviour, Collection<FormPlan> plans) throws SpecException {
        var entries = registration.at("presentations").entries();
        for (int i = 0; i < entries.size(); i++) {
            String changing = changing(compiled.presentations().get(i).when(), behaviour, name -> isSettled(questions.get(name), behaviour)
                    && plans.stream().allMatch(plan -> !plan.questions().containsKey(name) || isSettled(plan.questions().get(name), plan.behaviour())));
            if (changing != null) throw entries.get(i).at("when").error(Code.REFERENCE, "reads " + changing + ", which can change while the record keeps its words");
        }
    }

    /**
     * The chart marks a record as waiting until one entry of this operation is linked to it. A list of all entries ends at its
     * limit, so a linked one behind the newest would not be seen, and the record would wait for ever.
     */
    void requireWholeBadge(Map<String, Behaviour.OperationUse> uses) throws SpecException {
        var badge = registration.at("history").at("badge").at("operation");
        if (!badge.exists()) return;
        var operation = check.scope().names().operations().get(badge.text());
        if (operation.output().get("linked") != ValueType.BOOLEAN) throw badge.error(Code.TYPE, "The operation has no output \"linked\"");
        if (operation.input().containsKey(LINKED_ONLY) && !Boolean.TRUE.equals(uses.get(badge.text()).input().get(LINKED_ONLY))) {
            throw badge.error(Code.TYPE, "The operation needs \"" + LINKED_ONLY + "\": true, because a linked entry could be behind the limit of the whole list");
        }
    }

    private static boolean isSettled(Question question, Behaviour behaviour) {
        return question != null && !question.isEditable() && !behaviour.calculations().containsKey(question.linkId())
                && behaviour.copies().stream().noneMatch(copy -> copy.to().equals(question.linkId()))
                && behaviour.effects().stream().noneMatch(effect -> effect.assign().containsKey(question.linkId()));
    }

    /** First reference of a condition that can have another value later, null when there is none. */
    private static String changing(Expression expression, Behaviour behaviour, Predicate<String> isSettled) {
        if (expression == null) return null;
        for (var reference : expression.references()) {
            String name = reference.name();
            boolean settled = switch (reference.kind()) {
                case ITEM, WRITTEN, STORED -> isSettled.test(name);
                case RECORD -> Set.of("origin", "created", "savedBefore").contains(name);
                case DERIVED -> {
                    String behind = changing(behaviour.derived().get(name), behaviour, isSettled);
                    if (behind != null) name = behind;
                    yield behind == null;
                }
                default -> false;
            };
            if (!settled) return reference.kind() == Kind.DERIVED ? name : '"' + name + '"';
        }
        return null;
    }

    /** Types of the launch parameters in expressions. */
    static Map<String, ValueType> parameterTypes(Cursor registration) {
        var result = new LinkedHashMap<String, ValueType>();
        for (var parameter : registration.at("parameters").entries()) {
            result.put(parameter.key(), switch (parameter.text("type", "")) {
                case "integer" -> ValueType.DECIMAL;
                case "boolean" -> ValueType.BOOLEAN;
                case "date" -> ValueType.DATE;
                default -> ValueType.TEXT;
            });
        }
        return result;
    }

    Registration compile() throws SpecException {
        var names = new LinkedHashMap<String, String>();
        registration.at("names").entries().forEach(name -> names.put(name.key(), name.text()));
        var parameters = new LinkedHashMap<String, Parameter>();
        for (var parameter : registration.at("parameters").entries()) {
            parameters.put(parameter.key(), new Parameter(parameter.text("type", null), parameter.number("maxLength", PARAMETER_LENGTH),
                    Collections.unmodifiableSet(parameter.texts("values"))));
        }
        var entries = entries(parameters);
        var aliases = registration.at("aliases");
        var history = registration.at("history");
        var badge = history.at("badge").at("operation");
        if (badge.exists()) {
            if (!check.scope().names().operations().containsKey(badge.text())) throw badge.unknown("operation");
            check.scope().names().read().use(badge.text());
        }
        var attachable = registration.at("attachable");
        if (attachable.exists() && !reports.at(attachable.text()).exists()) throw attachable.unknown("report");
        var chart = registration.at("chartExport");
        Registration.ChartExport export = null;
        if (chart.exists()) {
            var report = chart.at("report");
            var selection = chart.at("selection");
            var definition = reports.at(report.text());
            if (!definition.exists()) throw report.unknown("report");
            if (selection.exists() && !definition.at("selections").at(selection.text()).exists()) throw selection.unknown("selection");
            export = new Registration.ChartExport(report.text(), selection.text());
        }
        return new Registration(Collections.unmodifiableMap(names), entries, Collections.unmodifiableSet(aliases.texts("names")),
                Collections.unmodifiableSet(aliases.texts("classes")), paths(aliases.at("paths"), entries), Collections.unmodifiableMap(parameters),
                access(registration.at("access")),
                "longitudinal".equals(registration.text("capture", "snapshot")), presentations(), Collections.unmodifiableSet(history.texts("sources")),
                badge.text(), attachable.text(), registration.text("right", Registration.FORM), export);
    }

    private List<Entry> entries(Map<String, Parameter> parameters) throws SpecException {
        var result = new ArrayList<Entry>();
        var ids = new HashSet<String>();
        check.each(registration.at("entries"), entry -> {
            if (!ids.add(entry.text("id", null))) throw entry.at("id").error(Code.REFERENCE, "is used by two entries");
            page(entry.at("page"));
            var values = new LinkedHashMap<String, String>();
            for (var value : entry.at("parameters").entries()) {
                var parameter = parameters.get(value.key());
                if (parameter == null) throw value.error(Code.REFERENCE, "Unknown parameter \"" + value.key() + '"');
                if (!parameter.accepts(value.text())) {
                    throw value.error(Code.REFERENCE, "is not a value of the parameter");
                }
                values.put(value.key(), value.text());
            }
            var menu = entry.at("menu");
            var common = new Menu(menu.flag("offerNew", true), menu.number("order", 0));
            var byProvince = new LinkedHashMap<String, Menu>();
            for (var province : menu.at("byProvince").entries()) {
                byProvince.put(province.key(), new Menu(province.flag("offerNew", common.offerNew()), province.number("order", common.order())));
            }
            result.add(new Entry(entry.text("id", null), entry.text("label", null), Collections.unmodifiableSet(entry.texts("provinces")), common,
                    Collections.unmodifiableMap(byProvince), entry.text("page", null), Collections.unmodifiableMap(values)));
        });
        return List.copyOf(result);
    }

    private void page(Cursor page) throws SpecException {
        if (page.exists() && !pages.contains(page.text())) throw page.unknown("page");
    }

    private List<PathAlias> paths(Cursor list, List<Entry> entries) throws SpecException {
        var result = new ArrayList<PathAlias>();
        var addresses = new HashSet<List<Object>>();
        for (var alias : list.entries()) {
            var query = new LinkedHashMap<String, String>();
            alias.at("query").entries().forEach(value -> query.put(value.key(), value.text()));
            if (!addresses.add(List.of(alias.text("path", null), query))) throw alias.error(Code.REFERENCE, "is the same address as one before it");
            String entry = alias.text("entry", null);
            if (entry != null && entries.stream().noneMatch(known -> known.id().equals(entry))) throw alias.at("entry").unknown("entry");
            page(alias.at("page"));
            result.add(new PathAlias(alias.text("path", null), Collections.unmodifiableMap(query), entry, alias.text("page", null),
                    alias.text("patient", "demographic_no"), alias.text("record", "formId"), alias.text("view", null)));
        }
        return List.copyOf(result);
    }

    private static Access access(Cursor access) {
        var require = new ArrayList<Privilege>();
        // An object without "read" or "write" limits both.
        for (var entry : access.at("require").entries()) {
            boolean plain = !entry.at("read").exists() && !entry.at("write").exists();
            require.add(new Privilege(entry.text("object", null), entry.flag("read", plain), entry.flag("write", plain)));
        }
        return new Access(List.copyOf(require), Collections.unmodifiableSet(access.texts("denyWhenExcluded")), access.flag("authorOnly", false));
    }

    private List<Presentation> presentations() throws SpecException {
        var result = new ArrayList<Presentation>();
        var selected = new HashSet<String>();
        for (var entry : registration.at("presentations").entries()) {
            if (!alternates.contains(entry.text("alternate", null))) throw entry.at("alternate").unknown("alternate");
            selected.add(entry.text("alternate", null));
            result.add(new Presentation(entry.text("alternate", null), Collections.unmodifiableSet(entry.texts("origins")),
                    check.condition(entry.at("when"), check.scope())));
        }
        for (var alternate : alternates) {
            if (!selected.contains(alternate)) throw registration.error(Code.REFERENCE, "The alternate \"" + alternate + "\" is never presented");
        }
        return List.copyOf(result);
    }
}
