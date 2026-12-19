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
package io.github.carlos_emr.carlos.form.structured.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Independent, read-only host policy. Packages can neither enroll routes nor nominate classes. */
final class NativeFormCatalog {
    private static final String UNMARKED = "unmarked";
    private static final String REQUIRED = "required";

    private static final Pattern NAME = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}");
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    private static final int LIMIT = 512 * 1024;
    private static final Set<String> KEYS = Set.of("id", "views", "formClass", "table", "family",
            "manifests", REQUIRED, UNMARKED);
    /** Format 1 uses an allowlist. Format 2 additionally pins one digest for the active directory. */
    record Route(String id, String formClass, String table, String family, Set<String> manifests, String active,
                 boolean required, String unmarked, List<String> views) {}

    private NativeFormCatalog() {}

    static Map<String, Route> read(Path root, String file) throws IOException {
        var bytes = policyBytes(root, file);
        var policy = FormBindingParser.parse(bytes);
        var routes = new HashMap<String, Route>();
        var releases = policy.path("releases");
        int format = policy.path("format").intValue();
        check(policy.size() == 2 && policy.path("format").isInt() && (format == 1 || format == 2)
                && releases.isArray() && !releases.isEmpty() && releases.size() <= 512);
        var ids = new HashSet<String>();
        for (var entry : releases) {
            check(entry.isObject() && entry.propertyStream().allMatch(e -> KEYS.contains(e.getKey())
                    || (format == 2 && "active".equals(e.getKey())))
                    && entry.path(REQUIRED).isBoolean());
            var id = name(entry.path("id"));
            check(ids.add(id));
            var manifests = tokens(entry.path("manifests"), HASH);
            String active = null;
            if (format == 2) {
                active = entry.path("active").textValue();
                check(active != null && manifests.contains(active));
            }
            var route = new Route(id, name(entry.path("formClass")), name(entry.path("table")),
                    name(entry.path("family")), manifests, active,
                    entry.path(REQUIRED).booleanValue(),
                    entry.has(UNMARKED) ? name(entry.path(UNMARKED)) : null,
                    List.copyOf(tokens(entry.path("views"), NAME)));
            for (var view : route.views()) {
                check(routes.put(view, route) == null);
            }
        }
        return Map.copyOf(routes);
    }

    private static Set<String> tokens(JsonNode list, Pattern pattern) throws IOException {
        check(list.isArray() && !list.isEmpty() && list.size() <= 128);
        var result = new LinkedHashSet<String>();
        for (var item : list) check(item.isTextual() && pattern.matcher(item.textValue()).matches()
                && result.add(item.textValue()));
        return java.util.Collections.unmodifiableSet(result);
    }

    private static String name(JsonNode value) throws IOException {
        check(value.isTextual() && NAME.matcher(value.textValue()).matches());
        return value.textValue();
    }

    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid native form host policy");
    }

    private static byte[] policyBytes(Path root, String file) throws IOException {
        byte[] bytes;
        if (file == null) {
            try (var in = NativeFormCatalog.class.getResourceAsStream("/native-forms/catalog.json")) {
                if (in == null) throw new IOException("Missing host policy");
                bytes = in.readNBytes(LIMIT + 1);
            }
        } else {
            var path = Path.of(file);
            check(path.isAbsolute() && root != null && root.isAbsolute() && !path.toRealPath().startsWith(root.toRealPath()));
            bytes = InstalledFormService.read(path, LIMIT);
        }
        check(bytes.length <= LIMIT);
        return bytes;
    }
}
