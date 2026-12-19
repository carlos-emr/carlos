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
package io.github.carlos_emr.carlos.form.structured.viewmodel;

import io.github.carlos_emr.carlos.form.structured.model.FormBindings;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable typed inputs for the shared structured form screen. */
public record StructuredFormViewModel(String id, String edition, List<Control> controls) {
    public StructuredFormViewModel {
        controls = List.copyOf(controls);
    }

    public enum Presence { ABSENT, SQL_NULL, PRESENT }

    public enum Issue {
        NONE(""), SQL_NULL("null"), UNRECOGNIZED("unrecognized"), CONFLICT("conflict");
        private final String code;

        Issue(String code) { this.code = code; }
        public String code() { return code; }
    }

    public record Control(FormBindings.Field field, Presence presence, String text, Boolean checked,
                          Issue issue, boolean suggested) {
        public Control(FormBindings.Field field, Presence presence, String text, Boolean checked) {
            this(field, presence, text, checked, Issue.NONE, false);
        }

        @Override public String toString() { return "Control[redacted]"; }
    }

    /** Inert data for the authorized display only. Escape at the output boundary.
     * A SQL NULL key is included with a null value. Absent hints remain absent.
     */
    public Map<String, Object> record() {
        var result = new LinkedHashMap<String, Object>();
        for (var control : controls) {
            if (control.presence() != Presence.ABSENT) {
                result.put(control.field().key(), control.field().kind().flag() ? control.checked() : control.text());
            }
        }
        return Collections.unmodifiableMap(result);
    }

    public Map<String, String> issues() {
        var result = new LinkedHashMap<String, String>();
        for (var control : controls) {
            if (control.issue() != Issue.NONE) result.put(control.field().key(), control.issue().code());
        }
        return Map.copyOf(result);
    }

    @Override public String toString() { return "StructuredFormViewModel[redacted]"; }
}
