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
package io.github.carlos_emr.carlos.form.engine.compiler;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A JSON value with its place in a package file, so that every error can name it. An entry that is not there has a
 * missing node. The schema of the file was checked before.
 */
record Cursor(String file, Cursor parent, String key, JsonNode node) {
    static Cursor root(String file, JsonNode node) {
        return new Cursor(file, null, "", node);
    }

    Cursor at(String name) {
        return new Cursor(file, this, name, node.path(name));
    }

    boolean exists() {
        return !node.isMissingNode();
    }

    /** Entries of an array or an object in their order, nothing when it is missing. */
    List<Cursor> entries() {
        var result = new ArrayList<Cursor>(node.size());
        if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) result.add(new Cursor(file, this, Integer.toString(i), node.get(i)));
        } else {
            node.properties().forEach(entry -> result.add(new Cursor(file, this, entry.getKey(), entry.getValue())));
        }
        return result;
    }

    String text() {
        return node.textValue();
    }

    String text(String name, String absent) {
        var value = node.path(name).textValue();
        return value == null ? absent : value;
    }

    boolean flag(String name, boolean absent) {
        return node.has(name) ? node.get(name).booleanValue() : absent;
    }

    int number(String name, int absent) {
        return node.has(name) ? node.get(name).intValue() : absent;
    }

    /** Text entries of a list, or {@code absent} when there is no list. */
    Set<String> texts(String name, String... absent) {
        var result = new LinkedHashSet<String>();
        if (node.has(name)) node.get(name).forEach(entry -> result.add(entry.textValue()));
        else result.addAll(List.of(absent));
        return result;
    }

    String pointer() {
        return parent == null ? key : parent.pointer() + '/' + key.replace("~", "~0").replace("/", "~1");
    }

    SpecException error(Code code, String message) {
        return new SpecException(code, file, pointer(), message);
    }

    SpecException unknown(String what) {
        return error(Code.REFERENCE, "Unknown " + what + ' ' + quoted());
    }

    private String quoted() {
        String text = node.isTextual() ? node.textValue() : key;
        return '"' + (text.length() > 80 ? text.substring(0, 80) : text) + '"';
    }
}
