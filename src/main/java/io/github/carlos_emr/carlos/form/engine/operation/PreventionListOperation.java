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
import org.springframework.stereotype.Component;

/**
 * Immunizations and screenings of the chart, also refused ones: the status says which. {@code withExtension} and
 * {@code extensionValue} read only those that carry this detail, for example the ones that belong to one episode.
 */
@Component
class PreventionListOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "prevention.list@1").needs("_prevention", "r")
            .optional(ValueType.TEXTS, "types").option(ValueType.TEXT, "category", "status", "order", "withExtension").optional(ValueType.TEXT, "extensionValue")
            .gives(ValueType.TEXT, "id", "type", "name", "category", "dateText", "status", "provider", "providerNumber", "extension.*")
            .gives(ValueType.DATE, "date", "nextDate").gives(ValueType.BOOLEAN, "never").rows();
    /** Provider number of somebody who is not in the clinic's directory; the name is then a detail of the prevention. */
    static final String OTHER_PROVIDER = "-1";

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
        var types = input.texts("types").stream().map(PreventionTypeAliases::current).collect(Collectors.toSet());
        var category = input.word("category", null, "immunization", "screening");
        var status = input.word("status", null, "given", "refused", "ineligible", "external");
        var order = Comparator.comparing((Found one) -> one.prevention().getPreventionDate(), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(one -> one.prevention().getId());
        boolean newest = "newest".equals(input.word("order", "oldest", "oldest", "newest"));

        var stored = preventions.findNotDeletedByDemographicId(context.demographicNo()).stream().distinct()
                .filter(one -> !input.values().containsKey("types") || types.contains(PreventionTypeAliases.current(one.getPreventionType())))
                .filter(one -> status == null || status.equals(status(one)))
                .filter(carrying(input)).toList();
        var partial = details.partialDates(PartialDate.PREVENTION, PartialDate.PREVENTION_PREVENTIONDATE, stored.stream().map(Prevention::getId).toList());
        var items = new HashMap<String, Map<String, String>>();
        stored.forEach(one -> items.computeIfAbsent(Objects.toString(one.getPreventionType(), ""), catalogue::find));
        var names = names(stored);
        return stored.stream().filter(one -> category == null || category.equals(PreventionCatalogue.category(items.get(Objects.toString(one.getPreventionType(), "")))))
                .map(one -> new Found(one, PreventionTypeAliases.current(one.getPreventionType()),
                        ChartDate.of(one.getPreventionDate(), partial.get(one.getId())), extensions(one)))
                .sorted(newest ? order.reversed() : order)
                .map(one -> describe(one, items.get(Objects.toString(one.prevention().getPreventionType(), "")), names)).toList();
    }

    private static Map<String, Object> describe(Found found, Map<String, String> item, Map<String, String> names) {
        var one = found.prevention();
        var provider = Row.blankToNull(one.getProviderNo());
        var row = new Row().text("id", one.getId().toString()).text("type", found.type()).text("name", item == null ? null : item.get("desc"))
                .text("category", PreventionCatalogue.category(item)).put("date", found.date().day()).text("dateText", found.date().text())
                .text("status", status(one)).text("providerNumber", provider)
                .text("provider", OTHER_PROVIDER.equals(provider) ? found.extensions().get("providerName") : provider == null ? null : names.get(provider))
                .date("nextDate", one.getNextDate()).put("never", one.isNever());
        found.extensions().forEach((key, value) -> row.text("extension." + key, value));
        return row.map();
    }

    private Map<String, String> names(List<Prevention> found) {
        var numbers = found.stream().map(Prevention::getProviderNo).map(Row::blankToNull).filter(Objects::nonNull).distinct().toList();
        return numbers.isEmpty() ? Map.of() : providers.getProvidersByIds(numbers).stream()
                .collect(Collectors.toMap(Provider::getProviderNo, Provider::getFormattedName, (first, _) -> first));
    }

    static String status(Prevention one) {
        return one.isRefused() ? "refused" : one.isIneligible() ? "ineligible" : one.isCompletedExternally() ? "external" : "given";
    }

    static Map<String, String> extensions(Prevention one) {
        var values = new HashMap<String, String>();
        for (PreventionExt extension : one.getPreventionExts()) {
            if (extension.getkeyval() != null && Row.blankToNull(extension.getVal()) != null) values.put(extension.getkeyval(), extension.getVal().strip());
        }
        return values;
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
