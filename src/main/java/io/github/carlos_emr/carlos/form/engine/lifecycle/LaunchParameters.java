/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.expression.Values;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Launch parameters that a form declares. Everything else in an address is ignored.
 *
 * @param values accepted parameters with those of the chosen entry, which the address cannot change. Each value has one
 *        spelling, so that the browser reads the same from it: {@code true}, {@code 2026-01-05}
 * @param refused declared parameters whose value was not accepted
 */
record LaunchParameters(Map<String, String> values, List<String> refused) {
    static LaunchParameters accept(FormPlan plan, Registration.Entry entry, Map<String, String> sent) {
        var values = new LinkedHashMap<String, String>();
        var refused = new java.util.ArrayList<String>();
        plan.registration().parameters().forEach((name, declared) -> {
            String fixed = entry == null ? null : entry.parameters().get(name);
            String text = fixed != null ? fixed : sent.get(name);
            if (text == null || text.isEmpty()) return;
            if (declared.accepts(text)) values.put(name, Values.text(value(declared, text)));
            else refused.add(name);
        });
        return new LaunchParameters(Map.copyOf(values), List.copyOf(refused));
    }

    static Object value(Registration.Parameter declared, String text) {
        return switch (declared.type()) {
            case "integer" -> Values.number(text);
            case "boolean" -> "true".equals(text) || "1".equals(text);
            case "date" -> Values.date(text, "year-first");
            default -> text;
        };
    }
}
