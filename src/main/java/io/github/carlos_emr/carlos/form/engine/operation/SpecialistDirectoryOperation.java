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
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

/**
 * Referral directory of the site. A referral number that belongs to several entries finds none of them: the only row then
 * has the number and the warning {@code sharedNumber}, so that the form can say why nobody is filled in.
 */
@Component
class SpecialistDirectoryOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.LOOKUP, "directory.specialist@1").needs("_form", "r")
            .optional(ValueType.TEXT, "query", "number", "specialty")
            .gives(ValueType.TEXT, "id", "number", "lastName", "firstName", "formattedName", "title", "address", "phone", "fax", "specialty", "warning").gives(ValueType.BOOLEAN, "more").rows();
    private static final int WIDEST_NUMBER = 10;

    private final ProfessionalSpecialistDao specialists;

    SpecialistDirectoryOperation(SecurityInfoManager security, ProfessionalSpecialistDao specialists) {
        super(CONTRACT, security);
        this.specialists = specialists;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        var number = input.text("number");
        if (number != null) {
            var found = specialists.findActiveReferralCandidates(spellings(number));
            return found.size() > 1 ? List.of(new Row().text("number", number).text("warning", "sharedNumber").map())
                    : found.stream().map(one -> row(one, false)).toList();
        }
        var specialty = input.text("specialty");
        var name = ProviderDirectoryOperation.name(input.text("query"));
        if (name[0].isEmpty() && name[1].isEmpty() && specialty == null) return List.of();
        var page = specialists.findDirectoryPage(null, name[0], name[1], specialty, null, false, 0);
        return page.rows().stream().map(one -> row(one, page.pageCount() > 1)).toList();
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
