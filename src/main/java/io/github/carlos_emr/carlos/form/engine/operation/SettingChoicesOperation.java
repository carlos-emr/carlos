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

/** Entries of a published site setting that holds a list. */
@Component
class SettingChoicesOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.LOOKUP, "setting.choices@1").needs("_form", "r")
            .fixed(ValueType.TEXT, "key").gives(ValueType.TEXT, "value").rows();

    private final PublishedSettings settings;

    SettingChoicesOperation(SecurityInfoManager security, PublishedSettings settings) {
        super(CONTRACT, security);
        this.settings = settings;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        return settings.choices(input.text("key")).stream().map(value -> new Row().text("value", value).map()).toList();
    }
}
