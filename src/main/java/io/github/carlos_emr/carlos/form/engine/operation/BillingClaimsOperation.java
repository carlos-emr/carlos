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

/** Different injury claims of the patient that have a claim number, in the order in which they were recorded. British Columbia only. */
@Component
class BillingClaimsOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "billing.claims@1").needs("_billing", "r")
            .gives(ValueType.TEXT, "number", "diagnosis", "bodyPart", "side", "natureOfInjury", "employer", "employerAddress", "employerCity",
                    "employerArea", "employerPhone")
            .gives(ValueType.DATE, "injuryDate").rows();

    private final WcbDao claims;

    BillingClaimsOperation(SecurityInfoManager security, WcbDao claims) {
        super(CONTRACT, security);
        this.claims = claims;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        return BillingEmployersOperation.claims(claims, context).filter(claim -> Row.blankToNull(claim.getWcbNo()) != null)
                .map(claim -> BillingEmployersOperation.employer(claim, "employer").text("number", claim.getWcbNo()).text("diagnosis", claim.getIcd9())
                        .text("bodyPart", claim.getBp()).text("side", claim.getSide()).text("natureOfInjury", claim.getNoi()).date("injuryDate", claim.getDoi()).map())
                .distinct().toList();
    }
}
