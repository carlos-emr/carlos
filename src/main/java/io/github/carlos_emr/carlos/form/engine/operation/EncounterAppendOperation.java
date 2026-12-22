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

/**
 * Gives the text that the browser offers to the chart note that is open next to the form. The server stores nothing: the
 * clinician decides in the note editor, which has its own lock, privilege and signature. A form is therefore not refused
 * because its author may not write notes.
 */
@Component
class EncounterAppendOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.WRITE, "encounter.append@1").needs("_form", "w")
            .required(ValueType.TEXT, "text").gives(ValueType.TEXT, "text").single();

    EncounterAppendOperation(SecurityInfoManager security) {
        super(CONTRACT, security);
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        return List.of(new Row().text("text", input.needed("text")).map());
    }
}
