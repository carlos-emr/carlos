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
package io.github.carlos_emr.carlos.form.engine.compiler;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.compiler.NodeCompiler.Place;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageScope.Names;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageScope.Numbers;
import io.github.carlos_emr.carlos.form.engine.compiler.QuestionnaireReader.Definition;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.ExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.operation.FactSource;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan.Page;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Backend;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Compiles the primary Questionnaire and every alternate presentation of a package. */
@Component
public final class DefaultPackageCompiler implements PackageCompiler {
    private final ExpressionCompiler expressions;
    private final FactSource facts;
    private final OperationCatalogue catalogue;

    public DefaultPackageCompiler(ExpressionCompiler expressions, FactSource facts, OperationCatalogue catalogue) {
        this.expressions = expressions;
        this.facts = facts;
        this.catalogue = catalogue;
    }

    @Override
    public FormPlan compile(Path directory) throws SpecException {
        return new Compilation(new PackageFiles(directory)).plan();
    }

    /** One presentation with the files that belong to it. */
    private record Source(Definition definition, Cursor layout, Cursor registration, Cursor behaviour, Cursor storage, Cursor reports,
                          Map<String, Map<String, String>> locales) { }

    private final class Compilation {
        private final PackageFiles files;
        private final Cursor manifest;
        private final Set<String> operations = new TreeSet<>();
        private final Set<String> settings = new TreeSet<>();
        private final Map<String, Source> alternates = new LinkedHashMap<>();

        Compilation(PackageFiles files) {
            this.files = files;
            this.manifest = files.manifest();
        }

        FormPlan plan() throws SpecException {
            var primary = source(manifest.at("questionnaire"), manifest.text("id", null));
            requireSame(primary, "title", primary.definition.title());
            requireSame(primary, "language", primary.definition.language());
            for (var alternate : manifest.at("alternates").entries()) {
                alternates.put(alternate.key(), source(alternate, manifest.text("id", null) + '-' + alternate.key()));
            }
            var linkIds = new HashSet<>(primary.definition.questions().keySet());
            alternates.values().forEach(alternate -> linkIds.addAll(alternate.definition.questions().keySet()));
            var plans = new LinkedHashMap<String, FormPlan>();
            for (var alternate : alternates.entrySet()) plans.put(alternate.getKey(), plan(alternate.getValue(), linkIds, Map.of()));
            var plan = plan(primary, linkIds, Collections.unmodifiableMap(plans));
            requireDeclared("operations", operations);
            requireDeclared("settings", settings);
            for (var alternate : alternates.entrySet()) {
                if (!plans.get(alternate.getKey()).right().equals(plan.right())) {
                    throw alternate.getValue().registration.at("right").error(Code.REFERENCE, "differs from the first presentation. One form has one right");
                }
            }
            requireReadableHistory(primary, plan);
            for (var alternate : alternates.values()) requireReadableHistory(alternate, plan);
            requireReachable(primary, plan);
            files.requireAllUsed();
            return plan;
        }

        /** The chart would list records of any other source, and none of them could be opened. */
        private static void requireReadableHistory(Source source, FormPlan plan) throws SpecException {
            var readable = new HashSet<String>();
            Stream.concat(Stream.of(plan), plan.alternates().values().stream()).map(FormPlan::storage).forEach(storage -> {
                if (storage.source() != null) readable.add(storage.source());
                if (storage.backend() == Backend.GENERIC) readable.add(plan.id());
            });
            for (var key : source.registration.at("history").at("sources").entries()) {
                if (!readable.contains(key.text())) throw key.error(Code.REFERENCE, "No presentation of the package stores its records in this source, so none could be opened");
            }
        }

        /** The first entry that fits is used, so one behind an entry without a condition would show nobody its words. */
        private static void requireReachable(Source source, FormPlan plan) throws SpecException {
            var decided = new HashSet<String>();
            for (var entry : source.registration.at("presentations").entries()) {
                String records = plan.alternates().get(entry.text("alternate", null)).numbering();
                var origins = entry.texts("origins").stream().map(origin -> origin + ' ' + records).toList();
                if (decided.containsAll(origins)) throw entry.error(Code.REFERENCE, "is never used, because the entries before it take all its records");
                if (!entry.at("when").exists()) decided.addAll(origins);
            }
        }

        /** The site approves what the manifest lists, so the list has to be complete. */
        private void requireDeclared(String kind, Set<String> used) throws SpecException {
            if (!manifest.at("requires").texts(kind).equals(used)) {
                throw manifest.at("requires").at(kind).error(Code.REFERENCE, "must list exactly the " + kind + " that the package uses: " + String.join(", ", used));
            }
        }

        private ValueType fact(String name) {
            var type = facts.type(name);
            if (type != null && FactSource.isSetting(name)) settings.add(name);
            return type;
        }

        private void requireSame(Source primary, String name, String value) throws SpecException {
            if (!manifest.text(name, "").equals(value)) throw manifest.at(name).error(Code.REFERENCE, "differs from the Questionnaire");
        }

        private Source source(Cursor path, String name) throws SpecException {
            var definition = QuestionnaireReader.read(files.json(path.text(), null), name, manifest.text("release", null));
            var companions = definition.attachment().at("companions");
            var locales = new LinkedHashMap<String, Map<String, String>>();
            for (var link : companions.at("locales").entries()) {
                var locale = files.companion(link, "locale");
                if (!link.key().equals(locale.text("language", null))) throw locale.at("language").error(Code.REFERENCE, "must be \"" + link.key() + '"');
                var messages = new LinkedHashMap<String, String>();
                locale.at("messages").entries().forEach(message -> messages.put(message.key(), message.text()));
                locales.put(link.key(), Collections.unmodifiableMap(messages));
            }
            var reports = companions.at("reports");
            var layout = definition.attachment().at("layout");
            var complete = DefaultPages.complete((ObjectNode) layout.node(), definition.questions(), definition.groups());
            return new Source(definition, new Cursor(layout.file(), layout.parent(), layout.key(), complete),
                    files.companion(companions.at("registration"), "registration"), files.companion(companions.at("behaviour"), "behaviour"),
                    files.companion(companions.at("storage"), "storage"),
                    reports.exists() ? files.companion(reports, "reports") : Cursor.root("reports.json", com.fasterxml.jackson.databind.node.MissingNode.getInstance()),
                    Collections.unmodifiableMap(locales));
        }

        private FormPlan plan(Source source, Set<String> linkIds, Map<String, FormPlan> alternatePlans) throws SpecException {
            var numbers = new Numbers();
            FormPlan plan;
            do plan = plan(source, linkIds, alternatePlans, numbers); while (numbers.wereUnknown());
            return plan;
        }

        private FormPlan plan(Source source, Set<String> linkIds, Map<String, FormPlan> alternatePlans, Numbers numbers) throws SpecException {
            var definition = source.definition;
            var derivedTypes = new LinkedHashMap<String, ValueType>();
            var names = new Names(definition.questions(), definition.groups(), this::fact, facts::isNumber, derivedTypes, numbers, used(source.behaviour),
                    RegistrationCompiler.parameterTypes(source.registration), manifest.text("release", null));
            var layoutCheck = new Checker(expressions, new PackageScope(names, null, Map.of()), source.locales, definition.language(), files);
            var behaviourCheck = layoutCheck.another();
            var derived = BehaviourCompiler.derived(behaviourCheck, source.behaviour);

            var pageIds = new LinkedHashSet<String>();
            source.layout.at("pages").entries().forEach(page -> pageIds.add(page.text("id", null)));
            var submissions = BehaviourCompiler.submissions(source.behaviour);
            var commands = commands(source, behaviourCheck, pageIds, submissions.keySet());
            var nodes = new NodeCompiler(layoutCheck, commands, keys(source.reports.at("plots")));
            var pages = layout(source.layout, layoutCheck, nodes);

            boolean primary = alternates.values().stream().noneMatch(alternate -> alternate == source);
            var registrations = new RegistrationCompiler(layoutCheck.another(), source.registration, pageIds,
                    primary ? alternates.keySet() : keys(manifest.at("alternates")), keys(source.reports.at("reports")));
            var registration = registrations.compile();
            var behaviour = new BehaviourCompiler(behaviourCheck, source.behaviour, catalogue);
            behaviour.events(commands);
            var rules = behaviour.compile(derived, submissions);
            registrations.requireSettled(registration, definition.questions(), rules, alternatePlans.values());
            var storage = new StorageCompiler(layoutCheck.another(), source.storage, linkIds, pageIds).compile();
            var reports = new ReportCompiler(layoutCheck.another(), source.reports, commands).compile();
            commands.finish(nodes);
            return new FormPlan(manifest.text("id", null), manifest.text("edition", null), manifest.text("release", null), manifest.text("specification", null),
                    definition.title(), definition.language(), manifest.text("region", null), files.digest(), Collections.unmodifiableMap(definition.questions()),
                    Collections.unmodifiableMap(definition.groups()), pages, source.layout.node(), fromLayout(layoutCheck.compiled()), registration, rules,
                    storage, reports, source.locales, alternatePlans, Collections.unmodifiableSet(new TreeSet<>(manifest.at("requires").texts("operations"))),
                    Collections.unmodifiableSet(new TreeSet<>(manifest.at("requires").texts("settings"))),
                    Collections.unmodifiableMap(files.media()));
        }

        /** Operations by the name that the package gives them. */
        private Map<String, FormOperation> used(Cursor behaviour) throws SpecException {
            var result = new LinkedHashMap<String, FormOperation>();
            for (var use : behaviour.at("operations").entries()) {
                result.put(use.key(), catalogue.find(use.text("operation", null)).orElseThrow(() -> BehaviourCompiler.unknownOperation(use)));
                operations.add(use.text("operation", null));
            }
            for (var use : behaviour.at("effects").entries()) operations.add(use.text("operation", null));
            return result;
        }

        private static CommandCompiler commands(Source source, Checker check, Set<String> pages, Set<String> submissions) throws SpecException {
            var calculated = new HashSet<String>();
            var locked = new HashSet<String>();
            for (var calculation : source.behaviour.at("calculations").entries()) {
                calculated.add(calculation.text("item", null));
                if (BehaviourCompiler.isLocked(calculation)) locked.add(calculation.text("item", null));
            }
            return new CommandCompiler(check, source.behaviour.at("commands"), new CommandCompiler.Parts(pages, calculated, locked,
                    source.behaviour.at("operations"), source.behaviour.at("links"), submissions, source.reports.at("reports")));
        }

        private static List<Page> layout(Cursor layout, Checker check, NodeCompiler nodes) throws SpecException {
            var scope = check.scope();
            Styles.declarations(layout.at("sheet").at("style"));
            Styles.rules(layout.at("styles"));
            for (var control : layout.at("controls").entries()) {
                int limit = scope.names().questions().get(control.key()).maxLength();
                for (var suggestion : control.at("suggestions").entries()) {
                    var value = suggestion.at("value").exists() ? suggestion.at("value") : suggestion;
                    if (limit > 0 && value.text().codePointCount(0, value.text().length()) > limit) throw value.error(Code.TYPE, "is longer than the answer can be");
                    check.message(suggestion.at("label"), scope);
                }
                check.message(control.at("blank"), scope);
                for (var words : control.at("choices").entries()) check.message(words, scope);
                check.message(control.at("placeholder"), scope);
                check.message(control.at("label"), scope);
                check.message(control.at("counter").at("message"), scope);
            }
            var pages = new ArrayList<Page>();
            for (var page : layout.at("pages").entries()) {
                String id = page.text("id", null);
                Styles.declarations(page.at("style"));
                pages.add(new Page(id, check.message(page.at("label"), scope), check.condition(page.at("when"), scope)));
                nodes.nodes(page.at("items"), new Place(scope, NodeCompiler.Use.PAGE, id, false));
            }
            nodes.requireAllPlaced(layout.at("pages"));
            var navigation = layout.at("navigation");
            for (var name : List.of("combined", "next", "previous")) check.message(navigation.at(name), scope);
            var initial = navigation.at("initial");
            if (initial.node().isTextual() && pages.stream().noneMatch(page -> page.id().equals(initial.text()))) throw initial.unknown("page");
            check.expression(initial, scope, ValueType.TEXT);
            Styles.declarations(layout.at("actions").at("style"));
            nodes.nodes(layout.at("actions").at("items"), new Place(scope, NodeCompiler.Use.OTHER, null, false));
            return List.copyOf(pages);
        }

        /** Pointers into the layout itself instead of the attachment around it. */
        private static Map<String, Expression> fromLayout(Map<String, Expression> compiled) {
            var result = new LinkedHashMap<String, Expression>();
            compiled.forEach((pointer, expression) -> result.put(pointer.substring("/layout".length()), expression));
            return Collections.unmodifiableMap(result);
        }

        private static Set<String> keys(Cursor object) {
            var result = new LinkedHashSet<String>();
            object.entries().forEach(entry -> result.add(entry.key()));
            return result;
        }
    }
}
