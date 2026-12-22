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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Active allergies of the chart. No rows means that none are recorded, not that the patient has none. */
@Component
class AllergyListOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "allergy.list@1").needs("_allergy", "r").option(ValueType.BOOLEAN, "capitals")
            .givesNumber(ValueType.TEXT, "typeCode", "severityCode").gives(ValueType.TEXT, "id", "description", "type", "reaction", "severity", "startText", "summary", "listVersion")
            .gives(ValueType.DATE, "startDate", "entered").rows();

    private final AllergyReader allergies;

    AllergyListOperation(SecurityInfoManager security, AllergyReader allergies) {
        super(CONTRACT, security);
        this.allergies = allergies;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        return allergies.read(context, input.flag("capitals", false));
    }
}
