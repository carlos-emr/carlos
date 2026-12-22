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
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Different employers named in earlier injury claims of the patient, in the order in which they were recorded. British Columbia only. */
@Component
class BillingEmployersOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "billing.employers@1").needs("_billing", "r")
            .gives(ValueType.TEXT, "name", "address", "city").givesNumber(ValueType.TEXT, "area", "phone").rows();

    private final WcbDao claims;

    BillingEmployersOperation(SecurityInfoManager security, WcbDao claims) {
        super(CONTRACT, security);
        this.claims = claims;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        return BillingClaimsOperation.all(claims, context).stream().filter(claim -> claim.containsKey("employer"))
                .map(claim -> new Row().put("name", claim.get("employer")).put("address", claim.get("employerAddress")).put("city", claim.get("employerCity"))
                        .put("area", claim.get("employerArea")).put("phone", claim.get("employerPhone")).map()).distinct().toList();
    }
}
