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
package io.github.carlos_emr.carlos.form.engine.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import java.util.ArrayList;
import java.util.List;

/** A node of the reports file and its JSON pointer, which is also the key of the expression compiled from it. */
record Located(JsonNode node, String pointer) {
    static final Located NONE = new Located(MissingNode.getInstance(), "");

    Located at(String field) {
        return new Located(node.path(field), pointer + '/' + field.replace("~", "~0").replace("/", "~1"));
    }

    List<Located> items() {
        var items = new ArrayList<Located>(node.size());
        for (int i = 0; i < node.size(); i++) items.add(new Located(node.get(i), pointer + '/' + i));
        return items;
    }

    boolean present() {
        return !node.isMissingNode() && !node.isNull();
    }

    boolean has(String field) {
        return node.has(field);
    }

    float number(String field, double absent) {
        return (float) node.path(field).asDouble(absent);
    }

    String text(String field, String absent) {
        return node.path(field).asText(absent);
    }

    boolean flag(String field, boolean absent) {
        return node.path(field).asBoolean(absent);
    }
}
