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

import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Different employers named in earlier injury claims of the patient, in the order in which they were recorded. British Columbia only. */
@Component
class BillingEmployersOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "billing.employers@1").needs("_billing", "r")
            .gives(ValueType.TEXT, "name", "address", "city", "area", "phone").rows();

    private final WcbDao claims;

    BillingEmployersOperation(SecurityInfoManager security, WcbDao claims) {
        super(CONTRACT, security);
        this.claims = claims;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        return claims(claims, context).filter(claim -> Row.blankToNull(claim.getEmpName()) != null).map(claim -> employer(claim, "").map()).distinct().toList();
    }

    static Stream<Wcb> claims(WcbDao claims, OperationContext context) {
        return claims.findByDemographic(context.demographicNo()).stream().sorted(Comparator.comparing(Wcb::getId));
    }

    static Row employer(Wcb claim, String prefix) {
        return new Row().text(prefix.isEmpty() ? "name" : prefix, claim.getEmpName()).text(name(prefix, "address"), claim.getOpAddress())
                .text(name(prefix, "city"), claim.getOpCity()).text(name(prefix, "area"), claim.getEmpArea()).text(name(prefix, "phone"), claim.getEmpPhone());
    }

    private static String name(String prefix, String part) {
        return prefix.isEmpty() ? part : prefix + Character.toUpperCase(part.charAt(0)) + part.substring(1);
    }
}
