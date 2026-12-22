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

import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * Referral directory of the site. A referral number that belongs to several people finds none of them: the only row then
 * has the number and the warning {@code sharedNumber}, so that the form can say why nobody is filled in. When all entries
 * are the same person, for example with two offices, the row has what they agree on and the warning {@code severalEntries}.
 */
@Component
class SpecialistDirectoryOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.LOOKUP, "directory.specialist@1").needsOpenForm("r")
            .detail(ValueType.TEXT, "query").optional(ValueType.TEXT, "number", "specialty")
            .gives(ValueType.TEXT, "id", "lastName", "firstName", "formattedName", "title", "address", "specialty", "warning").givesNumber(ValueType.TEXT, "number", "phone", "fax").gives(ValueType.BOOLEAN, "more").rows();
    private static final int WIDEST_NUMBER = 10;
    private static final int MOST = 200;

    private final ProfessionalSpecialistDao specialists;

    SpecialistDirectoryOperation(SecurityInfoManager security, ProfessionalSpecialistDao specialists) {
        super(CONTRACT, security);
        this.specialists = specialists;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        var number = input.text("number");
        if (number != null) return withNumber(number);
        var query = Objects.requireNonNullElse(input.text("query"), "").strip();
        // Without a comma nobody knows which part of the entry is meant, and "cardio li" is as good as "li cardio".
        var name = query.contains(",") ? ProviderDirectoryOperation.name(query) : new String[] {"", ""};
        var words = query.contains(",") || query.isEmpty() ? List.<String>of() : List.of(query.split("\\s+"));
        var found = specialists.searchDirectory(name[0], name[1], Objects.requireNonNullElse(input.text("specialty"), ""), words, MOST + 1);
        return found.stream().limit(MOST).map(one -> row(one, found.size() > MOST)).toList();
    }

    private List<Map<String, Object>> withNumber(String number) {
        var found = specialists.findByReferralNumbers(spellings(number), MOST);
        // The clinic hides an entry that is no longer right, and sometimes keeps two numbers that differ only in their zeros.
        var visible = preferred(found, one -> !one.getHideFromView());
        var rows = preferred(visible, one -> number.equals(StringUtils.strip(one.getReferralNo()))).stream().map(one -> row(one, false)).toList();
        var different = rows.stream().map(SpecialistDirectoryOperation::withoutNumbers).distinct().toList();
        if (different.size() < 2) return rows.stream().limit(1).toList();
        var common = different.getFirst();
        different.forEach(row -> common.entrySet().retainAll(row.entrySet()));
        boolean isOnePerson = common.containsKey("formattedName");
        if (!isOnePerson) common.clear();
        common.putAll(Map.of("number", number, "warning", isOnePerson ? "severalEntries" : "sharedNumber"));
        return List.of(common);
    }

    private static Map<String, Object> withoutNumbers(Map<String, Object> row) {
        var said = new HashMap<>(row);
        said.keySet().removeAll(Set.of("id", "number"));
        return said;
    }

    private static List<ProfessionalSpecialist> preferred(List<ProfessionalSpecialist> found, Predicate<ProfessionalSpecialist> wanted) {
        var better = found.stream().filter(wanted).toList();
        return better.isEmpty() ? found : better;
    }

    /** The directory keeps numbers as text. Some sites type leading zeros, others do not. */
    private static List<String> spellings(String number) {
        if (!number.matches("\\d{1," + WIDEST_NUMBER + "}")) return List.of(number);
        var plain = number.replaceFirst("^0+(?=\\d)", "");
        return IntStream.rangeClosed(plain.length(), WIDEST_NUMBER).mapToObj(width -> "0".repeat(width - plain.length()) + plain).toList();
    }

    private static Map<String, Object> row(ProfessionalSpecialist one, boolean more) {
        return new Row().text("id", one.getId().toString()).text("number", one.getReferralNo()).text("lastName", one.getLastName()).text("firstName", one.getFirstName())
                .text("formattedName", ChartFacts.named(one.getLastName(), one.getFirstName())).text("title", one.getProfessionalLetters()).text("address", one.getStreetAddress())
                .text("phone", one.getPhoneNumber()).text("fax", one.getFaxNumber()).text("specialty", one.getSpecialtyType()).put("more", more ? true : null).map();
    }
}
