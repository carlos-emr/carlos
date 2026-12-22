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

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.operation.BilledServiceLoader.Billed;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** When services with one of the given fee codes were billed for the patient, newest first and undated ones last. Deleted bills do not count. */
@Component
class BillingServicesOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "billing.services@1").needs("_billing", "r")
            .fixed(ValueType.TEXTS, "codes").optional(ValueType.DATE, "since").option(ValueType.DECIMAL, "limit")
            .givesNumber(ValueType.TEXT, "code").gives(ValueType.DATE, "date").rows();

    private final BilledServiceLoader services;

    BillingServicesOperation(SecurityInfoManager security, BilledServiceLoader services) {
        super(CONTRACT, security);
        this.services = services;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        int limit = input.whole("limit", 1, 500, 100);
        var since = input.date("since");
        return services.read(context.demographicNo(), input.texts("codes")).stream()
                .filter(one -> since == null || one.date() != null && !one.date().isBefore(since))
                .sorted(Comparator.comparing(Billed::date, Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(Billed::code))
                .limit(limit).map(one -> new Row().text("code", one.code()).put("date", one.date()).map()).toList();
    }
}
