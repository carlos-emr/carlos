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
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Month names of what is kept. An answer, a column and what is written into the chart must not depend on the language of the
 * window in which somebody saved, so the month names of their expressions get the language of the package. The page evaluates
 * the same JSON, so both sides read the language there. A sentence that is only shown stays in the language of its reader.
 */
final class KeptLanguage {
    /** Entries of the behaviour file with words for the reader. */
    private static final Set<String> SHOWN = Set.of("label", "title", "message", "confirmReplace", "confirmSave", "accept", "other", "unit", "missing", "unavailable", "encounterText");
    private static final String DERIVED = "derived";

    private final String language;
    private final Set<String> derived = new HashSet<>();

    private KeptLanguage(String language) {
        this.language = Values.monthLanguage(language);
    }

    /**
     * @param language of the package
     * @return the two files, or copies with the language where a kept value has the name of a month
     */
    static List<Cursor> of(Cursor behaviour, Cursor storage, String language) {
        if (!isNamed(behaviour.node()) && !isNamed(storage.node())) return List.of(behaviour, storage);
        var copies = List.of(copy(behaviour), copy(storage));
        var kept = new KeptLanguage(language);
        for (var part : copies.getFirst().entries()) if (!part.key().equals(DERIVED)) kept.name(part.node());
        kept.name(copies.getLast().node());
        var values = copies.getFirst().at(DERIVED).node();
        int known;
        do {
            known = kept.derived.size();
            for (var name : Set.copyOf(kept.derived)) kept.name(values.path(name));
        } while (kept.derived.size() > known);
        return copies;
    }

    private static Cursor copy(Cursor file) {
        return new Cursor(file.file(), file.parent(), file.key(), file.node().deepCopy());
    }

    private static boolean isNamed(JsonNode node) {
        if (node.isTextual()) return node.textValue().contains("MMM");
        for (var child : node) if (isNamed(child)) return true;
        return false;
    }

    private void name(JsonNode node) {
        if (node.isObject()) {
            if (node.path(DERIVED).isTextual()) derived.add(node.get(DERIVED).textValue());
            var date = node.path("format");
            if (date instanceof ArrayNode arguments && arguments.size() == 2 && isNamed(arguments.get(1))) arguments.add(language);
            for (var entry : node.properties()) if (!SHOWN.contains(entry.getKey())) name(entry.getValue());
        } else {
            for (var entry : node) name(entry);
        }
    }
}
