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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Immunizations, screenings and histories of the chart, also refused ones: the status says which. A stored state that
 * nobody knows is {@code unknown} and never the usual one. {@code withExtension} and {@code extensionValue} read only those
 * that carry this detail, for example the ones that belong to one episode.
 */
@Component
class PreventionListOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "prevention.list@1").needs("_prevention", "r")
            .optional(ValueType.TEXTS, "types").option(ValueType.TEXT, "category", "status", "order", "withExtension").optional(ValueType.TEXT, "extensionValue")
            .gives(ValueType.TEXT, "id", "name", "category", "dateText", "status", "statusText", "provider").givesNumber(ValueType.TEXT, "type", "providerNumber", "extension.*")
            .gives(ValueType.DATE, "date", "nextDate").gives(ValueType.BOOLEAN, "never", PreventionListOperation.UNCERTAIN).rows();
    /** Provider number of somebody who is not in the clinic's directory; the name is then a detail of the prevention. */
    static final String OTHER_PROVIDER = "-1";
    /** Output of a vaccine whose recorded name does not say for certain which one it is. */
    private static final String UNCERTAIN = "uncertain";
    private static final String UNKNOWN = "unknown";
    /** What the stored states 0, 1, 2 and 3 mean. The screen for a history asks another question and stores the answer in the same place. */
    private static final List<String> STATES = List.of("given", "refused", "ineligible", "external");
    private static final List<String> ANSWERS = List.of("yes", "no", "previous");

    private final PreventionDao preventions;
    private final PreventionCatalogue catalogue;
    private final ProviderDao providers;
    private final ChartDetailLoader details;

    PreventionListOperation(SecurityInfoManager security, PreventionDao preventions, PreventionCatalogue catalogue, ProviderDao providers, ChartDetailLoader details) {
        super(CONTRACT, security);
        this.preventions = preventions;
        this.catalogue = catalogue;
        this.providers = providers;
        this.details = details;
    }

    private record Found(Prevention prevention, String type, ChartDate date, Map<String, String> extensions) { }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var category = input.word("category", null, "immunization", "screening");
        var status = input.word("status", null, Stream.of(STATES, ANSWERS, List.of(UNKNOWN)).flatMap(List::stream).toArray(String[]::new));
        var order = Comparator.comparing((Found one) -> one.prevention().getPreventionDate(), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(one -> one.prevention().getId());
        boolean newest = "newest".equals(input.word("order", "oldest", "oldest", "newest"));

        var stored = preventions.findNotDeletedByDemographicId(context.demographicNo()).stream().distinct()
                .filter(input.values().containsKey("types") ? ofTypes(input, catalogue) : _ -> true)
                .filter(carrying(input)).toList();
        var partial = details.partialDates(PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE, stored.stream().map(Prevention::getId).toList());
        var items = new HashMap<String, Map<String, String>>();
        stored.forEach(one -> items.computeIfAbsent(listed(one), catalogue::find));
        var names = names(stored);
        return stored.stream().filter(one -> category == null || category.equals(PreventionCatalogue.category(items.get(listed(one)))))
                .filter(one -> status == null || status.equals(status(one, items.get(listed(one)))))
                .map(one -> new Found(one, PreventionTypeAliases.current(one.getPreventionType()),
                        ChartDate.of(one.getPreventionDate(), partial.get(one.getId())), extensions(one)))
                .sorted(newest ? order.reversed() : order).map(one -> describe(one, items.get(listed(one.prevention())), names)).toList();
    }

    /** The screens of the chart warn beside such a vaccine. A form does not show it as if it were certain. */
    @Override
    List<OperationResult.Remark> unshown(OperationContext context, Input input, List<Map<String, Object>> rows) {
        var names = rows.stream().filter(row -> row.containsKey(UNCERTAIN)).map(row -> row.get("name")).distinct().toList();
        return names.isEmpty() ? List.of() : List.of(OperationResult.Remark.of("preventionUncertain", names));
    }

    private static String listed(Prevention one) {
        return Objects.toString(one.getPreventionType(), "");
    }

    private static Map<String, Object> describe(Found found, Map<String, String> item, Map<String, String> names) {
        var one = found.prevention();
        var provider = Row.blankToNull(one.getProviderNo());
        var status = status(one, item);
        var row = new Row().text("id", one.getId().toString()).text("type", found.type()).text("name", PreventionCatalogue.name(item))
                .text("category", PreventionCatalogue.category(item)).put(UNCERTAIN, PreventionCatalogue.uncertain(item) ? true : null).put("date", found.date().day()).text("dateText", found.date().text())
                .text("status", status).text("statusText", UNKNOWN.equals(status) ? one.getRefusedStoredValue() : null).text("providerNumber", provider)
                .text("provider", OTHER_PROVIDER.equals(provider) ? found.extensions().get("providerName") : provider == null ? null : names.get(provider))
                .date("nextDate", one.getNextDate()).put("never", switch (one.getNeverStoredValue()) {
                    case "0" -> false;
                    case "1" -> true;
                    default -> null;
                });
        found.extensions().forEach((key, value) -> row.text("extension." + key, value));
        return row.map();
    }

    private Map<String, String> names(List<Prevention> found) {
        var numbers = found.stream().map(Prevention::getProviderNo).map(Row::blankToNull).filter(Objects::nonNull).distinct().toList();
        return numbers.isEmpty() ? Map.of() : providers.getProvidersByIds(numbers).stream()
                .collect(Collectors.toMap(Provider::getProviderNo, Provider::getFormattedName, (first, _) -> first));
    }

    static String status(Prevention one, Map<String, String> item) {
        var words = item != null && "history".equals(item.get("layout")) ? ANSWERS : STATES;
        int state = one.getRefusedRawValue();
        return state >= 0 && state < words.size() ? words.get(state) : UNKNOWN;
    }

    static Map<String, String> extensions(Prevention one) {
        var values = new HashMap<String, String>();
        for (PreventionExt extension : one.getPreventionExts()) {
            if (extension.getkeyval() != null && Row.blankToNull(extension.getVal()) != null) values.put(extension.getkeyval(), extension.getVal().strip());
        }
        return values;
    }

    /** Those of the types that the package names: recorded under one of them, under its former name, or under a name of the vaccine catalogue that stands for it. */
    static Predicate<Prevention> ofTypes(Input input, PreventionCatalogue catalogue) {
        var types = input.texts("types").stream().map(PreventionTypeAliases::current).collect(Collectors.toSet());
        return one -> types.contains(PreventionTypeAliases.current(one.getPreventionType()))
                || types.contains(catalogue.confirmed(one.getPreventionType(), one.getSnomedId()));
    }

    /** Those that carry the detail that the package names, or all when it names none. */
    static Predicate<Prevention> carrying(Input input) throws OperationFailure {
        var key = input.text("withExtension");
        if (key == null) return _ -> true;
        var value = input.text("extensionValue");
        if (value == null) throw OperationFailure.unanswered("extensionValue");
        return one -> value.equals(extensions(one).get(key));
    }
}
