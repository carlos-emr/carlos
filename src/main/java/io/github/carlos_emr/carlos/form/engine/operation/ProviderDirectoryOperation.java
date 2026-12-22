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
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/** People who work at the site. A number finds one person, also somebody who has left, so that a saved form can still name them. */
@Component
class ProviderDirectoryOperation extends ClinicalOperation {
    /** The numbers that a person can bill or refer under. */
    private static final Map<String, Function<Provider, String>> NUMBERS = new TreeMap<>(Map.of("ohipNumber", Provider::getOhipNo,
            "practitionerNumber", Provider::getPractitionerNo, "billingNumber", Provider::getBillingNo, "rmaNumber", Provider::getRmaNo, "hsoNumber", Provider::getHsoNo));
    static final Contract CONTRACT = Contract.of(Kind.LOOKUP, "directory.provider@1").needsOpenForm("r")
            .optional(ValueType.TEXT, "number", "query").option(ValueType.TEXT, "type").option(ValueType.BOOLEAN, "active").option(ValueType.TEXTS, "withNumber").option(ValueType.DECIMAL, "limit")
            .agreeing(values -> numbers(new Input(values)))
            .gives(ValueType.TEXT, "lastName", "firstName", "formattedName", "title", "type", "specialty").givesNumber(ValueType.TEXT, "number", "phone", "fax")
            .givesNumber(ValueType.TEXT, NUMBERS.keySet().toArray(String[]::new))
            .gives(ValueType.BOOLEAN, "active", "more").rows();
    private static final Comparator<String> ANY_CASE = Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER);

    private final ProviderDao providers;

    ProviderDirectoryOperation(SecurityInfoManager security, ProviderDao providers) {
        super(CONTRACT, security);
        this.providers = providers;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var number = input.text("number");
        if (number != null) {
            var one = providers.getProvider(number);
            return one == null ? List.of() : List.of(row(one).map());
        }
        int limit = input.whole("limit", 1, 1000, 500);
        var type = input.text("type");
        var numbers = numbers(input);
        var name = name(input.text("query"));
        var found = (input.flag("active", true) ? providers.getActiveProviders() : providers.getProviders()).stream()
                // Accounts of the system itself.
                .filter(one -> !one.getProviderNo().startsWith("-"))
                .filter(one -> type == null || type.equals(one.getProviderType()))
                .filter(one -> numbers.isEmpty() || numbers.stream().anyMatch(each -> Row.blankToNull(each.apply(one)) != null))
                .filter(one -> starts(one.getLastName(), name[0]) && starts(one.getFirstName(), name[1]))
                .sorted(Comparator.comparing(Provider::getLastName, ANY_CASE).thenComparing(Provider::getFirstName, ANY_CASE).thenComparing(Provider::getProviderNo))
                .toList();
        return found.stream().limit(limit).map(one -> row(one).put("more", found.size() > limit ? true : null).map()).toList();
    }

    /** The numbers of which a person needs at least one. */
    private static List<Function<Provider, String>> numbers(Input input) {
        var names = input.texts("withNumber");
        if (!NUMBERS.keySet().containsAll(names)) throw new IllegalArgumentException("withNumber names an unknown number");
        return names.stream().map(NUMBERS::get).toList();
    }

    /** "last, first" or the beginning of it. */
    static String[] name(String query) {
        var parts = query == null ? new String[0] : query.split(",", 2);
        return new String[] {parts.length > 0 ? parts[0].strip() : "", parts.length > 1 ? parts[1].strip() : ""};
    }

    private static boolean starts(String name, String wanted) {
        return StringUtils.defaultString(name).toLowerCase(Locale.ROOT).startsWith(wanted.toLowerCase(Locale.ROOT));
    }

    private static Row row(Provider one) {
        var row = new Row().text("number", one.getProviderNo()).text("lastName", one.getLastName()).text("firstName", one.getFirstName())
                .text("formattedName", ChartFacts.named(one.getLastName(), one.getFirstName())).text("title", one.getTitle()).text("type", one.getProviderType()).text("specialty", one.getSpecialty())
                .text("phone", one.getWorkPhone()).text("fax", SxmlMisc.getXmlContent(one.getComments(), "xml_p_fax")).put("active", switch (one.getStatus()) {
                    case "0" -> false;
                    case "1" -> true;
                    case null, default -> null;
                });
        NUMBERS.forEach((name, number) -> row.text(name, number.apply(one)));
        return row;
    }
}
