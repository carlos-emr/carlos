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
package io.github.carlos_emr.carlos.form.engine.plan;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Printed reports. Marks and sheet bodies are validated JSON; every expression in them is already compiled and found
 * by its JSON pointer in {@link #expressions()}.
 */
public record Reports(Map<String, Report> reports, JsonNode plots, Map<String, Expression> expressions, String correctionKey) {
    public Reports(Map<String, Report> reports, JsonNode plots, Map<String, Expression> expressions) {
        this(reports, plots, expressions, null);
    }

    /** How the pointer of an expression of a plot begins. */
    public static final String PLOTS = "/plots/";

    public record Report(String id, Message title, String file, boolean showsUnsaved, JsonNode source, Map<String, Selection> selections) {
        /** @param names ids of selections with a comma between them, as many as the user chose. Empty when one of them does not exist */
        public List<Selection> chosen(String names) {
            var chosen = Stream.of(names.split(",", -1)).map(selections::get).toList();
            return chosen.stream().anyMatch(Objects::isNull) ? List.of() : chosen;
        }
    }

    public record Selection(String id, Message label, List<String> sheets, Expression when) { }
}
